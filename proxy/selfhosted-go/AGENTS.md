# proxy/selfhosted-go/AGENTS.md

Status: **stub**. The Go proxy is not implemented yet. For self-hosting. Read the root `AGENTS.md` and `proxy/CONTRACT.md` first.

- **Stack:** Go 1.22+, container or binary. Must stay behaviorally identical to `proxy/cloudflare-worker`.
- **Prerequisites:** Go; Docker optional. Run `scripts/doctor proxy/selfhosted-go`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=proxy/selfhosted-go` (reports `blocked` until a component Makefile exists). Deploy only after explicit user confirmation.
- **Secrets:** provide `CONSOLE_APP_TOKEN`, `VIEWER_USERS`, `TOKEN_SIGNING_KEY` as environment or mounted secrets. Never request values in chat or bake them into an image.
- **Expected output:** `make test` runs the shared `proxy/conformance/` suite with all cases passing.
- **Recovery:** on a conformance failure fix the proxy to match `proxy/CONTRACT.md`, not the suite, unless changing the contract for both proxies.
- **Completion checks:** conformance passes; unauthenticated, non-GET and non-allow-listed requests are rejected; the app token is absent from responses and logs.
- **Testing:** `go test` with `httptest` running `proxy/conformance/cases.json` against `fixtures/mock-proxy/`. A sample test will live here; extend it for custom auth hooks.
