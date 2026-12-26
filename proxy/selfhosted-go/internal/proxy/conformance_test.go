package proxy_test

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/auth"
	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/config"
	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/proxy"
)

const (
	appToken  = "TEST-APP-TOKEN"
	password  = "TEST-PASSWORD"
	signKey   = "test-signing-key-test-signing-key-0123"
	repoRoot  = "../../../.."
	fixtureDr = repoRoot + "/fixtures/mock-proxy/"
)

type recorded struct {
	path, query string
	header      http.Header
}

type stubSpec struct {
	Status      int               `json:"status"`
	BodyFixture string            `json:"body_fixture"`
	Headers     map[string]string `json:"headers"`
}

type requestSpec struct {
	Method  string            `json:"method"`
	Path    string            `json:"path"`
	Headers map[string]string `json:"headers"`
	JSON    json.RawMessage   `json:"json"`
}

type beforeSpec struct {
	Auth    string      `json:"auth"`
	Request requestSpec `json:"request"`
	Times   int         `json:"times"`
}

type caseSpec struct {
	ID       string            `json:"id"`
	Auth     string            `json:"auth"`
	Env      map[string]string `json:"env"`
	Stub     *stubSpec         `json:"stub"`
	Before   []beforeSpec      `json:"before"`
	Request  requestSpec       `json:"request"`
	Upstream json.RawMessage   `json:"upstream"`
	Expect   struct {
		Status           int               `json:"status"`
		Headers          map[string]string `json:"headers"`
		BodyFixture      string            `json:"body_fixture"`
		Match            string            `json:"match"`
		HeadersAbsent    []string          `json:"headers_absent"`
		ProblemCode      string            `json:"problem_code"`
		ProblemTitle     string            `json:"problem_title"`
		AbsentEverywhere []string          `json:"absent_everywhere"`
	} `json:"expect"`
}

type upstreamSpec struct {
	Path          string   `json:"path"`
	Query         string   `json:"query"`
	DropsHeaders  []string `json:"drops_headers"`
	AttachesToken bool     `json:"attaches_app_token"`
}

type syncBuf struct {
	mu sync.Mutex
	b  bytes.Buffer
}

func (s *syncBuf) Write(p []byte) (int, error) { s.mu.Lock(); defer s.mu.Unlock(); return s.b.Write(p) }
func (s *syncBuf) String() string              { s.mu.Lock(); defer s.mu.Unlock(); return s.b.String() }

func fixture(t *testing.T, name string) []byte {
	t.Helper()
	b, err := os.ReadFile(filepath.Join(fixtureDr, name))
	if err != nil {
		t.Fatal(err)
	}
	return b
}

func defaultFixture(path, query string) string {
	switch {
	case path == "/api/v2/streams":
		return "streams-list.json"
	case path == "/api/v2/streams/status":
		return "streams-status.json"
	case strings.HasSuffix(path, "/status"):
		return "stream-status.json"
	case path == "/api/v2/player-config":
		return "player-config.json"
	case strings.HasPrefix(path, "/api/v2/streams/"):
		return "stream-detail.json"
	case path == "/api/v2/clips" && query == "tag=news&tag_match=all":
		return "clips-list-tag-news.json"
	case path == "/api/v2/clips":
		return "clips-list.json"
	case strings.HasSuffix(path, "/media"):
		return "clip-media.json"
	case strings.HasPrefix(path, "/api/v2/clips/"):
		return "clip-detail.json"
	}
	return "error-404.json"
}

type harness struct {
	url    string
	srv    *proxy.Server
	signer *auth.Signer
	logs   *syncBuf
	mu     sync.Mutex
	reqs   []recorded
	stub   *stubSpec
	etag   string
}

func (h *harness) upstreamRequests() []recorded {
	h.mu.Lock()
	defer h.mu.Unlock()
	return append([]recorded(nil), h.reqs...)
}

