# Proxy conformance suite (spec)

One suite, both proxies. `cases.json` is the machine-readable case list; each proxy's test runner (Vitest for the Worker, `go test` for Go) loads it, starts the proxy against a stub Streamology API that serves `fixtures/mock-proxy/`, and executes every case. A proxy is conformant only when every case passes.

## Harness requirements
- Stub Streamology API serves the fixtures at `/api/v2/...` and records requests (to assert the app token is attached and viewer credentials are not forwarded).
- Test config uses placeholder values only: app token `TEST-APP-TOKEN`, user `viewer` with a hash of a throwaway password.
- Runners must also grep proxy responses and captured logs for `TEST-APP-TOKEN` (must never appear).

## Case format
`id`, `request` (method, path, headers, body), `upstream` (expected forwarded path/query and headers, or `none` for no upstream call), `expect` (status, headers, body fixture or problem code).

## Required groups
1. **Auth**: login success/failure, bearer accepted, basic fallback, expired/invalid token, missing credential, no upstream call when unauthenticated.
2. **Allow-list**: each contract route forwarded with identical path/query; unknown path 404; traversal and encoded-slash attempts 404.
3. **Methods**: POST/PUT/PATCH/DELETE on every forwarded path give 405 with `Allow: GET`.
4. **Forwarding**: app token attached, viewer `Authorization`/`Cookie` stripped, tag/tags[]/tag_match query passed through untouched, ETag/304 passthrough.
5. **Errors**: upstream 404/401 passed through; upstream 5xx and network failure become `503 service_unavailable`; problem+json bodies.
6. **Secrecy**: app token absent from all responses and logs; password never logged.
7. **Rate limiting**: repeated failed logins return 429.
