// Package config loads the proxy configuration from the environment.
package config

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/auth"
)

type Config struct {
	APIBaseURL     string // no trailing slash, HTTPS
	AppToken       string
	Users          []auth.User
	SigningKey     []byte
	TokenTTL       time.Duration
	AllowedOrigins []string
	ListenAddr     string
	// TrustedProxyHeader, when set, names the header a trusted TLS front end uses to pass the client IP.
	TrustedProxyHeader string
}

// Load reads the shared contract names plus LISTEN_ADDR (default :8080).
func Load(getenv func(string) string) (*Config, error) {
	c := &Config{ListenAddr: getenv("LISTEN_ADDR"), TokenTTL: time.Hour}
	if c.ListenAddr == "" {
		c.ListenAddr = ":8080"
	}
	var errs []error

	base := strings.TrimRight(getenv("STREAMOLOGY_API_BASE_URL"), "/")
	if u, err := url.Parse(base); err != nil || u.Scheme != "https" || u.Host == "" || u.RawQuery != "" || u.Fragment != "" {
		errs = append(errs, errors.New("STREAMOLOGY_API_BASE_URL must be an https URL origin"))
	}
	c.APIBaseURL = base

	if c.AppToken = getenv("STREAMOLOGY_APP_TOKEN"); c.AppToken == "" {
		errs = append(errs, errors.New("STREAMOLOGY_APP_TOKEN is required"))
	}
	if key := getenv("TOKEN_SIGNING_KEY"); len(key) < 32 {
		errs = append(errs, errors.New("TOKEN_SIGNING_KEY is required (min 32 characters)"))
	} else {
		c.SigningKey = []byte(key)
	}

	if err := json.Unmarshal([]byte(getenv("VIEWER_USERS")), &c.Users); err != nil || len(c.Users) == 0 {
		errs = append(errs, errors.New("VIEWER_USERS must be a non-empty JSON list of {username, password_hash}"))
	}
	for i, u := range c.Users {
		if u.Username == "" {
			errs = append(errs, fmt.Errorf("VIEWER_USERS[%d]: empty username", i))
		}
		if err := auth.ValidateHash(u.PasswordHash); err != nil {
			errs = append(errs, fmt.Errorf("VIEWER_USERS[%d]: %v", i, err))
		}
	}

	if v := getenv("TOKEN_TTL_SECONDS"); v != "" {
		n, err := strconv.Atoi(v)
		if err != nil || n <= 0 {
			errs = append(errs, errors.New("TOKEN_TTL_SECONDS must be a positive integer"))
		} else {
			c.TokenTTL = time.Duration(n) * time.Second
		}
	}
	c.TrustedProxyHeader = http.CanonicalHeaderKey(strings.TrimSpace(getenv("TRUSTED_PROXY_HEADER")))
	for _, o := range strings.Split(getenv("ALLOWED_ORIGINS"), ",") {
		if o = strings.TrimSpace(o); o != "" {
			c.AllowedOrigins = append(c.AllowedOrigins, o)
		}
	}
	// Errors name variables only, never values.
	return c, errors.Join(errs...)
}

func Env(k string) string { return os.Getenv(k) }
