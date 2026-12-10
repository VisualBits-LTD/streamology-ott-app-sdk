# roku/AGENTS.md

Status: **implemented template** (plain SceneGraph, no SGDEX). Read the root `AGENTS.md` and `docs/SPEC.md` first. Invariants there apply: API v2 only, no secrets, no app token in the app, tests are integration-only, never claim a device run that did not happen.

## Stack and layout

- BrightScript via BrighterScript (`.bs`), plain SceneGraph, `Video` node for playback. Structure follows Roku's `scenegraph-master-sample` (structural reference only). SGDEX is not used (support ends 2027-01-31).
- `src/source/api/ApiClient.bs`: hand-written client (`baseUrl` + token-provider function, injectable transport, stable error model: `ApiError` / `NetworkError` / `ResponseValidationError` / `InvalidArgument`; retries 429/502/503/504 and network failures on GET only). `ApiSchema.bs` mirrors the contract's routes and required fields; `scripts/check-contract.js` fails on drift from `contract/openapi.yaml`.
- `src/source/config/AppConfig.bs`: loads `pkg:/config/app.config.json`. `src/source/auth/Session.bs`: viewer token in the Roku registry (password never stored).
- `src/source/domain/`: home rails (live, latest clips, one rail per top clip tag via `tags[]`, media files), error-to-state mapping. `src/components/`: screens (login, home, detail, search, settings, player, error view), `ApiTask` (all network I/O runs in a Task thread).
- `tests/`: Rooibos integration tests of the client against `fixtures/mock-proxy/` (`ApiClient.spec.bs`, helper `MockProxy.bs`). No UI or app-function tests.
- Auth: login is `POST /auth/login` on the proxy; the app only ever holds the short-lived viewer token. Known contract gap: v2 exposes tag ids only (no tag-name endpoint), so tag rails are titled `Tag <id>`; customers rename them in `domain/Rails.bs`.

## Prerequisites

- Node 18+ and npm (BrighterScript, Rooibos, roku-deploy and the brs simulator are installed locally by `make bootstrap`; no global installs).
- Run `scripts/doctor roku` from the repo root first.
- For device steps only: a Roku with **developer mode** enabled (one sideloaded app at a time) on the same network.

## Config and branding

- Edit a local, git-ignored `app.config.json` (schema: `app.config.schema.json`; example: `examples/config/roku.app.config.json`) and point the build at it: `make build COMPONENT=roku APP_CONFIG=/abs/path/app.config.json`. Default input is the example file.
- `scripts/generate-config.js` validates it, rejects token-like values, and the build ships it as `pkg:/config/app.config.json`; it also sets manifest title/version and copies `branding.logo` / `branding.splash` (repo-relative; placeholders in `src/images/` are used if absent). `proxy.baseUrl` must be an HTTPS proxy URL. Never put a token or password in config.

## Commands (from repo root; add `COMPONENT=roku`, or run in `roku/`)

| Command | What it does | Expected output (one JSON line per check) |
| --- | --- | --- |
| `make bootstrap COMPONENT=roku` | `npm install`, checks Node version and tooling | `node` and `dependencies` **passed** |
| `make validate COMPONENT=roku` | config schema, contract sync, v2-only, BrighterScript compile + bslint | `config`, `contract-sync`, `lint-compile` **passed** |
| `make build COMPONENT=roku` | compiles and packages `roku/build/app.zip` | `config`, `compile`, `package` **passed** |
| `make test COMPONENT=roku` | builds `build/test.zip`; runs it in the Node simulator; runs it on a device if configured | `compile-tests`, `package`, `rooibos-emulator` **passed**; `rooibos-device` **blocked** without a device |
| `make smoke COMPONENT=roku` | builds, sideloads and confirms the dev app is active (ECP) | `sideload-launch` **blocked** without a device |

Root `make validate` additionally runs `scripts/validate` (JSON, schema, v2-only, secret scan, fixtures vs contract).

## Dev-mode sideload (device steps)

1. On the Roku press Home x3, Up x2, Right, Left, Right, Left, Right; enable developer mode and set a developer password. Note the device IP (Settings > Network > About).
2. Export in your shell (never paste the password into chat or a file): `export ROKU_HOST=<device-ip>` and `export ROKU_PASSWORD=<developer-password>`.
3. `make test COMPONENT=roku` sideloads the Rooibos build and reads results from the debug console (port 8085); `make smoke COMPONENT=roku` sideloads the app. Only the sideload on the device counts as a device run.
4. To run the app by hand, upload `roku/build/app.zip` at `http://<device-ip>` (developer installer).

## Reporting

- Report each check as `passed`, `failed` or `blocked` exactly as the JSON lines say. Exit code 1 means a check failed; `blocked` exits 0.
- `rooibos-emulator` runs the same Rooibos suite in the brs-engine simulator: it proves the client logic only (no SceneGraph rendering, focus, real HTTP, `roUrlTransfer`, or registry). It is **never** a substitute for `rooibos-device`.
- Without `ROKU_HOST`/`ROKU_PASSWORD` the device checks, the manual checklist below, and Roku certification tests are **blocked**; say so. Do not claim them.

## Recovery

- `make bootstrap` fails: check Node >= 18 and network access to npm, delete `roku/node_modules`, retry.
- `validate` fails on `contract-sync`: the client's `ApiSchema.bs` drifted from `contract/openapi.yaml`; update the client (and fixtures/tests), never the contract copy. `config` failure: fix the config per the schema message.
- Sideload fails (401/connection): re-check developer mode, device IP, that the password is correct (re-enter it in your shell only) and that no other dev app issue blocks it; Roku allows one sideloaded app at a time. Reboot the device if the installer hangs.
- Rooibos shows no result: confirm the debug console (port 8085) is not already held by another client (close `telnet`/IDE sessions).
- Stuck build output: `make clean COMPONENT=roku` in `roku/` removes `build/`.

## Testing

- Framework: Rooibos (`rooibos-roku`, via BrighterScript). Tests: `tests/ApiClient.spec.bs`; fixtures from `fixtures/mock-proxy/` are copied into the test package by `bsconfig.test.json`.
- Pattern: add a route in `MockReset({...})` (`"METHOD /path?query"` -> `Respond(status, "fixture.json")` or a function), call the client, assert on the result and `MockCalls()`. The mock enforces the proxy's bearer rule. Extend it for your own endpoints/fixtures; keep tests at the client/contract level.
- Covered: config load, login/token flow, tag-filtered clips, `tags[]` encoding, stream detail playback URL, clip detail and signed media, 404/405/503, network failure, response validation, unsafe path params, contract sync.

## Definition of done

1. `make validate`, `make build`, `make test` (emulator) all **passed** for `COMPONENT=roku`; root `make validate` passes.
2. On a physical device, `make test` shows `rooibos-device` **passed** and `make smoke` **passed**.
3. Manual device checklist done and each item reported passed/failed/blocked: login (good and bad password), tag rails, search, live playback, clip playback, media-file playback, offline stream state, network-off state, session expiry back to login, remote focus on every screen and Back behaviour, deep link `contentId=stream:<name>` / `clip:<id>`.
4. Roku certification tests (https://developer.roku.com/dev/docs/cert-tests) reviewed on the device; results reported.
5. No token, password or device credential in config, source, logs or chat; `proxy.baseUrl` is the customer's proxy over HTTPS.
