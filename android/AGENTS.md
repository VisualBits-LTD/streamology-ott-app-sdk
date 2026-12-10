# android/AGENTS.md

Android phone/tablet template: Kotlin, Jetpack Compose, Media3/ExoPlayer. Read the root `AGENTS.md` first (API v2 only, generated code never hand-edited, no secrets, integration-only tests, report `passed`/`failed`/`blocked`).

## Layout

| Path | What | Hand-edited? |
| --- | --- | --- |
| `generated/` | API client generated from `../contract/openapi.yaml` (OpenAPI Generator `kotlin`, `jvm-okhttp4`, kotlinx.serialization) | **Never** `src/`; only `build.gradle.kts` |
| `client/` | Thin wrapper: `StreamologyClient` (baseUrl + `TokenProvider`, timeouts, retry, `POST /auth/login`), stable errors (`ApiError`, `NetworkError`, `ResponseValidationError`), `HomeRepository` (rails by clip tag), playback helpers. JVM-only. | yes, except `config/BrandConfig.kt` (generated) |
| `app/` | Compose UI: login, home rails, clip/stream detail, player (ExoPlayer, PiP), search, settings, error/offline states | yes, except `res/values/brand.xml`, `brand.properties` (generated) |
| `scripts/gen-config.py` | Config generator: `app.config.json` -> `BrandConfig.kt`, `brand.xml`, `brand.properties`, logo/splash drawables | yes |
| `scripts/codegen` | Regenerates `generated/` (`--check` = drift check) | yes |

## Prerequisites

- **JDK 17** (17-21 accepted; JDK 22+ is rejected by the pinned Gradle 8.10). Set `JAVA_HOME`.
- Gradle: use the wrapper (`./gradlew`), nothing to install. Python 3 for the scripts.
- **Android SDK** only for `make build`: platform `android-35`, build-tools `35.0.0`. Set `ANDROID_HOME` or `sdk.dir=` in `android/local.properties` (git-ignored). Without an SDK `:app` is skipped and the JVM tests still run.
- Network for first run (Gradle, Maven Central, Google Maven, generator jar cached in `android/.tools/`).
- Run `scripts/doctor android` from the repo root first.

## Commands (from repo root, or `make -C android <target>`)

| Command | Does | Expected output |
| --- | --- | --- |
| `make bootstrap COMPONENT=android` | Wrapper starts, config is in sync | `{"target":"bootstrap","status":"pass"...}` |
| `make validate COMPONENT=android` | Config drift, codegen drift, compiles `generated` + `client` | `{"target":"validate","status":"pass"}` |
| `make test COMPONENT=android` | JVM integration tests (JUnit + OkHttp MockWebServer serving `fixtures/mock-proxy/`) | Gradle `BUILD SUCCESSFUL`, then `"target":"test","status":"pass"` |
| `make build COMPONENT=android` | `:app:assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk` (unsigned) | `"status":"pass"`, or `"status":"blocked"` when no Android SDK |
| `make smoke COMPONENT=android` | Happy path on the mock proxy: login, tag-filtered clips, stream playback URL | `"target":"smoke","status":"pass"` |
| `make -C android config [CONFIG=path]` | Regenerate native config | `generated Android config from ...` |
| `make -C android codegen` | Regenerate the API client | `generated N files from contract/openapi.yaml` |

A `blocked` JSON line means a prerequisite is missing (JDK or SDK); report it as blocked, never as passed.

## Branding (config pipeline)

1. Copy `examples/config/android.app.config.json` to the repo-root `app.config.json` (git-ignored) and edit: `appName`, `appId`, `version`, `proxy.baseUrl` (HTTPS proxy), colours, `features`, `support.url`. **No secrets**; the schema forbids them. Never put the Console app token in the app; the app holds only the viewer's proxy token obtained via `POST /auth/login`.
2. `make -C android config`, then `make validate COMPONENT=android`.
3. Optional logo/splash: put PNGs at the paths named in `branding.logo` / `branding.splash` (repo-relative); the generator copies them into `res/drawable-nodpi/`.
4. Replace the placeholder launcher icon `app/src/main/res/drawable/ic_launcher.xml` before store submission. Signing is never done here or in CI.

## Behaviour notes

- Rails: one page of recent clips grouped by tag id (the v2 contract has tag ids but no tag lookup, so rail titles read `Tag <id>`; "See all" uses the server-side `tags[]` filter), plus Live now, Latest, and Media files (clips with no source stream).
- Offline stream (disabled or no HLS URL) is a content state; network failure is `NetworkError`; a 401 clears the session and returns to login.
- Clip media URLs are signed and expire; the player fetches them on entry and on retry.

## Recovery

- `codegen drift`: `make -C android codegen`, review, commit. Never edit `generated/src`.
- `config drift`: `make -C android config`, commit the outputs.
- `need JDK 17-21`: `export JAVA_HOME=<jdk17>` and put it on `PATH`.
- `Unsupported class file / Gradle fails to start`: wrong JDK; same fix.
- `SDK location not found` / build blocked: set `ANDROID_HOME` (or `local.properties`), install `platforms;android-35` and `build-tools;35.0.0` with `sdkmanager`.
- Stale build: `./gradlew --stop` then delete `android/build` and `*/build`.

## Testing

- Framework: JUnit4 + OkHttp `MockWebServer` on the JVM (`make test`). No emulator, no UI tests, no app-function tests.
- Sample integration test: `client/src/test/kotlin/com/streamology/ott/client/ProxyIntegrationTest.kt`, with the mock proxy in `MockProxy.kt` (serves `fixtures/mock-proxy/` per `proxy/CONTRACT.md`: open login, bearer-protected reads, 401/404/405 problem documents). It covers config load, tag-filtered clip list, stream detail playback URL, login/token flow, non-2xx and network failures.
- Extend for your app: add a fixture route in `MockProxy.route`, then a `@Test` that builds `StreamologyClient(ClientConfig(proxy.baseUrl, { token }))` and asserts on the parsed result or on the recorded request (`proxy.server.takeRequest()`). Use `proxy.override` to force a response (errors, retries, malformed bodies).

## Definition of done

1. `make validate`, `make test`, `make smoke` report `passed`; `make build` reports `passed` (or `blocked` with the reason).
2. No hand edits under `generated/src`; no secrets; no `/api/v1`.
3. Device checks (report each as passed/failed/blocked; they cannot be run by `make`): login, tag rails and search, live/clip playback, media-file rail, error and offline states, rotation, PiP, hardware decode on a real device.
