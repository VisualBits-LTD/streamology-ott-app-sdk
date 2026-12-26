# Client semantics

Agent-oriented rules every platform client follows, so behavior is identical on Roku, Android, Android TV / Fire TV, tvOS and iOS. Contract tests keep codes identical. Routes and shapes: `contract/openapi.yaml`. Proxy behavior: `proxy/CONTRACT.md`.

## baseUrl
- `baseUrl` is the **proxy origin** (HTTPS), set in `app.config.json`. Never the Streamology API origin and never a URL carrying a token. Strip a trailing `/`.
- Paths are appended as served by the proxy: `/streams`, `/clips`, `/clips/{id}/media`, plus `POST /auth/login`. No `/api/v2` prefix.
- The only dev exception is pointing at a Streamology API `/api/v2` root with a development token provider; never ship that.

## Token provider
- A function supplied by the app that returns the **viewer token** (or nothing) and is called on every request, so sign-in, refresh and sign-out apply immediately.
- It never returns the app token; the app token exists only in the proxy.
- Sent as `Authorization: Bearer <token>`. `POST /auth/login` is the one call sent without it.
- Login response: `token`, `token_type` (`Bearer`), `expires_in` (seconds, default 3600). Store the token in platform secure storage; never store the password.
- On `401 unauthenticated`: drop the token and return to login.

## Error model
Every failure surfaces as exactly one of three types, each with a stable machine `code`:

| Type | When | `code` |
| --- | --- | --- |
| ApiError | Non-2xx. Body is an RFC 9457 problem document with `status`, `title`, `code`, optional `detail`, `errors` | the document's `code`; if the body is not a problem document, derived from the status: 400 `bad_request`, 401 `unauthenticated`, 403 `forbidden`, 404 `not_found`, 405 `method_not_allowed`, 409 `conflict`, 412 `precondition_failed`, 422 `validation_failed`, 428 `precondition_required`, 429 `rate_limited`, 502/503/504 `service_unavailable`, other 5xx `server_error` |
| NetworkError | No usable response: offline, DNS, TLS, timeout | `network_error` |
| ResponseValidationError | 2xx but the body does not match the contract | `response_validation_error` |

- Retryable: network errors and `429/502/503/504`, for idempotent reads only, with a short delay and a small attempt cap. Never retry `POST /auth/login` (the proxy rate-limits password attempts and `429` carries `Retry-After`).
- UI maps types and codes to states: unauthenticated -> login; network -> offline with retry; `rate_limited`/`service_unavailable` -> retry later; offline stream is a stream state, not an error.
- Never put the response body, headers or tokens in logs or error text.

## Tag filters
- Clips are organized by tags (ids; the contract has no tag-name endpoint, so default rail titles read `Tag <id>`).
- Query parameters pass through the proxy unchanged: `tag=<id>` (single), `tags[]=<id>` repeated, and `tag_match=all|any` (default `all`; send `any` only with `tags[]`).
- Other list parameters: `page`, `results`, `stream`, `search`, `sort`, `from`, `to`, `status`, `include` (comma-separated `drafts`, `media`; `include=media` is never cached by the proxy). `search` needs 3 to 255 characters.
- Stream lists also take `search`, `sort`, `enabled`, `location`, `region`, `bbox`.

## Live status and player config
- Live status is a separate, short-lived read: `GET /streams/status?names[]=a&names[]=b` (1 to 100 names) or `GET /streams/{name}/status`. The SDK sends what the app asks for; deciding which names to poll and how to treat `stale` is app logic.
- `GET /player-config` returns the remote configuration of the player the proxy's app token is bound to (404 `not_found` otherwise). The SDK returns the document as is; the app applies it.
- Stream `urls` are used as given (URLs of syndicated streams carry `subscriber_project_id`); `urls.dvr_thumbnail` is a template with a literal `{timestamp}`.

## Media
- Playback URLs come from `GET /clips/{id}/media` and are signed and expiring: fetch again after `expiresAt`, never persist them.
- The "media files" rail is imported clips (no source stream). There are no separate media-file endpoints in Streamology API v2.
