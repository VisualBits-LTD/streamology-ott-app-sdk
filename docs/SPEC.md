# Streamology OTT App SDK — Specification

**Status:** Approved
**Owner repo:** `VisualBits-LTD/streamology-ott-app-sdk` (Apache-2.0)
**Owning GitHub issue:** none yet (created in the repo after approval)
**Docmost:** new page, created after this spec is approved (guarded write; preview and confirmation first).

## 1. Summary

A monorepo of fully native, white-label OTT app templates. A Streamology customer clones a template, brands it and ships it to app stores. Each template browses and plays **live streams, clips and media files** through Streamology **API v2**, using a client generated from a curated OpenAPI contract.

| Dir | Platform | Language / UI |
| --- | --- | --- |
| `roku/` | Roku | BrightScript / plain SceneGraph (no SGDEX) |
| `android/` | Android phone/tablet | Kotlin / Jetpack Compose |
| `androidtv-firetv/` | Android TV + Android-based Fire OS (Fire TV) | Kotlin / Compose for TV |
| `tvos/` | Apple TV | Swift / SwiftUI |
| `ios/` | iPhone/iPad | Swift / SwiftUI |

The SDK also ships the customer **proxy** (`proxy/`, §3) so a working authenticated app needs no custom backend. All five apps and both proxies are in scope. No cross-platform runtime (React Native, Flutter, KMP-UI, web-view shells).

## 2. Goals and non-goals

**Goals**
- Brand a template by editing one `app.config.json` (§6), which the pipeline maps into each platform's native config, then build and play content.
- One API contract drives every client, so platforms cannot drift.
- **Time to first app:** a user with an AI agent integrates and deploys a working app plus proxy in a couple of hours.
- Humans and agents can extend the templates safely (clear instructions, small surface).

**Non-goals**
- API v1 calls or fallbacks.
- VOD (a legacy Streamology API feature).
- Entitlements, DRM, EPG, and a full viewer-account system (built-in auth is a simple user list, §3). *Future:* an identity-provider integration may be specified separately.
- Hosted builds, store-publishing automation, or Streamology-held store accounts.
- Changes to the Streamology API, the Streamology web app or Docmost under this spec.

## 3. Authentication and proxy architecture

There is no public API access. Every call to API v2 is authenticated with a token created in Streamology.

- **Token term:** The Streamology API and web app call these **project tokens** (`TYPE_PROJECT`; permission-scoped, e.g. `stream_read`, `clip_read`; `user_*`/`role_*` never assignable). "App token" is not an existing Streamology API term. The SDK uses "app token" for a project token created for an app, with read-only permissions. *Dependency:* confirm in Streamology that a read-only project token can serve this role, or add a dedicated app-token type.
- **Never embed a long-lived app token in a distributed app binary or Roku package.** Anything shipped in an app is extractable. This is the reason for the proxy.
- **SDK-provided proxy:** the SDK ships the proxy in `proxy/`; the customer deploys it. It authenticates viewers, holds the app token server-side (Worker secret / env var), and forwards allowed read requests to Streamology API v2. The apps never hold the app token.
- **Two implementations, one contract** (`proxy/CONTRACT.md`: forwarded routes, auth, headers, v2 path allow-list, GET-only/read-only by default):
  - `proxy/cloudflare-worker` (TypeScript, edge): **recommended, primary** deployment.
  - `proxy/selfhosted-go` (Go, container or binary): for self-hosting.
  - A shared conformance suite and fixtures (`proxy/conformance/`) must pass on both so they stay behaviorally identical.
- **Out-of-the-box viewer auth:** built-in basic auth with configurable users (username plus hashed password) from env/secret config, so a deployed app is authenticated immediately. A pluggable auth interface/hook lets a customer later swap in their own identity provider (JWT/OIDC); only the hook is in scope, not an IdP design.
- **Viewer credential:** the recommended path is `POST /auth/login` (username/password) returning a signed, short-lived token sent as `Authorization: Bearer` on later calls; HTTP basic auth on every request is the fallback. This is the simplest scheme that works on Roku, tvOS and Android, and keeps passwords off most requests.
- **Client config:** each client takes a `baseUrl` (the proxy in production; the Streamology API directly only for development) and a `token` string or provider, mirroring the Streamology web SDK. A shipped app's provider returns the *viewer's proxy credential*, not the app token.