func newHarness(t *testing.T, stub *stubSpec, env ...map[string]string) *harness {
	t.Helper()
	h := &harness{stub: stub, logs: &syncBuf{}}
	up := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h.mu.Lock()
		h.reqs = append(h.reqs, recorded{r.URL.Path, r.URL.RawQuery, r.Header.Clone()})
		h.mu.Unlock()
		w.Header().Set("Set-Cookie", "upstream=1")
		w.Header().Set("Server", "api-internal")
		if h.etag != "" {
			w.Header().Set("ETag", h.etag)
			if r.Header.Get("If-None-Match") == h.etag {
				w.WriteHeader(http.StatusNotModified)
				return
			}
		}
		status, body := 200, defaultFixture(r.URL.Path, r.URL.RawQuery)
		if h.stub != nil {
			if h.stub.Status != 0 {
				status = h.stub.Status
			}
			if h.stub.BodyFixture != "" {
				body = h.stub.BodyFixture
			}
		}
		if h.stub != nil {
			for k, v := range h.stub.Headers {
				w.Header().Set(k, v)
			}
		}
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(status)
		_, _ = w.Write(fixture(t, body))
	}))
	t.Cleanup(up.Close)

	hash, err := auth.HashPassword(password)
	if err != nil {
		t.Fatal(err)
	}
	cfg := &config.Config{
		APIBaseURL: up.URL, AppToken: appToken,
		Users:      []auth.User{{Username: "viewer", PasswordHash: hash}},
		SigningKey: []byte(signKey), TokenTTL: time.Hour,
	}
	if len(env) > 0 {
		for _, o := range strings.Split(env[0]["ALLOWED_ORIGINS"], ",") {
			if o = strings.TrimSpace(o); o != "" {
				cfg.AllowedOrigins = append(cfg.AllowedOrigins, o)
			}
		}
	}
	h.signer = auth.NewSigner(cfg.SigningKey, cfg.TokenTTL)
	logger := slog.New(slog.NewTextHandler(h.logs, nil))
	h.srv = proxy.New(cfg, nil, up.Client(), logger)
	front := httptest.NewServer(h.srv)
	t.Cleanup(front.Close)
	h.url = front.URL
	return h
}

