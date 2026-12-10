# androidtv-firetv/AGENTS.md

Template for **Android TV** and **Android-based Fire OS (Fire TV)**: Kotlin, Compose for TV, Media3/ExoPlayer. Read the root `AGENTS.md` first; its invariants apply here.

## First step: confirm the device generation

Ask the user which Fire TV / Android TV device they target **before doing anything else**.

- Android TV, Google TV, and Fire TV devices running **Fire OS (Android-based)** are covered.
- **Vega OS (React Native) Fire TV devices are NOT supported.** If the user's device runs Vega OS, stop and tell them this template does not apply (a Vega track is future work in `docs/SPEC.md` section 11).
- The template uses `minSdk 23`: Fire OS 6 and later, Android TV 6 and later. Fire OS 5 (API 22) is not supported.

## Layout

| Path | What | Hand-edit? |
| --- | --- | --- |
| `generated/` | OpenAPI Generator Kotlin client from `../contract/openapi.yaml` | **Never.** Run `make codegen` |
| `sdk/` | Thin wrapper: `StreamologyClient` (baseUrl + `TokenProvider`, timeouts, GET retry, `login`), stable errors (`ApiError`, `NetworkError`, `ResponseValidationError`, codes as in Console-UI SDK), playback helpers; holds the integration tests | Yes |
| `app/` | Compose for TV app: login, home rails, search, stream/clip detail, player, error/offline states, settings | Yes, except the generated files below |
| `app/.../BrandConfig.kt`, `app/brand.properties`, `app/src/main/res/values/brand.xml`, `brand_logo.*` | Branding mapped from `app.config.json` | **Never.** Run `make config` |
| `tools/` | `codegen.sh`, `gen-config.py`, `java-check.sh`, `openapi-generator.json` | Yes |

Branding: edit `app.config.json` at the repo root (copy `examples/config/androidtv-firetv.app.config.json`), then `make config COMPONENT=androidtv-firetv`. The generator reads `app.config.json` if present, else the example. It maps name, `appId`, version, `proxy.baseUrl`, colours, logo, feature flags, support URL and diagnostics default. `branding.logo` must be a repo-relative PNG that exists, otherwise a placeholder vector is used. The leanback banner (`app/src/main/res/drawable/banner.xml`) composes the brand colour and logo. No secrets in config; the generator rejects token-like keys.

## Prerequisites

- **JDK 17** (Temurin). Gradle 8.14 and Kotlin 2.0 do not run on JDK 25+; if your default `java` is newer, set `JAVA_HOME` to a JDK 17. `tools/java-check.sh` reports this.
- Gradle wrapper is committed (`./gradlew`); do not install Gradle.
- `curl` and `python3` (`pip install jsonschema` optional, for full schema validation).
- **Android SDK** (platform 35, build-tools 35) for `:app`: set `ANDROID_HOME` or `sdk.dir` in `local.properties`. Without it `:app` is not part of the Gradle build and `make build` reports `blocked` for the APK. `:generated` and `:sdk` need only the JDK. Accepting Android SDK licenses is the user's decision; never accept them silently.
- Run `scripts/doctor androidtv-firetv` from the repo root first.

## Commands (repo root, or `make -C androidtv-firetv <target>`)

| Command | Does | Expected output |
| --- | --- | --- |
| `make bootstrap COMPONENT=androidtv-firetv` | Checks JDK, downloads the Gradle distribution via the wrapper | `{"...","status":"pass"}` for `jdk` and `bootstrap` |
| `make validate COMPONENT=androidtv-firetv` | Drift checks: `app.config.json` vs generated native config, contract vs `generated/` | `config-drift` and `codegen-drift` `pass`, then `validate` `pass` |
| `make test COMPONENT=androidtv-firetv` | `:sdk:test` JVM integration tests | 14 tests `PASSED`, `BUILD SUCCESSFUL`, `test` `pass` |
| `make build COMPONENT=androidtv-firetv` | `:sdk:assemble` and, with an Android SDK, `:app:assembleDebug` | `build` `pass` (APK in `app/build/outputs/apk/debug/`) or `blocked` with `no Android SDK` |
| `make smoke COMPONENT=androidtv-firetv` | Login, tag-filtered list and playback-URL tests only | `smoke` `pass`; `device-checklist` is always `blocked` here |
| `make codegen` / `make config` (inside `androidtv-firetv/`) | Regenerate client / native config | files rewritten; commit them |

