package config

import (
	"strings"
	"testing"

	"github.com/streamology/ott-sdk/proxy/selfhosted-go/internal/auth"
)

func TestHTTPSOnlyAndNoSecretEcho(t *testing.T) {
	h, _ := auth.HashPassword("pw")
	env := map[string]string{
		"CONSOLE_BASE_URL": "http://console.example", "CONSOLE_APP_TOKEN": "SECRET-TOKEN",
		"TOKEN_SIGNING_KEY": strings.Repeat("k", 32), "VIEWER_USERS": `[{"username":"v","password_hash":"` + h + `"}]`,
	}
	_, err := Load(func(k string) string { return env[k] })
	if err == nil || !strings.Contains(err.Error(), "https") || strings.Contains(err.Error(), "SECRET-TOKEN") {
		t.Fatalf("err = %v", err)
	}
	env["CONSOLE_BASE_URL"] = "https://console.example/"
	c, err := Load(func(k string) string { return env[k] })
	if err != nil || c.ConsoleBaseURL != "https://console.example" {
		t.Fatalf("%v %+v", err, c)
	}
}
