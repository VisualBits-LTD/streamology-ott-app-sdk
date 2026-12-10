package auth

import (
	"net/http"
	"strings"
)

// Authenticator is the pluggable auth hook (JWT/OIDC can replace the default).
// Login handles POST /auth/login credentials; Authenticate checks a request on
// protected routes. Implementations must not log credentials.
type Authenticator interface {
	// Login validates credentials and returns a bearer token and its TTL in seconds.
	Login(username, password string) (token string, expiresIn int, ok bool)
	// Authenticate reports whether the request carries a valid credential.
	// attempted is true only when a password was checked (HTTP Basic); failures of
	// those checks feed the rate limiter. Bearer token failures never count.
	Authenticate(r *http.Request) (ok bool, attempted bool)
}

type User struct {
	Username     string `json:"username"`
	PasswordHash string `json:"password_hash"`
}

// Local verifies users from a static list and signed bearer tokens, with HTTP Basic fallback.
type Local struct {
	users  map[string]string
	signer *Signer
	dummy  string
}

func NewLocal(users []User, signer *Signer) *Local {
	m := make(map[string]string, len(users))
	for _, u := range users {
		m[u.Username] = u.PasswordHash
	}
	// Unknown usernames still burn a hash computation to blunt user enumeration by timing.
	dummy, _ := hashWith("dummy", defaultIter)
	return &Local{users: m, signer: signer, dummy: dummy}
}

func (l *Local) check(username, password string) bool {
	hash, found := l.users[username]
	if !found {
		VerifyPassword(password, l.dummy)
		return false
	}
	return VerifyPassword(password, hash)
}

func (l *Local) Login(username, password string) (string, int, bool) {
	if !l.check(username, password) {
		return "", 0, false
	}
	tok, err := l.signer.Issue(username)
	if err != nil {
		return "", 0, false
	}
	return tok, int(l.signer.TTL().Seconds()), true
}

func (l *Local) Authenticate(r *http.Request) (bool, bool) {
	h := r.Header.Get("Authorization")
	scheme, cred, _ := strings.Cut(h, " ")
	switch {
	case strings.EqualFold(scheme, "Bearer"):
		_, err := l.signer.Verify(strings.TrimSpace(cred))
		return err == nil, false
	case strings.EqualFold(scheme, "Basic"):
		u, p, ok := r.BasicAuth()
		return ok && l.check(u, p), true
	}
	return false, false
}
