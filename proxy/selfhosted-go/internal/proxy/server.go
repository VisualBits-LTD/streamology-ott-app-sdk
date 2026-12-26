// Package proxy implements proxy/CONTRACT.md: an authenticating, GET-only,
// allow-listed forwarder to Streamology API v2 that holds the app token.
package proxy

import (
	"encoding/json"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"

	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/auth"
	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/config"
)

const (
	maxLoginBody  = 4 << 10
	loginFailMax  = 5
	loginFailWin  = time.Minute
	upstreamLimit = 15 * time.Second
)

var (
	nameSeg = regexp.MustCompile(`^[A-Za-z0-9._-]+$`)
	idSeg   = regexp.MustCompile(`^[0-9]+$`)
)

type Server struct {
	cfg    *config.Config
	auth   auth.Authenticator
	client *http.Client
	log    *slog.Logger
	limit  *failureLimiter
}

// New builds the handler. a may be any Authenticator (nil selects the built-in
// local verifier); client and log may be nil.
func New(cfg *config.Config, a auth.Authenticator, client *http.Client, log *slog.Logger) *Server {
	if a == nil {
		a = auth.NewLocal(cfg.Users, auth.NewSigner(cfg.SigningKey, cfg.TokenTTL))
	}
	if client == nil {
		client = &http.Client{}
	}
	// Never follow upstream redirects: that could carry the app token elsewhere.
	c := *client
	c.Timeout = upstreamLimit
	c.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }
	if log == nil {
		log = slog.New(slog.NewTextHandler(io.Discard, nil))
	}
	return &Server{cfg: cfg, auth: a, client: &c, log: log, limit: newFailureLimiter(loginFailMax, loginFailWin)}
}

type statusWriter struct {
	http.ResponseWriter
	status int
}

func (w *statusWriter) WriteHeader(s int) { w.status = s; w.ResponseWriter.WriteHeader(s) }

func (s *Server) ServeHTTP(rw http.ResponseWriter, r *http.Request) {
	w := &statusWriter{ResponseWriter: rw, status: 200}
	// Path only: query strings may carry search terms; credentials are never logged.
	defer func() { s.log.Info("request", "method", r.Method, "path", r.URL.EscapedPath(), "status", w.status) }()
	s.route(w, r)
}

func (s *Server) route(w http.ResponseWriter, r *http.Request) {
	s.cors(w, r)
	path := r.URL.EscapedPath()

	if r.Method == http.MethodOptions && w.Header().Get("Access-Control-Allow-Origin") != "" {
		h := w.Header()
		h.Set("Access-Control-Allow-Methods", "GET, POST")
		h.Set("Access-Control-Allow-Headers", "Authorization, Content-Type, If-None-Match")
		h.Set("Access-Control-Max-Age", "600")
		w.WriteHeader(http.StatusNoContent)
		return
	}
	if path == "/healthz" {
		if r.Method != http.MethodGet && r.Method != http.MethodHead {
			w.Header().Set("Allow", "GET, HEAD")
			writeProblem(w, http.StatusMethodNotAllowed, "method_not_allowed")
			return
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = io.WriteString(w, "ok\n")
		return
	}
	if path == "/auth/login" {
		if r.Method != http.MethodPost {
			w.Header().Set("Allow", "POST")
			writeProblem(w, http.StatusMethodNotAllowed, "method_not_allowed")
			return
		}
		s.login(w, r)
		return
	}

	// Authentication precedes routing so unauthenticated callers learn nothing
	// about the allow-list and no upstream call can occur.
	// Only password checks are rate limited: a Basic attempt is refused up front
	// while the client is blocked, whereas Bearer tokens (including expired ones)
	// neither count nor get blocked.
	key := s.clientKey(r)
	if isBasic(r) && s.limit.blocked(key) {
		s.rateLimited(w)
		return
	}
	ok, attempted := s.auth.Authenticate(r)
	if !ok {
		if attempted {
			s.limit.fail(key)
		}
		w.Header().Set("WWW-Authenticate", "Bearer")
		writeProblem(w, http.StatusUnauthorized, "unauthenticated")
		return
	}

	known, upstreamPath := allowed(path)
	if !known {
		writeProblem(w, http.StatusNotFound, "not_found")
		return
	}
	if r.Method != http.MethodGet {
		w.Header().Set("Allow", "GET")
		writeProblem(w, http.StatusMethodNotAllowed, "method_not_allowed")
		return
	}
	s.forward(w, r, upstreamPath)
}

// allowed matches the contract routes against the still-escaped path, so an
// encoded slash or dot-segment can never be decoded into a different route.
func allowed(path string) (bool, string) {
	seg := strings.Split(strings.TrimPrefix(path, "/"), "/")
	safe := func(v string) bool { return v != "." && v != ".." && nameSeg.MatchString(v) }
	switch {
	case len(seg) == 1 && (seg[0] == "streams" || seg[0] == "clips" || seg[0] == "player-config"):
	case len(seg) == 2 && seg[0] == "streams" && safe(seg[1]):
	case len(seg) == 3 && seg[0] == "streams" && safe(seg[1]) && seg[2] == "status":
	case len(seg) == 2 && seg[0] == "clips" && idSeg.MatchString(seg[1]):
	case len(seg) == 3 && seg[0] == "clips" && idSeg.MatchString(seg[1]) && seg[2] == "media":
	default:
		return false, ""
	}
	return true, "/" + strings.Join(seg, "/")
}

func (s *Server) forward(w http.ResponseWriter, r *http.Request, path string) {
	target := s.cfg.APIBaseURL + "/api/v2" + path
	if r.URL.RawQuery != "" {
		target += "?" + r.URL.RawQuery
	}
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, target, nil)
	if err != nil {
		writeProblem(w, http.StatusServiceUnavailable, "service_unavailable")
		return
	}
	// Fresh header set: viewer Authorization/Cookie are never copied.
	req.Header.Set("Authorization", "Bearer "+s.cfg.AppToken)
	req.Header.Set("Accept", "application/json")
	if v := r.Header.Get("If-None-Match"); v != "" {
		req.Header.Set("If-None-Match", v)
	}

	resp, err := s.client.Do(req)
	if err != nil {
		s.log.Warn("upstream unreachable") // err text could embed the URL; omit it
		writeProblem(w, http.StatusServiceUnavailable, "service_unavailable")
		return
	}
	defer resp.Body.Close()

	st := resp.StatusCode
	if st == 502 || st == 503 || st == 504 || (st >= 300 && st < 400 && st != 304) {
		writeProblem(w, http.StatusServiceUnavailable, "service_unavailable")
		return
	}

	h := w.Header()
	for _, k := range []string{"Content-Type", "ETag"} {
		if v := resp.Header.Get(k); v != "" {
			h.Set(k, v)
		}
	}
	h.Set("Cache-Control", cacheControl(resp.Header.Get("Cache-Control"), r.URL.Query()))
	h.Set("X-Content-Type-Options", "nosniff")
	w.WriteHeader(st)
	if st != http.StatusNotModified {
		_, _ = io.Copy(w, resp.Body)
	}
}