```mermaid
flowchart LR
  A[Native app<br/>roku / android / tv / ios] -->|baseUrl + viewer token| P[SDK proxy<br/>Cloudflare Worker or Go<br/>auth + allow-list, GET only]
  P -->|app token secret, API v2| C[Streamology API v2]
  C --> P --> A
  A -->|HLS playback URLs| CDN[Media delivery]
```

```mermaid
sequenceDiagram
  participant V as Viewer app
  participant P as SDK proxy (Worker or Go)
  participant C as Streamology API v2
  V->>P: POST /auth/login (username, password)
  P->>P: Verify hashed password, sign short-lived token
  P-->>V: 200 viewer token (or 401)
  V->>P: GET /clips?tag=news (Bearer viewer token)
  P->>P: Validate token, check GET + allow-list
  P->>C: GET /api/v2/clips?tag=news (app token)
  C-->>P: 200 clips JSON
  P-->>V: 200 clips JSON
```

## 4. Scope

- Live streams: list, detail, live/offline status, HLS playback.
- Clips: list, detail, playback. **Clips have tags; tags are the organizer** for browsing, search and structure (home rails, categories, search filters). Clip list filtering uses the v2 `tag` / `tags[]` / `tag_match` parameters.
- Media files: Streamology API v2 has no separate media-file endpoints (checked against the published v2 API docs and routes). The "media files" rail lists **imported clips** (clips without a source stream) and plays them through `GET /clips/{id}/media`. If Streamology later publishes media-file endpoints, add them to `contract/openapi.yaml`, the fixtures and both proxies' allow-list and conformance cases, then regenerate the clients.
- Native playback: Roku Video node, Media3/ExoPlayer (Android), AVPlayer (Apple).
- **Roku:** plain SceneGraph with no dependency on SGDEX (Roku ends SGDEX support 2027-01-31). Roku's MIT-licensed `scenegraph-master-sample` is a structural reference only.
- **Fire TV:** the Kotlin/Android template targets Android-based Fire OS devices only and does not cover Vega OS (React Native) devices. `androidtv-firetv/AGENTS.md` tells the agent to confirm the device generation first.

## 5. Repository layout

```
streamology-ott-app-sdk/
├── README.md  SETUP.md  AGENTS.md  llms.txt   # AGENTS.md = agent entry point
├── CLAUDE.md  GEMINI.md             # shims that point to AGENTS.md
├── setup.manifest.json  app.config.schema.json  Makefile
├── LICENSE  NOTICE  TRADEMARKS.md  CONTRIBUTING.md  SECURITY.md
├── contract/
│   ├── openapi.yaml           # curated contract (vendored copy)
│   └── CONTRACT_VERSION       # contract version and content hash of the copy
├── .github/copilot-instructions.md  .cursor/rules/   # shims (§6)
├── docs/
│   ├── SPEC.md  CONCEPTS.md  ARCHITECTURE.md  CLIENT_SEMANTICS.md  STORE_SUBMISSION.md
│   └── platforms/{roku,android,androidtv-firetv,tvos,ios}.md
├── roku/  android/  androidtv-firetv/  tvos/  ios/   # each has AGENTS.md and a sample integration test (§8a)
├── proxy/
│   ├── CONTRACT.md            # shared proxy contract
│   ├── conformance/           # shared proxy conformance suite
│   ├── cloudflare-worker/     # TypeScript, recommended (AGENTS.md)
│   └── selfhosted-go/         # Go container/binary (AGENTS.md)
├── scripts/                   # doctor, repo-level validate (fixtures, secret scan, v2-only)
│                              # codegen and config generators live in each template (scripts/ or tools/)
├── fixtures/mock-proxy/       # JSON responses derived from contract/openapi.yaml, shared by all templates' tests
├── examples/config/           # per-platform app.config examples
└── .github/workflows/         # per-platform and per-proxy CI, conformance run, codegen drift check
```

