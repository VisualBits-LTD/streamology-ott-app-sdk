# proxy/cloudflare-worker/AGENTS.md

Status: **stub**. The Worker is not implemented yet. Recommended, primary proxy. Read the root `AGENTS.md` and `proxy/CONTRACT.md` first.

- **Stack:** TypeScript on Cloudflare Workers. Must stay behaviorally identical to `proxy/selfhosted-go`.
- **Prerequisites:** Node 20+, wrangler. Run `scripts/doctor proxy/cloudflare-worker`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=proxy/cloudflare-worker` (reports `blocked` until a component Makefile exists). Deploy only after explicit user confirmation.
- **Secrets:** set `CONSOLE_APP_TOKEN`, `VIEWER_USERS`, `TOKEN_SIGNING_KEY` via the platform's secret store. Never request values in chat, never commit `.dev.vars`.
- **Expected output:** `make test` runs the shared `proxy/conformance/` suite with all cases passing.
- **Recovery:** on a conformance failure fix the proxy to match `proxy/CONTRACT.md`, never the suite, unless the contract itself is being changed for both proxies.
- **Completion checks:** conformance passes; unauthenticated, non-GET and non-allow-listed requests are rejected; the app token is absent from responses and logs.
- **Testing:** Vitest with Cloudflare's Workers pool (Miniflare/workerd) running `proxy/conformance/cases.json` against `fixtures/mock-proxy/`. A sample test will live here; extend it for custom auth hooks.
