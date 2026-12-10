# Streamology proxy contract

Status: Proposed with the SDK foundation. Both implementations (`cloudflare-worker`, `selfhosted-go`) MUST follow this document and pass `conformance/`.

## Purpose
Authenticate viewers, hold the app token server-side, and forward allowed read requests to Streamology API v2. Apps never hold the app token.

## Base URL and routes
The proxy serves these routes at its root and forwards to `{STREAMOLOGY_API_BASE_URL}/api/v2` with the same path and query string.

| Method | Path | Auth | Forwarded to |
| --- | --- | --- | --- |
| POST | `/auth/login` | none | handled locally |
| GET | `/streams` | viewer | `/api/v2/streams` |
| GET | `/streams/{name}` | viewer | `/api/v2/streams/{name}` |
| GET | `/clips` | viewer | `/api/v2/clips` |
| GET | `/clips/{id}` | viewer | `/api/v2/clips/{id}` |
| GET | `/clips/{id}/media` | viewer | `/api/v2/clips/{id}/media` |

Shapes follow `contract/openapi.yaml`. Query parameters pass through unchanged (including `tag`, `tags[]`, `tag_match`, `page`, `results`, `stream`, `q`, `include`).

## Allow-list and methods
- Only the GET routes above are forwarded. Any other path: `404 not_found`. Any non-GET method on a forwarded path: `405 method_not_allowed` with an `Allow: GET` header. `POST /auth/login` is the only POST.
- Path parameters must match `[A-Za-z0-9._-]+` (clip ids digits only); otherwise `404`. No path normalization tricks (`..`, encoded slashes) may reach the Streamology API.
- `include=media` may be forwarded; the proxy never caches it.

## Authentication
- Login: `POST /auth/login`, JSON `{"username","password"}`. Success `200` with `{"token","token_type":"Bearer","expires_in"}`; failure `401 unauthenticated`. Rate-limit failures per client (`429 rate_limited`).
- Viewer token: signed, short-lived (default 3600 s), sent as `Authorization: Bearer <token>`.
- Fallback: HTTP Basic on any protected route, checked against the same user list.
- Missing/invalid/expired credential: `401 unauthenticated` with `WWW-Authenticate: Bearer`.
- Users come from env/secret config: username plus password **hash** (never plaintext). A pluggable auth hook may replace the verifier (JWT/OIDC later); only the hook is in scope.

## Configuration (names are the shared contract)
| Name | Kind | Meaning |
| --- | --- | --- |
| `STREAMOLOGY_API_BASE_URL` | var | Streamology origin, HTTPS |
| `STREAMOLOGY_APP_TOKEN` | secret | Read-only project token |
| `VIEWER_USERS` | secret | JSON list of `{username, password_hash}` |
| `TOKEN_SIGNING_KEY` | secret | Key for signing viewer tokens |
| `TOKEN_TTL_SECONDS` | var | Default 3600 |
| `ALLOWED_ORIGINS` | var | Optional CORS origins |

## Headers
- Forwarded request: replace `Authorization` with the app token; drop viewer `Cookie`/`Authorization`; pass `Accept` as `application/json`, `If-None-Match`.
- Response: pass through status, body, `ETag`, `Cache-Control`; add `X-Content-Type-Options: nosniff`. Strip any `Set-Cookie` and `Server`-identifying upstream headers.
- `ETag`/`304` pass through; never cache per-viewer responses in shared caches (`Cache-Control: private`).

## Errors
All proxy-generated errors are RFC 9457 `application/problem+json` with the stable codes in `contract/openapi.yaml` (`unauthenticated`, `not_found`, `method_not_allowed`, `rate_limited`, `service_unavailable`). Upstream errors are passed through unchanged except `502/503/504` and network failure become `503 service_unavailable`.

## Security invariants
- The app token never appears in any response, log line or error body.
- Passwords exist only as hashes; never logged.
- HTTPS only upstream; reject non-HTTPS `STREAMOLOGY_API_BASE_URL`.
- Unauthenticated requests are rejected before any upstream call.
