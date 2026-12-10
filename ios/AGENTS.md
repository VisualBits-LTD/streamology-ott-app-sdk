# ios/AGENTS.md

Status: **implemented** (iPhone/iPad, Swift + SwiftUI + AVKit). Read the root `AGENTS.md` first (invariants: API v2 only, generated code never hand-edited, no secrets, integration tests only).

## Layout

| Path | What | Edit? |
| --- | --- | --- |
| `project.yml` | XcodeGen spec; `OTTApp.xcodeproj` is generated and git-ignored | yes |
| `App/` | SwiftUI app: login, home rails, search, clip/stream detail, AVKit player, settings, offline/error states | yes |
| `Packages/OTTKit/` | Hand-written wrapper: `OTTClient` (base URL, token provider, timeout, GET retry), stable `OTTError`, login | yes |
| `Packages/OTTKit/Tests/OTTKitTests/` | Sample integration test (`StubURLProtocol` serving `fixtures/mock-proxy/`) | yes |
| `generated/OTTGeneratedAPI/` | Swift client generated from `contract/openapi.yaml` (OpenAPI Generator 7.10.0, `swift6`) | **never** |
| `generated/Brand/` | `BrandConfig.swift`, `Brand.xcconfig`, `Brand.xcassets` generated from the app config | **never** |
| `scripts/codegen`, `scripts/gen-config` | the two pipeline steps | yes |

## Prerequisites

- **Build/test/smoke:** macOS with Xcode 16+ (iOS 16+ Simulator runtime, e.g. iPhone 16), Homebrew (installs `xcodegen`), Python 3.
- **validate/codegen:** Python 3; Docker for the codegen drift check (any OS). `pip install jsonschema` for full config validation.
- Run `scripts/doctor ios` first. On a non-macOS host `bootstrap|test|build|smoke` print `{"status":"blocked"...}` and exit 0: report them as **blocked**, never passed.

## Commands (repo root; add `COMPONENT=ios`)

| Command | Does | Expected output |
| --- | --- | --- |
| `make bootstrap COMPONENT=ios` | `gen-config`, `xcodegen generate`, resolve packages | `{"target":"bootstrap","status":"passed"}` |
| `make validate COMPONENT=ios` | config drift check; regenerate client and fail on drift (needs Docker) | `ios-config` and `ios-codegen-drift` `pass` |
| `make test COMPONENT=ios` | `xcodebuild test -scheme OTTKit` on the Simulator (override with `SIM_DEST='platform=iOS Simulator,name=iPhone 15'`) | 10 tests, 0 failures, `status":"passed"` |
| `make build COMPONENT=ios` | build `OTTApp` for the iOS Simulator, no signing | `status":"passed"` |
| `make smoke COMPONENT=ios` | build, then check the built app's bundle id matches the app config (does not launch) | `status":"passed"` |
| `make codegen COMPONENT=ios` | regenerate `generated/OTTGeneratedAPI` from the contract | `ios-codegen` `pass` |
| `make config COMPONENT=ios` | regenerate `generated/Brand/` from the app config | `ios-config` `pass` |

## Branding and config

Edit **`ios/app.config.json`** (copy `examples/config/ios.app.config.json`; schema `app.config.schema.json`, no secrets allowed). If absent, the example is used. Then `make config COMPONENT=ios` (also run by bootstrap/test/build). It sets app name, bundle id, version, proxy base URL, colors, feature flags, support URL and, if the files exist, `Logo`/`Splash` images (repo-relative `branding.logo`/`branding.splash`). Re-run `make bootstrap` after changing config. Splash is copied into the asset catalog but not yet wired to a launch screen.

## API client

- The generated client (`generated/`) is wrapped by `OTTKit.OTTClient(baseURL:timeout:tokenProvider:session:)`. The token provider is read on every request. `login(username:password:)` calls proxy `POST /auth/login` (not in the curated contract).
- Errors are `OTTError` with a stable `code` (`unauthenticated`, `not_found`, `rate_limited`, `service_unavailable`, ... from the Problem body, plus client-side `offline`, `timeout`, `invalid_response`). `unauthenticated` returns the user to login. GETs are retried on `offline|timeout|service_unavailable|server_error`.
- Generated model `Stream` clashes with `Foundation.Stream`; use the `OTTStream`/`OTTClip` aliases.
- The generator needs `--skip-validate-spec` because the contract's `Clip.status_detail` description contains an unquoted comma in a YAML flow map. Fix it in `contract/openapi.yaml` (outside `ios/`), then drop the flag.
- The generated code only builds on Apple platforms as emitted (it references `MobileCoreServices`); do not build it on Linux.

## Product behavior and known gaps

- Home: live streams rail, latest clips, media files (clips with no stream), and one rail per most-used clip tag (`tags` are ids; the contract has no tag-name endpoint, so titles read `Tag <id>`; "See all" uses `tags[]=<id>`). Search: debounced text (`q`/`search`) plus a tag slug/name filter, paged.
- Live status is not in API v2; the stream detail plays `urls.hls` (falls back to `hls_low_latency`) and shows player errors.
- Clip playback fetches fresh signed URLs from `/clips/{id}/media` on demand and again on retry. No thumbnails in lists (would need a media call per clip).
- Player: `AVPlayerViewController`, PiP and rotation enabled (Info.plist `UIBackgroundModes=audio`).

## Recovery

- **Drift failure** (`ios-codegen-drift` or `ios-config`): run `make codegen` / `make config`, review, commit.
- **Missing project / "scheme not found":** `make bootstrap COMPONENT=ios`; `rm -rf ios/build ios/OTTApp.xcodeproj` and retry if stale.
- **Simulator not found:** `xcrun simctl list devices available`, then `SIM_DEST='platform=iOS Simulator,name=<device>' make test COMPONENT=ios`.
- **Package resolution errors:** `rm -rf ios/Packages/OTTKit/.build ios/build`, rerun.
- Signing and provisioning are the customer's and never done in CI.

## Testing

XCTest integration tests only (no UI or app-function tests). `Packages/OTTKit/Tests/OTTKitTests/OTTClientIntegrationTests.swift` runs the real generated client and wrapper against `fixtures/mock-proxy/*.json` through `StubURLProtocol` (config load, login/token, tag-filtered list, stream playback URL, signed media, 401/404/405 mapping, offline, retry). To extend for your app: add a handler in `StubURLProtocol.reset { request in .init(fixture: "...") }` (or an inline `body`), call `OTTClient`, assert request path/query/headers and the decoded result or `OTTError.code`. Set `MOCK_PROXY_FIXTURES` to use another fixture directory. Run with `make test COMPONENT=ios`; CI uses a GitHub macOS runner (`macos-15`, Xcode 16).

## Definition of done

1. `make validate`, `make test`, `make build`, `make smoke` report `passed` on macOS (anything else is reported with its true status).
2. Generated code is unmodified (drift check passes); no secrets in config, fixtures or source.
3. Manual, on a real device or Simulator, each reported `passed|failed|blocked`: login, tag rails and search, live/clip playback, error and offline states, rotation, PiP. Decode and PiP must be verified on a real device.