Each template has its own README, branding config, a committed generated client, and hand-written app code. Versioning is repo-wide (one tag for all platforms).

## 6. Agent system

Agent success is the critical function: an agent must build, validate and deploy a branded app quickly and successfully. The **two-hour** time-to-first-app is a stated target, to be verified with fresh users (§10), not a guarantee.

**Instruction files**
- Root `AGENTS.md` is short and holds only invariants: API v2 only; generated code never hand-edited; no secrets in chat, app or repo; native runtimes only; proxy parity (Worker and Go stay contract-identical).
- Nested `AGENTS.md` in `roku/`, `android/`, `androidtv-firetv/`, `tvos/`, `ios/`, `proxy/cloudflare-worker/` and `proxy/selfhosted-go/`, each with: prerequisites, exact commands, expected outputs, recovery steps, completion checks, and a **Testing** note (framework, `make test`, location of the sample integration test, how to extend it for the customer's own app).
- Shims, each tiny and pointing to `AGENTS.md`: `CLAUDE.md`, `GEMINI.md` (import/point), `.github/copilot-instructions.md`, and a Cursor rules file under `.cursor/rules/` (Cursor behavior to verify).
- `llms.txt` indexes setup, platform guides, API contract and known mistakes.
- Optional MCP server or skills: future work only (§11).

**Machine-readable config and setup**
- `app.config.schema.json` is the single schema for branding, HTTPS proxy URL, features and assets. It permits **no secrets**. `examples/config/` has one example per platform.
- A config generator maps `app.config.json` into each platform's native config (Roku `config`, `BrandConfig.kt`, `BrandConfig.swift`) and validates it against the schema. The generator is part of the template pipeline (§8) and is subject to the drift check.
- `setup.manifest.json` pins tool versions and lists OS/device requirements per platform.
- `scripts/doctor` is read-only and emits machine-readable `pass`/`warn`/`block` results, each with an actionable fix. It never prints credentials.

**Stable make targets** (used identically by CI and agents): `bootstrap`, `validate`, `test`, `build`, `smoke`.

**Observable "done"**
- Fixture checks: config validation, v2-only calls, codegen drift, proxy conformance, unauthenticated rejection, allowlisting, secret scanning.
- Device checklists: login, tag rails and search, live/clip/media playback, errors, remote focus.
- Agents report each check as **passed**, **failed** or **blocked**, and never claim a device test ran when it did not.

**Platform constraints stated in the guides**
- Roku: developer mode and a physical device for sideloading; one sideloaded app at a time.
- Apple simulators and the Android emulator have limits (e.g. hardware decode, remote/focus behavior, DRM-free HLS only); the guides say what must be verified on a real device.
- Fire TV: confirm the device generation (Android-based Fire OS vs Vega OS) first.

**Human docs and SETUP**
- Human docs are non-technical: `docs/CONCEPTS.md` and `docs/ARCHITECTURE.md` hold mermaid diagrams and concepts only, **no code and no commands**. `README.md` gives the overview, platform matrix and link to SETUP.
- `SETUP.md` has the checklist below and a copy-paste starter prompt.

Checklist:
1. Create a read-only app token (§3 dependency).
2. Deploy the proxy: `wrangler deploy` (Worker) or `docker run` (Go), with the token as a secret.
3. Set viewer credentials (users and hashed passwords) in the proxy secret/env config.
4. Fill `app.config.json` (proxy `baseUrl`, branding) and run the generator.
5. Build the platform app, run on device, then replace assets, sign and submit.

Starter prompt:

> Read AGENTS.md and the selected platform and proxy guides. Run doctor; ask only for missing choices. Help me brand [app name] for [platform] using [Worker/Go]. Never request secrets in chat or embed the app token in the app. Validate and build, request confirmation before deployment, then guide me through device playback. Report passed, failed and blocked checks.

## 7. Per-platform template contents

Every template implements the same modules:

| Module | Responsibility |
| --- | --- |
| Config / branding | App name, `baseUrl`, colours, logo/splash, feature flags. Generated from `app.config.json` into each platform's native config (`BrandConfig.kt`, `BrandConfig.swift`, Roku `config`; §6). No app token in it. |
| API client | Generated (§8) plus a thin wrapper: error model, timeouts, retry, `baseUrl`, token/provider. |
| Home rails | Rails and categories built from clip tags, plus a live-streams rail and a media-files rail (imported clips, see §4); pagination per `API_V2_CONVENTIONS.md`; tag-based search. |
| Clip / stream detail | Title, description, tags, live status, play entry point. |
| Player | Native HLS playback, buffering/error handling, remote/D-pad controls on TV. |
| Error states | Maps `ApiError`, `NetworkError`, `ResponseValidationError` and their stable codes to user states with retry; offline stream is distinct from network failure. |
| Settings | App version, contract version, support link, diagnostics toggle. |

TV templates are fully focus/remote navigable; phones support rotation and PiP where available.

## 8. Codegen pipeline

1. The Streamology API publishes a **curated, versioned OpenAPI v2 document** (v2 only, not Scribe output) covering the routes the apps use.
2. The repo vendors it as `contract/openapi.yaml` with `contract/CONTRACT_VERSION`. Updating is manual: replace the file, bump `CONTRACT_VERSION`, regenerate every client. (An automated update PR is possible future work.)
3. Each Kotlin/Swift template has a `codegen` script (`scripts/codegen` or `tools/codegen.sh`) that generates Kotlin (OpenAPI Generator, kotlinx.serialization) and Swift clients. The BrightScript client is hand-written and validated against the contract by a fixture test (paths, params, response shape).
4. Generated code is committed under `generated/` with a header; CI fails on regeneration drift.
5. The wrapper layer follows the Streamology web SDK semantics (stable error codes, bearer token, base URL handling); contract tests keep codes identical across platforms.

The config generator (`app.config.json` to native config, §6) is part of this pipeline. CI runs the same `make` targets as agents (§6), path-filtered per platform (Gradle on Ubuntu, `xcodebuild` on macOS, BrighterScript/Rooibos for Roku; see §8a), plus a drift check, secret scan and v2-only lint. Signing is never done in CI by default.

## 8a. Testing

Tests are **integration only**: they verify a template talks correctly to the proxy/API contract. They do **not** test app function or UI behavior; UI tests and emulator tests are out of scope.

Every client template covers: config load; client calls against a mock/fixture proxy; tag-filtered clip list; stream detail playback URL parsed; auth login/token flow; error handling of non-2xx and network failures.

Each template ships a **small working sample integration test** so a customer's AI agent can infer the pattern and extend it for their own app. `make test` per component runs its integration tests.

| Component | Framework | Notes |
| --- | --- | --- |
| `proxy/cloudflare-worker` | Vitest with Cloudflare's Workers pool (Miniflare/workerd) | Runs the shared `proxy/conformance` suite |
| `proxy/selfhosted-go` | `go test` with `httptest` | Runs the shared `proxy/conformance` suite |
| `android`, `androidtv-firetv` | JUnit + OkHttp MockWebServer (JVM) | No emulator required |
| `ios`, `tvos` | XCTest with `URLProtocol` stubbing or a local mock server | `xcodebuild test` on the Simulator, GitHub-hosted macOS runners |
| `roku` | Rooibos (Roku Test Framework): BrightScript tests of the client against fixtures | Run on a sideloaded physical device, reported passed/failed/blocked. A Node `brs`-style interpreter run in CI only where it can execute the client logic (**to verify**) |

**Fixtures:** `fixtures/mock-proxy/` holds JSON responses derived from the curated OpenAPI, shared by all templates; the drift check keeps them aligned with `contract/openapi.yaml`.

**CI (GitHub Actions):** Ubuntu runners for proxies, Android/Fire TV, lint and codegen drift; macOS runners for iOS/tvOS; Roku device tests are manual and reported **blocked** in CI.

## 9. Security, licensing, store notes

- HTTPS only. No app token in any shipped artifact or proxy response/log; passwords stored only as hashes; a build-time check rejects token-like values in config. Viewer credentials go in Keychain / Android Keystore / Roku registry.
- No analytics by default. Secret and dependency scanning; `SECURITY.md`. Placeholders only in samples.
- Apache-2.0 with `NOTICE`. "Streamology" branding is not licensed by Apache-2.0; `TRADEMARKS.md` governs forks (legal review of wording). Platform marks are used nominatively.
- `docs/STORE_SUBMISSION.md` gives customer checklists for Roku, Google Play/Amazon, and Apple; the customer owns accounts, signing keys and content rights.

## 10. Acceptance criteria

1. Repo exists with the §5 layout, Apache-2.0 licence, README, SETUP, AGENTS, `llms.txt`, shims, `app.config.schema.json`, `setup.manifest.json`, `scripts/doctor`, `AGENTS.md` per platform and proxy, and human `CONCEPTS.md`/`ARCHITECTURE.md` with both diagrams and no code or commands.
2. All five templates build in CI and pass their integration tests (§8a; Roku device run is manual, reported passed/failed/blocked). The Roku template also passes Roku's certification tests (https://developer.roku.com/dev/docs/cert-tests).
3. Each template, pointed at a proxy or dev Streamology API with a token provider, shows tag-based rails, lists live streams, clips and media files, opens detail and plays HLS.
4. Tag filtering and search work in every template.
5. Error mapping parity across platforms via contract tests.
6. Codegen drift check passes; no v1 endpoints referenced.
7. No app token in sources or artifacts; secret scan clean.
8. **Agent system (§6):** `make bootstrap/validate/test/build/smoke` work identically locally and in CI; `doctor` returns pass/warn/block without printing credentials; fixture checks (config validation, v2-only, drift, conformance, unauthenticated rejection, allowlisting, secret scan) pass; device checklists are completed per platform with results reported as passed/failed/blocked.
8a. **Time to first app (target):** verified with fresh users: a user with an AI agent, using only SETUP.md and the agent guides, deploys a proxy and runs a branded, authenticated app in about two hours.
9. The conformance suite passes on both proxies (Worker and Go).
9a. Each component has a working sample integration test using its §8a framework and the shared `fixtures/mock-proxy/`, runnable via `make test`; no UI or app-function tests are required.
10. Unauthenticated requests are rejected; non-GET methods and non-allow-listed paths are rejected.
11. The app token never appears in responses, logs or client artifacts.
12. Status moves to Implemented only after the above is verified.

## 11. Future work

- Vega OS (React Native) Fire TV track.
- Signed/expiring playback URLs.
- Optional MCP server and agent skills.

## 12. Open questions

1. Can a read-only project token serve as the app token, or does the Streamology API add an app-token type (§3)?
2. Who publishes the curated OpenAPI, and where (a Streamology release asset or URL)?
3. Minimum OS versions per platform, and Compose for TV vs Leanback.

## 13. Decision log

| Decision | Source |
| --- | --- |
| Repo `VisualBits-LTD/streamology-ott-app-sdk`, Apache-2.0 | User |
| Monorepo, one template per platform; all five platforms and both proxies built in one pass; fully native | User |
| Clients generated from curated OpenAPI published by Streamology; v2 only; hand-written BrightScript client validated against the contract | User |
| Generated code committed; repo-wide versioning | User |
| Agent-first docs: README + SETUP + root and nested `AGENTS.md` (plural, no `AGENT.md`) + shims, `llms.txt`, config schema, setup manifest, doctor, make targets | User |
| Docmost: new page after approval | User |
| VOD excluded; live streams, clips (tag-organized) and media files in scope | User |
| No public API access; app token held by a proxy; configurable `baseUrl` | User |
| Proxy is first-class in the SDK: Go self-hosted and Cloudflare Worker both ship; Worker recommended; one contract plus shared conformance suite | User |
| Built-in basic auth (hashed passwords from env/secret) out of the box, pluggable hook for later JWT/OIDC; login endpoint issues signed short-lived token, basic auth fallback | User |
| Docs split: agent-optimized technical docs vs non-technical human docs (diagrams and concepts only) | User |
| Entitlements/EPG out of scope | User |
| Tests are integration-only against the proxy/API contract (no UI, app-function or emulator tests); per-component frameworks per §8a; shared mock-proxy fixtures; a sample test per template for agents to extend | User |
