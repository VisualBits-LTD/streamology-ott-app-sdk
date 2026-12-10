// Package auth holds viewer credential verification and signed viewer tokens.
package auth

import (
	"crypto/pbkdf2"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"errors"
	"fmt"
	"strconv"
	"strings"
)

const (
	hashScheme = "pbkdf2-sha256"
	// Shared VIEWER_USERS hash format (proxy/CONTRACT.md): 100000 iterations is the
	// ceiling Cloudflare Workers allow, so both proxies generate and accept at most that.
	defaultIter   = 100000
	maxIter       = 100000
	saltLen       = 16
	derivedKeyLen = 32
)

// HashPassword returns "pbkdf2-sha256$<iterations>$<salt>$<key>" with URL-safe
// base64 without padding, the format shared with the Worker proxy.
func HashPassword(password string) (string, error) {
	return hashWith(password, defaultIter)
}

func hashWith(password string, iter int) (string, error) {
	salt := make([]byte, saltLen)
	if _, err := rand.Read(salt); err != nil {
		return "", err
	}
	key, err := pbkdf2.Key(sha256.New, password, salt, iter, derivedKeyLen)
	if err != nil {
		return "", err
	}
	enc := base64.RawURLEncoding
	return fmt.Sprintf("%s$%d$%s$%s", hashScheme, iter, enc.EncodeToString(salt), enc.EncodeToString(key)), nil
}

// VerifyPassword compares in constant time. Malformed hashes never verify.
func VerifyPassword(password, encoded string) bool {
	iter, salt, want, err := parseHash(encoded)
	if err != nil {
		return false
	}
	got, err := pbkdf2.Key(sha256.New, password, salt, iter, len(want))
	if err != nil {
		return false
	}
	return subtle.ConstantTimeCompare(got, want) == 1
}

// ValidateHash reports whether encoded is a well-formed password hash.
func ValidateHash(encoded string) error {
	_, _, _, err := parseHash(encoded)
	return err
}

func parseHash(encoded string) (int, []byte, []byte, error) {
	parts := strings.Split(encoded, "$")
	if len(parts) != 4 || parts[0] != hashScheme {
		return 0, nil, nil, errors.New("unsupported password hash format")
	}
	iter, err := strconv.Atoi(parts[1])
	if err != nil || iter < 1 || iter > maxIter {
		return 0, nil, nil, errors.New("invalid iteration count")
	}
	salt, err := decodeB64(parts[2])
	if err != nil || len(salt) == 0 {
		return 0, nil, nil, errors.New("invalid salt")
	}
	key, err := decodeB64(parts[3])
	if err != nil || len(key) == 0 {
		return 0, nil, nil, errors.New("invalid key")
	}
	return iter, salt, key, nil
}

// decodeB64 accepts the URL-safe alphabet (canonical) and the standard alphabet,
// with or without padding, so hashes from either tool load.
func decodeB64(v string) ([]byte, error) {
	v = strings.TrimRight(v, "=")
	v = strings.NewReplacer("+", "-", "/", "_").Replace(v)
	return base64.RawURLEncoding.DecodeString(v)
}