Heavy builds: the Makefile already runs Gradle under `nice -n 19`.

## Recovery

- **`codegen-drift` fails:** run `make codegen` and commit `generated/`. Do not edit generated files. The generator jar (OpenAPI Generator 7.10.0, checksum-verified) is cached under `.tools/` (git-ignored); set `OAG_JAR` to use a local copy.
- **`config-drift` fails:** run `make config` and commit the outputs.
- **`JDK ... unsupported`:** export `JAVA_HOME` to a JDK 17 and retry.
- **`:app` not found / `build` is `blocked`:** install the Android SDK and set `ANDROID_HOME`, or add `sdk.dir` to `local.properties` (git-ignored). Use `-PskipApp=true` to exclude `:app` on purpose.
- **Stale Gradle state:** `./gradlew --stop` then `rm -rf .gradle build */build` and rerun.
- The curated contract has a YAML flow-mapping typo in `Clip.status_detail`; `codegen.sh` passes `--skip-validate-spec` for that reason. Fix it in the contract owner's file, not in `generated/`.

## Architecture notes

- `baseUrl` is the proxy (HTTPS only; `allowInsecureHttp` exists for tests only). The app never holds the Console app token: `OttApplication` supplies the **viewer** token from `SessionStore` (Keystore-backed `EncryptedSharedPreferences`), obtained through proxy `POST /auth/login`.
- API v2 has no live-status field. A stream is playable when `enabled` and an HLS URL exists; a playable live manifest that fails with an HTTP error is shown as "stream offline", distinct from the network-offline state.
- Contract limits worth knowing: there is no tags endpoint, so tag rails are titled by tag id (rails group the first 100 clips; opening a tag filters with `tag=<id>`). There is no separate media-files endpoint, so imported clips (no source stream) form the "Media files" rail. Replace these once Console publishes richer routes.
- Clip rails use `include=media` for thumbnails; signed URLs expire, so playback fetches `/clips/{id}/media` at play time.

## Testing

JUnit 4 + OkHttp `MockWebServer`, JVM only, in `sdk/src/test/kotlin/.../ContractIntegrationTest.kt`. It replays `fixtures/mock-proxy/` (path passed as the `fixtures.dir` system property) through the real HTTP stack and generated client. Covered: config load, login/token flow, tag-filtered and `tags[]` lists, `include=media`, stream playback URL, clip media URL, non-2xx to stable error codes, 503 retry, network failure, contract-breaking body. **No UI, app-function or emulator tests.** To extend for the customer's own app: add a fixture to `fixtures/mock-proxy/` (shared, keep it contract-valid), enqueue it, call the `StreamologyClient` method, assert the request path/query and parsed result. Copy an existing test as the pattern.

## Definition of done

Report each item as `passed`, `failed` or `blocked`; never claim a device test ran when it did not.

1. `make validate`, `make test`, `make build` (APK) and `make smoke` pass for this component; root `make validate` passes (v2-only, secret scan).
2. Device checklist on a **real** Android TV or Fire OS device (confirmed generation, not Vega): login; tag rails and search; live, clip and media-file playback; error and offline states (airplane mode, stopped stream); full D-pad focus navigation (every screen reachable and operable with D-pad, Back, and Select only). These are `blocked` unless actually run on a device.
3. Branding in `app.config.json`, `make config` run, outputs committed; no token or secret in config, code or the APK.
4. Customer signs the release build with their own keystore; signing is never configured in this repo.
