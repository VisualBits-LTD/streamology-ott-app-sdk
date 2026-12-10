# proxy/selfhosted-go/AGENTS.md

Status: **implemented** (Go 1.24+, standard library only). Self-hosted proxy, behaviorally identical to `proxy/cloudflare-worker` per `proxy/CONTRACT.md`. Read the root `AGENTS.md` and `proxy/CONTRACT.md` first.

## Layout
- `cmd/proxy` entry point: `serve` (default), `hash-password`, `healthcheck`.
- `internal/proxy` handler (routing, forwarding, CORS, failed-auth rate limit, problem+json) and the conformance test.
- `internal/auth` PBKDF2 password hashes, HMAC viewer tokens, and the `Authenticator` interface (the pluggable auth hook; pass another implementation to `proxy.New`).
- `internal/config` environment loading and validation (errors name variables, never values).

## Prerequisites
Go 1.24+ (`scripts/doctor proxy/selfhosted-go`). Docker is optional (image/compose only).

## Configuration (environment)
`STREAMOLOGY_API_BASE_URL` (https only), `STREAMOLOGY_APP_TOKEN`, `VIEWER_USERS` (JSON `[{"username","password_hash"}]`), `TOKEN_SIGNING_KEY` (>= 32 chars), `TOKEN_TTL_SECONDS` (default 3600), `ALLOWED_ORIGINS` (comma list or `*`, default none), `TRUSTED_PROXY_HEADER` (optional, see TLS front end), `LISTEN_ADDR` (default `:8080`). See `.env.example`. Never request, print or commit values; never bake them into an image.

Create a password hash without putting the password in argv or history:
```sh
read -rs PW && printf '%s\n' "$PW" | ./bin/proxy hash-password   # prints pbkdf2-sha256$100000$<salt>$<key>
```

## Commands
Run from the repo root with `COMPONENT=proxy/selfhosted-go`, or directly in this directory. Targets run under `nice -n 19`.
- `make bootstrap` downloads modules. Expect `"status":"passed"`.
- `make validate` gofmt check plus `go vet`. Expect `"status":"passed"`.
- `make test` runs `proxy/conformance/cases.json` (every case in the file) against a TLS stub Streamology API serving `fixtures/mock-proxy/`, plus auth, rate limit, allow-list, ETag, pluggable-auth and config tests. Expect `ok` for every package and `"status":"passed"`.
- `make build` writes `bin/proxy` (static, `CGO_ENABLED=0`).
- `make smoke` runs the binary with placeholder config and checks `healthz=200 unauth=401 badlogin=401 login=token`. It needs `curl` and port 18080 free.
- `make image` builds `streamology-ott-proxy:dev` (multi-stage, distroless nonroot).

## TLS front end
The proxy serves plain HTTP; terminate TLS in front of it (reverse proxy, load balancer or tunnel) and never expose the plain port publicly. Behind a front end every request's peer address is the front end, so set `TRUSTED_PROXY_HEADER` to a header the front end **overwrites** with the real client IP (for example `X-Real-IP`, or `X-Forwarded-For` when the front end appends the client address last). The value is trusted blindly, so enable it only when clients cannot reach the proxy except through that front end; otherwise leave it unset and the peer address is used.

## Run
```sh
docker run --rm -p 8080:8080 --env-file .env streamology-ott-proxy:dev
curl -fsS localhost:8080/healthz        # ok
```
Or `cp docker-compose.example.yml docker-compose.yml && docker compose up -d`. Deploy only after explicit user confirmation.

## Behavior notes (literal readings of the contract)
- Authentication runs before routing: any unauthenticated request outside `/healthz` and `POST /auth/login` gets `401` (so unknown paths and non-GET methods return 404/405 only when authenticated). No upstream call happens before auth.
- Failed password checks (login and Basic) are rate limited per client: 5 failures per minute then `429` with `Retry-After: 60`. Bad or expired Bearer tokens are never counted. See `proxy/CONTRACT.md`.
- Password hashes: one shared format (100000 PBKDF2 iterations, URL-safe base64; both alphabets accepted), see `proxy/CONTRACT.md` and `proxy/conformance/password-vectors.json`.
- Upstream `3xx` (other than `304`), `502/503/504` and network errors become `503 service_unavailable`; redirects are never followed. Other upstream statuses and bodies pass through.
- `Cache-Control` is passed through with `private` enforced; `include=media` forces `no-store`.
- `/healthz` is local and unauthenticated (part of the contract).

## Recovery
- Conformance failure: fix the proxy to match `proxy/CONTRACT.md`, not the suite, unless the contract changes for both proxies.
- Startup `error:` lists invalid variable names; fix the environment (an `http://` base URL is rejected by design).
- Smoke port in use: `make smoke SMOKE_ADDR=127.0.0.1:18081`.
- `go: command not found` / old Go: install Go 1.24+.

## Definition of done
`make validate test build smoke` all report `passed`; conformance passes; unauthenticated, non-GET and non-allow-listed requests are rejected; the app token and passwords appear in no response or log (asserted by the tests); no secrets committed; image builds if Docker is available (report `blocked` otherwise).

## Testing
`go test` with `httptest` runs the shared cases from `proxy/conformance/cases.json`. To test a custom auth hook, implement `auth.Authenticator` and pass it to `proxy.New` (see `TestPluggableAuth`).