func (h *harness) do(t *testing.T, method, path string, hdr map[string]string, body io.Reader) (*http.Response, []byte) {
	t.Helper()
	req, err := http.NewRequest(method, h.url+path, body)
	if err != nil {
		t.Fatal(err)
	}
	for k, v := range hdr {
		req.Header.Set(k, v)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	return resp, b
}

// send issues a case request with the named credential kind (see conformance/SPEC.md).
func (h *harness) send(t *testing.T, kind string, r requestSpec) (*http.Response, []byte) {
	t.Helper()
	hdr := map[string]string{}
	for k, v := range r.Headers {
		hdr[k] = v
	}
	switch kind {
	case "bearer":
		tok, _ := h.signer.Issue("viewer")
		hdr["Authorization"] = "Bearer " + tok
	case "expired":
		old := auth.NewSigner([]byte(signKey), time.Hour)
		old.SetClock(func() time.Time { return time.Now().Add(-2 * time.Hour) })
		tok, _ := old.Issue("viewer")
		hdr["Authorization"] = "Bearer " + tok
	case "bearer-forged":
		tok, _ := auth.NewSigner([]byte("another-key-another-key-another-key"), time.Hour).Issue("viewer")
		hdr["Authorization"] = "Bearer " + tok
	case "basic":
		hdr["Authorization"] = "Basic " + base64.StdEncoding.EncodeToString([]byte("viewer:"+password))
	case "basic-bad":
		hdr["Authorization"] = "Basic " + base64.StdEncoding.EncodeToString([]byte("viewer:wrong"))
	}
	var body io.Reader
	if len(r.JSON) > 0 {
		body = bytes.NewReader(r.JSON)
		hdr["Content-Type"] = "application/json"
	}
	return h.do(t, r.Method, r.Path, hdr, body)
}

func jsonEqual(t *testing.T, got, want []byte) bool {
	t.Helper()
	var a, b any
	if json.Unmarshal(got, &a) != nil || json.Unmarshal(want, &b) != nil {
		return false
	}
	return reflect.DeepEqual(a, b)
}

func TestConformance(t *testing.T) {
	var suite struct {
		Cases []caseSpec `json:"cases"`
	}
	raw, err := os.ReadFile(repoRoot + "/proxy/conformance/cases.json")
	if err != nil {
		t.Fatal(err)
	}
	if err := json.Unmarshal(raw, &suite); err != nil {
		t.Fatal(err)
	}
	for _, c := range suite.Cases {
		t.Run(c.ID, func(t *testing.T) {
			h := newHarness(t, c.Stub, c.Env)
			for _, b := range c.Before {
				for i := 0; i < b.Times; i++ {
					h.send(t, b.Auth, b.Request)
				}
				// Setup requests are not asserted; the upstream log only covers the main request.
			}
			h.mu.Lock()
			h.reqs = nil
			h.mu.Unlock()
			resp, got := h.send(t, c.Auth, c.Request)

			if resp.StatusCode != c.Expect.Status {
				t.Fatalf("status = %d, want %d (%s)", resp.StatusCode, c.Expect.Status, got)
			}
			for k, v := range c.Expect.Headers {
				if resp.Header.Get(k) != v {
					t.Errorf("header %s = %q, want %q", k, resp.Header.Get(k), v)
				}
			}
			if c.Expect.BodyFixture != "" {
				want := fixture(t, c.Expect.BodyFixture)
				if c.Expect.Match == "keys" {
					var a, b map[string]any
					_ = json.Unmarshal(got, &a)
					_ = json.Unmarshal(want, &b)
					for k := range b {
						if _, ok := a[k]; !ok {
							t.Errorf("missing key %q in %s", k, got)
						}
					}
				} else if !jsonEqual(t, got, want) {
					t.Errorf("body mismatch:\n got %s\nwant %s", got, want)
				}
			}
			for _, k := range c.Expect.HeadersAbsent {
				if resp.Header.Get(k) != "" {
					t.Errorf("header %s present: %q", k, resp.Header.Get(k))
				}
			}
			if c.Expect.ProblemTitle != "" {
				var p struct {
					Title string `json:"title"`
				}
				_ = json.Unmarshal(got, &p)
				if p.Title != c.Expect.ProblemTitle {
					t.Errorf("problem title = %q, want %q", p.Title, c.Expect.ProblemTitle)
				}
			}
			if c.Expect.ProblemCode != "" {
				var p struct {
					Code string `json:"code"`
				}
				_ = json.Unmarshal(got, &p)
				if p.Code != c.Expect.ProblemCode {
					t.Errorf("problem code = %q, want %q", p.Code, c.Expect.ProblemCode)
				}
			}

			reqs := h.upstreamRequests()
			if string(c.Upstream) == `"none"` {
				if len(reqs) != 0 {
					t.Fatalf("expected no upstream call, got %d", len(reqs))
				}
			} else {
				var u upstreamSpec
				_ = json.Unmarshal(c.Upstream, &u)
				if len(reqs) != 1 {
					t.Fatalf("expected 1 upstream call, got %d", len(reqs))
				}
				r := reqs[0]
				if r.path != u.Path || r.query != u.Query {
					t.Errorf("upstream = %s?%s, want %s?%s", r.path, r.query, u.Path, u.Query)
				}
				if u.AttachesToken && r.header.Get("Authorization") != "Bearer "+appToken {
					t.Error("app token not attached upstream")
				}
				for _, d := range u.DropsHeaders {
					if r.header.Get(d) != "" {
						t.Errorf("header %s forwarded upstream", d)
					}
				}
				if strings.Contains(r.header.Get("Authorization"), "viewer") || r.header.Get("Cookie") != "" {
					t.Error("viewer credentials leaked upstream")
				}
			}

			// Every case is also a secrecy check over responses and logs.
			everything := string(got) + h.logs.String()
			for k, vs := range resp.Header {
				everything += k + strings.Join(vs, ",")
			}
			for _, s := range append(c.Expect.AbsentEverywhere, appToken, password) {
				if strings.Contains(everything, s) {
					t.Errorf("%q found in response or logs", s)
				}
			}
			if resp.Header.Get("Set-Cookie") != "" || resp.Header.Get("Server") != "" {
				t.Error("upstream Set-Cookie/Server leaked")
			}
		})
	}
}

func TestAuthModes(t *testing.T) {
	h := newHarness(t, nil)
	tok, _ := h.signer.Issue("viewer")
	expired := auth.NewSigner([]byte(signKey), time.Hour)
	expired.SetClock(func() time.Time { return time.Now().Add(-2 * time.Hour) })
	oldTok, _ := expired.Issue("viewer")
	forged, _ := auth.NewSigner([]byte("another-key-another-key-another-key"), time.Hour).Issue("viewer")

	for name, tc := range map[string]struct {
		authz string
		want  int
	}{
		"valid bearer": {"Bearer " + tok, 200},
		"basic":        {"Basic dmlld2VyOlRFU1QtUEFTU1dPUkQ=", 200}, // viewer:TEST-PASSWORD
		"basic wrong":  {"Basic dmlld2VyOndyb25n", 401},
		"expired":      {"Bearer " + oldTok, 401},
		"forged":       {"Bearer " + forged, 401},
		"garbage":      {"Bearer nope", 401},
		"none":         {"", 401},
	} {
		hdr := map[string]string{}
		if tc.authz != "" {
			hdr["Authorization"] = tc.authz
		}
		resp, _ := h.do(t, "GET", "/streams", hdr, nil)
		if resp.StatusCode != tc.want {
			t.Errorf("%s: status %d, want %d", name, resp.StatusCode, tc.want)
		}
		if tc.want == 401 && resp.Header.Get("WWW-Authenticate") != "Bearer" {
			t.Errorf("%s: missing WWW-Authenticate", name)
		}
	}
}

func TestLoginTokenWorks(t *testing.T) {
	h := newHarness(t, nil)
	_, b := h.do(t, "POST", "/auth/login", nil, strings.NewReader(`{"username":"viewer","password":"`+password+`"}`))
	var out struct {
		Token     string `json:"token"`
		ExpiresIn int    `json:"expires_in"`
	}
	if err := json.Unmarshal(b, &out); err != nil || out.Token == "" || out.ExpiresIn != 3600 {
		t.Fatalf("bad login response %s", b)
	}
	resp, _ := h.do(t, "GET", "/clips/812", map[string]string{"Authorization": "Bearer " + out.Token}, nil)
	if resp.StatusCode != 200 {
		t.Fatalf("issued token rejected: %d", resp.StatusCode)
	}
}

func TestLoginRateLimit(t *testing.T) {
	h := newHarness(t, nil)
	var last int
	for i := 0; i < 8; i++ {
		resp, _ := h.do(t, "POST", "/auth/login", nil, strings.NewReader(`{"username":"viewer","password":"bad"}`))
		last = resp.StatusCode
	}
	if last != 429 {
		t.Fatalf("status %d, want 429", last)
	}
	// Correct credentials are also blocked while the client is rate limited.
	resp, _ := h.do(t, "POST", "/auth/login", nil, strings.NewReader(`{"username":"viewer","password":"`+password+`"}`))
	if resp.StatusCode != 429 {
		t.Fatalf("status %d, want 429", resp.StatusCode)
	}
}

func TestMethodsAndAllowList(t *testing.T) {
	h := newHarness(t, nil)
	tok, _ := h.signer.Issue("viewer")
	a := map[string]string{"Authorization": "Bearer " + tok}
	for _, p := range []string{"/streams", "/streams/demo", "/clips", "/clips/1", "/clips/1/media", "/streams/status", "/streams/demo/status", "/player-config"} {
		for _, m := range []string{"POST", "PUT", "PATCH", "DELETE"} {
			resp, _ := h.do(t, m, p, a, nil)
			if resp.StatusCode != 405 || resp.Header.Get("Allow") != "GET" {
				t.Errorf("%s %s: %d Allow=%q", m, p, resp.StatusCode, resp.Header.Get("Allow"))
			}
		}
	}
	for _, p := range []string{"/", "/clips/abc", "/clips/1/other", "/streams/%2e%2e", "/streams/..", "/streams/a%2Fb", "/clips/1%2Fmedia", "/clips/1/media/x", "/api/v2/clips", "/streams/", "/streams/a/status/x", "/streams/a%2Fb/status", "/player-config/x"} {
		resp, _ := h.do(t, "GET", p, a, nil)
		if resp.StatusCode != 404 {
			t.Errorf("GET %s: %d, want 404", p, resp.StatusCode)
		}
	}
	if n := len(h.upstreamRequests()); n != 0 {
		t.Errorf("%d upstream calls for rejected requests", n)
	}
}

func TestETagPassthroughAndCaching(t *testing.T) {
	h := newHarness(t, nil)
	h.etag = `"v1"`
	tok, _ := h.signer.Issue("viewer")
	a := map[string]string{"Authorization": "Bearer " + tok, "If-None-Match": `"v1"`}
	resp, _ := h.do(t, "GET", "/streams", a, nil)
	if resp.StatusCode != 304 || resp.Header.Get("ETag") != `"v1"` {
		t.Fatalf("got %d etag %q", resp.StatusCode, resp.Header.Get("ETag"))
	}
	resp, _ = h.do(t, "GET", "/clips?include=media", map[string]string{"Authorization": "Bearer " + tok}, nil)
	if resp.Header.Get("Cache-Control") != "no-store" {
		t.Errorf("include=media Cache-Control = %q", resp.Header.Get("Cache-Control"))
	}
	resp, _ = h.do(t, "GET", "/streams", map[string]string{"Authorization": "Bearer " + tok}, nil)
	if !strings.Contains(resp.Header.Get("Cache-Control"), "private") || resp.Header.Get("X-Content-Type-Options") != "nosniff" {
		t.Errorf("headers: %v", resp.Header)
	}
}

func TestUpstreamUnreachable(t *testing.T) {
	h := newHarness(t, nil)
	tok, _ := h.signer.Issue("viewer")
	hash, _ := auth.HashPassword(password)
	cfg := &config.Config{APIBaseURL: "https://127.0.0.1:1", AppToken: appToken, Users: []auth.User{{Username: "viewer", PasswordHash: hash}}, SigningKey: []byte(signKey), TokenTTL: time.Hour}
	front := httptest.NewServer(proxy.New(cfg, nil, nil, nil))
	defer front.Close()
	req, _ := http.NewRequest("GET", front.URL+"/streams", nil)
	req.Header.Set("Authorization", "Bearer "+tok)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	b, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != 503 || !strings.Contains(string(b), "service_unavailable") || strings.Contains(string(b), appToken) {
		t.Fatalf("got %d %s", resp.StatusCode, b)
	}
}

// customAuth shows the pluggable hook: a static API key replaces the local verifier.
type customAuth struct{}

func (customAuth) Login(string, string) (string, int, bool) { return "", 0, false }
func (customAuth) Authenticate(r *http.Request) (bool, bool) {
	k := r.Header.Get("X-Key")
	return k == "k1", k != ""
}

func TestPluggableAuth(t *testing.T) {
	up := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { _, _ = w.Write([]byte("{}")) }))
	defer up.Close()
	cfg := &config.Config{APIBaseURL: up.URL, AppToken: appToken}
	front := httptest.NewServer(proxy.New(cfg, customAuth{}, up.Client(), nil))
	defer front.Close()
	for key, want := range map[string]int{"k1": 200, "bad": 401, "": 401} {
		req, _ := http.NewRequest("GET", front.URL+"/streams", nil)
		if key != "" {
			req.Header.Set("X-Key", key)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		resp.Body.Close()
		if resp.StatusCode != want {
			t.Errorf("key %q: %d, want %d", key, resp.StatusCode, want)
		}
	}
}

