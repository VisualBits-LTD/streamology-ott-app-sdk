package proxy

import (
	"encoding/json"
	"net/http"
)

var problemTitles = map[string]string{
	"unauthenticated":     "Unauthenticated",
	"not_found":           "Not Found",
	"method_not_allowed":  "Method Not Allowed",
	"rate_limited":        "Too Many Requests",
	"service_unavailable": "Service Unavailable",
	"bad_request":         "Bad Request",
}

// writeProblem emits an RFC 9457 problem+json body with a stable code.
func writeProblem(w http.ResponseWriter, status int, code string) {
	h := w.Header()
	h.Set("Content-Type", "application/problem+json")
	h.Set("Cache-Control", "no-store")
	h.Set("X-Content-Type-Options", "nosniff")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]any{
		"type":   "https://docs.streamology.live/problems/" + code,
		"title":  problemTitles[code],
		"status": status,
		"code":   code,
	})
}
