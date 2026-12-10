# proxy/cloudflare-worker/AGENTS.md

Status: **implemented**. Recommended, primary proxy. Read the root `AGENTS.md` and `proxy/CONTRACT.md` first. Must stay behaviorally identical to `proxy/selfhosted-go`.

## Layout
- `src/index.ts` routing, allow-list, auth, forwarding, CORS, errors. `src/crypto.ts` PBKDF2 hashes and HMAC tokens (Web Crypto).
- `test/conformance.test.ts` runs `proxy/conformance/cases.json` against the Worker with a stub Streamology API serving `fixtures/mock-proxy/`, plus extra contract checks. Integration only.
- `scripts/hash-password.mjs` generates password hashes. `wrangler.toml` holds non-secret vars only.

## Prerequisites
Node 20+, `npm`. Wrangler is a dev dependency (`npx wrangler`); `wrangler login` is needed only for deploy. Run `scripts/doctor proxy/cloudflare-worker` from the repo root.

## Commands
Run from the repo root with `COMPONENT=proxy/cloudflare-worker`, or from this directory:
- `make bootstrap` installs dependencies (`npm install`).
- `make validate` typechecks (`tsc --noEmit`) and checks the shared cases parse.
- `make test` runs Vitest in workerd. Expected: all tests pass (conformance cases plus extra checks).
- `make build` runs `wrangler deploy --dry-run`; expected: bundle summary and "--dry-run: exiting now."
- `make smoke` boots `wrangler dev` with placeholder values and expects unauthenticated GET and POST to return 401. Expected JSON: `{"component":"proxy/cloudflare-worker","target":"smoke","unauthenticated_get":401,"unauthenticated_post":401}`.

## Configuration
Names follow `proxy/CONTRACT.md`. Set `STREAMOLOGY_API_BASE_URL` (HTTPS), `TOKEN_TTL_SECONDS`, `ALLOWED_ORIGINS` in `wrangler.toml` `[vars]`. Secrets are never in the repo or chat; the user enters them at the prompt:
```
npx wrangler secret put STREAMOLOGY_APP_TOKEN   # read-only project token
npx wrangler secret put TOKEN_SIGNING_KEY   # long random string
npx wrangler secret put VIEWER_USERS        # JSON: [{"username":"...","password_hash":"..."}]
```
Local dev uses an untracked `.dev.vars` (gitignored). Never commit it.

### Generating password hashes
`npm run hash-password -- <username>` prompts for the password without echo (or reads stdin when piped) and prints `{"username","password_hash"}` (`pbkdf2-sha256$100000$salt$hash`, shared with the Go proxy; see `proxy/CONTRACT.md`). Combine entries into the `VIEWER_USERS` JSON array. PBKDF2 is capped at 100000 iterations by workerd.

## Deploy
**Ask for explicit user confirmation first.** Then: set the vars and secrets above, run `make test build`, `npx wrangler deploy`, and verify `curl -i https://<worker>/streams` returns `401` with `WWW-Authenticate: Bearer`. Rollback: `npx wrangler rollback`.

## Behavior notes
- Authentication happens before routing, so unauthenticated requests (any method/path except `POST /auth/login`) get 401 and never reach the Streamology API.
- Pluggable auth: `createHandler(authHook)` in `src/index.ts` replaces the verifier (`(request, env) => subject | null`); the default accepts Bearer tokens then Basic.
- Failed password checks (login and Basic) are rate limited per `CF-Connecting-IP` and per isolate (5 failures/60 s, then 429 with `Retry-After: 60`); Bearer failures never count. Add a Cloudflare rate-limiting rule on `/auth/login` for a global limit. Cloudflare terminates TLS, so no trusted-proxy setting is needed.
- `GET /healthz` (and `HEAD`) is unauthenticated and returns `200 ok`.
- Logs contain only method, path and status.
- Contract readings: `GET /auth/login` returns 405 with `Allow: POST`; `OPTIONS` is answered (204) only for origins in `ALLOWED_ORIGINS`; `Cache-Control` is normalized per `proxy/CONTRACT.md` (`public` stripped, `private` ensured, `no-store` for `include=media` or an upstream `no-store`); upstream `3xx` (except `304`) becomes `503`.

## Recovery
- Conformance failure: fix the Worker to match `proxy/CONTRACT.md`, never the suite, unless the contract changes for both proxies.
- All requests 503: check `STREAMOLOGY_API_BASE_URL` is HTTPS and `STREAMOLOGY_APP_TOKEN` is set (`npx wrangler secret list`).
- All logins 401: confirm `VIEWER_USERS` is valid JSON with hashes from the script, and `TOKEN_SIGNING_KEY` is set.
- Bad deploy: `npx wrangler rollback`.

## Definition of done
`make validate test build smoke` pass; unauthenticated, non-GET and non-allow-listed requests are rejected; the app token is absent from responses and logs; no secrets are committed.