func TestCORSAndHealthz(t *testing.T) {
	h := newHarness(t, nil)
	if resp, _ := h.do(t, "GET", "/healthz", nil, nil); resp.StatusCode != 200 {
		t.Errorf("healthz %d", resp.StatusCode)
	}
	// No origins configured: no CORS headers (more cases live in cases.json).
	resp, _ := h.do(t, "GET", "/healthz", map[string]string{"Origin": "https://x.example"}, nil)
	if resp.Header.Get("Access-Control-Allow-Origin") != "" {
		t.Error("CORS header without configured origins")
	}
}

type passwordVectors struct {
	Vectors []struct {
		ID       string `json:"id"`
		Hash     string `json:"hash"`
		Password string `json:"password"`
		Valid    bool   `json:"valid"`
	} `json:"vectors"`
}

// TestPasswordVectors checks the shared hash format: hashes produced by either
// proxy's tool (and both base64 alphabets) verify identically in both proxies.
func TestPasswordVectors(t *testing.T) {
	raw, err := os.ReadFile(repoRoot + "/proxy/conformance/password-vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	var pv passwordVectors
	if err := json.Unmarshal(raw, &pv); err != nil {
		t.Fatal(err)
	}
	for _, v := range pv.Vectors {
		if got := auth.VerifyPassword(v.Password, v.Hash); got != v.Valid {
			t.Errorf("%s: verify = %v, want %v", v.ID, got, v.Valid)
		}
		if v.Valid && auth.ValidateHash(v.Hash) != nil {
			t.Errorf("%s: config validation rejects a verifiable hash", v.ID)
		}
		if !v.Valid && v.Password == password && auth.ValidateHash(v.Hash) == nil {
			t.Errorf("%s: invalid hash passed config validation", v.ID)
		}
	}
}

func TestGeneratedHashFormat(t *testing.T) {
	h, err := auth.HashPassword(password)
	if err != nil {
		t.Fatal(err)
	}
	parts := strings.Split(h, "$")
	if len(parts) != 4 || parts[1] != "100000" || strings.ContainsAny(h, "+/=") {
		t.Fatalf("unexpected hash shape %q", h)
	}
}

func TestTrustedProxyHeader(t *testing.T) {
	// Bad logins from distinct client IPs behind one trusted front end are limited separately.
	up := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	defer up.Close()
	hash, _ := auth.HashPassword(password)
	cfg := &config.Config{APIBaseURL: up.URL, AppToken: appToken, Users: []auth.User{{Username: "viewer", PasswordHash: hash}}, SigningKey: []byte(signKey), TokenTTL: time.Hour, TrustedProxyHeader: "X-Real-Ip"}
	front := httptest.NewServer(proxy.New(cfg, nil, up.Client(), nil))
	defer front.Close()
	login := func(ip string) int {
		req, _ := http.NewRequest("POST", front.URL+"/auth/login", strings.NewReader(`{"username":"viewer","password":"bad"}`))
		if ip != "" {
			req.Header.Set("X-Real-Ip", ip)
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		resp.Body.Close()
		return resp.StatusCode
	}
	for i := 0; i < 5; i++ {
		login("198.51.100.1")
	}
	if got := login("198.51.100.1"); got != 429 {
		t.Errorf("same client: %d, want 429", got)
	}
	if got := login("198.51.100.2"); got != 401 {
		t.Errorf("other client: %d, want 401", got)
	}
	// Garbage or missing header falls back to the peer address (a separate bucket).
	if got := login("not-an-ip"); got != 401 {
		t.Errorf("fallback: %d, want 401", got)
	}
}