// cacheControl enforces the contract: no-store when include=media was requested or
// upstream says no-store (exact directive match); otherwise upstream directives minus
// "public", with "private" always present.
func cacheControl(upstream string, q url.Values) string {
	for _, v := range q["include"] {
		for _, p := range strings.Split(v, ",") {
			if strings.TrimSpace(p) == "media" {
				return "no-store"
			}
		}
	}
	var keep []string
	private := false
	for _, d := range strings.Split(upstream, ",") {
		d = strings.TrimSpace(d)
		name := strings.ToLower(strings.SplitN(d, "=", 2)[0])
		switch name {
		case "":
		case "no-store":
			return "no-store"
		case "public":
		case "private":
			private = true
			keep = append(keep, d)
		default:
			keep = append(keep, d)
		}
	}
	if !private {
		keep = append([]string{"private"}, keep...)
	}
	return strings.Join(keep, ", ")
}

func (s *Server) rateLimited(w http.ResponseWriter) {
	w.Header().Set("Retry-After", "60")
	writeProblem(w, http.StatusTooManyRequests, "rate_limited")
}

func isBasic(r *http.Request) bool {
	scheme, _, _ := strings.Cut(r.Header.Get("Authorization"), " ")
	return strings.EqualFold(scheme, "Basic")
}

func (s *Server) login(w http.ResponseWriter, r *http.Request) {
	key := s.clientKey(r)
	if s.limit.blocked(key) {
		s.rateLimited(w)
		return
	}
	var body struct {
		Username string `json:"username"`
		Password string `json:"password"`
	}
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, maxLoginBody))
	tok, exp, ok := "", 0, false
	if dec.Decode(&body) == nil {
		tok, exp, ok = s.auth.Login(body.Username, body.Password)
	}
	if !ok {
		s.limit.fail(key)
		w.Header().Set("WWW-Authenticate", "Bearer")
		writeProblem(w, http.StatusUnauthorized, "unauthenticated")
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	_ = json.NewEncoder(w).Encode(map[string]any{"token": tok, "token_type": "Bearer", "expires_in": exp})
}

// cors adds minimal CORS headers only for configured origins. "*" allows any
// origin and answers with a literal "*"; otherwise the matching origin is echoed.
func (s *Server) cors(w http.ResponseWriter, r *http.Request) {
	origin := r.Header.Get("Origin")
	if origin == "" || len(s.cfg.AllowedOrigins) == 0 {
		return
	}
	for _, o := range s.cfg.AllowedOrigins {
		if o == "*" || o == origin {
			h := w.Header()
			if o == "*" {
				h.Set("Access-Control-Allow-Origin", "*")
			} else {
				h.Set("Access-Control-Allow-Origin", origin)
				h.Add("Vary", "Origin")
			}
			h.Set("Access-Control-Expose-Headers", "ETag")
			return
		}
	}
}

// clientKey identifies the caller for rate limiting. It is the peer address unless
// TRUSTED_PROXY_HEADER names a header set by a trusted TLS front end; the header is
// client-controlled otherwise, so it is opt-in. A multi-hop value uses its last
// entry (the one appended by the trusted proxy); an unparsable value falls back to the peer.
func (s *Server) clientKey(r *http.Request) string {
	if h := s.cfg.TrustedProxyHeader; h != "" {
		v := r.Header.Get(h)
		if i := strings.LastIndex(v, ","); i >= 0 {
			v = v[i+1:]
		}
		if ip := net.ParseIP(strings.TrimSpace(v)); ip != nil {
			return ip.String()
		}
	}
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}
