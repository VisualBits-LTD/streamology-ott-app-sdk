package auth

import (
	"crypto/hmac"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"strings"
	"time"
)

type claims struct {
	Sub string `json:"sub"`
	Iat int64  `json:"iat"`
	Exp int64  `json:"exp"`
}

// Signer issues and verifies HMAC-SHA256 viewer tokens: b64url(claims).b64url(mac).
type Signer struct {
	key []byte
	ttl time.Duration
	now func() time.Time
}

func NewSigner(key []byte, ttl time.Duration) *Signer {
	return &Signer{key: key, ttl: ttl, now: time.Now}
}

// SetClock replaces the time source (tests).
func (s *Signer) SetClock(now func() time.Time) { s.now = now }

func (s *Signer) TTL() time.Duration { return s.ttl }

func (s *Signer) mac(payload string) []byte {
	m := hmac.New(sha256.New, s.key)
	m.Write([]byte(payload))
	return m.Sum(nil)
}

func (s *Signer) Issue(subject string) (string, error) {
	now := s.now()
	raw, err := json.Marshal(claims{Sub: subject, Iat: now.Unix(), Exp: now.Add(s.ttl).Unix()})
	if err != nil {
		return "", err
	}
	enc := base64.RawURLEncoding
	payload := enc.EncodeToString(raw)
	return payload + "." + enc.EncodeToString(s.mac(payload)), nil
}

// Verify returns the subject of a valid, unexpired token.
func (s *Signer) Verify(token string) (string, error) {
	payload, sig, ok := strings.Cut(token, ".")
	if !ok {
		return "", errors.New("malformed token")
	}
	enc := base64.RawURLEncoding
	got, err := enc.DecodeString(sig)
	if err != nil || !hmac.Equal(got, s.mac(payload)) {
		return "", errors.New("bad signature")
	}
	raw, err := enc.DecodeString(payload)
	if err != nil {
		return "", errors.New("malformed token")
	}
	var c claims
	if err := json.Unmarshal(raw, &c); err != nil || c.Sub == "" {
		return "", errors.New("malformed token")
	}
	if s.now().Unix() >= c.Exp {
		return "", errors.New("expired token")
	}
	return c.Sub, nil
}
