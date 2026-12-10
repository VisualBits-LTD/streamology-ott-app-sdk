# tvos/AGENTS.md

Apple TV template (Swift, SwiftUI, AVKit). Read the root `AGENTS.md` first. Status: **implemented, not yet verified on macOS** (authored on Linux; see Verification status).

## Layout
- `project.yml` XcodeGen spec. The `.xcodeproj` is generated, git-ignored, never hand-edited.
- `Packages/StreamologyAPI/` local SwiftPM package. `openapi.yaml` is a synced copy of `../contract/openapi.yaml`; Apple's swift-openapi-generator plugin generates the client from it at build time (nothing generated is hand-written or edited). Hand-written wrapper: `StreamologyClient` (baseUrl + token provider, login via proxy `POST /auth/login`, one retry for transient failures), `Errors.swift` (`ApiError` with stable codes, `NetworkError`, `ResponseValidationError`, as in Console-UI SDK), `Models.swift`.
- `scripts/generate-config` template pipeline step: `app.config.json` -> `App/Generated/BrandConfig.swift` + `Config/Brand.xcconfig` (committed, header-marked, drift-checked). Source: `$APP_CONFIG`, else repo-root `app.config.json`, else `examples/config/tvos.app.config.json`.
- `App/` SwiftUI app: login, home rails (Live, Latest clips, Media files, one rail per clip tag), search, stream/clip detail, AVKit player, error/offline states, settings. Rails use `focusSection()` and `.buttonStyle(.card)` for Siri Remote focus.
- `Tests/` integration tests only (`MockProxy` URLProtocol serving `../fixtures/mock-proxy/`, the sample pattern to extend).

## Prerequisites
macOS with Xcode 16+ and tvOS Simulator runtime; Homebrew (installs XcodeGen); Python 3 (config generator; optional `pip install jsonschema` for full schema validation). Run `scripts/doctor tvos`. On Linux/Windows every Xcode target reports `blocked`.

## Commands (run from repo root, or `make -C tvos <target>`)
| Command | Does | Expected output |
| --- | --- | --- |
| `make bootstrap COMPONENT=tvos` | generate config, `xcodegen generate`, resolve packages | `StreamologyTV.xcodeproj` exists |
| `make validate COMPONENT=tvos` | config drift, contract copy sync, v2-only, XcodeGen on macOS | JSON lines all `pass` (`blocked` for Xcode part off macOS) |
| `make test COMPONENT=tvos` | `xcodebuild test` on tvOS Simulator (`SIM_NAME="Apple TV"` override) | `** TEST SUCCEEDED **`, 10 tests |
| `make build COMPONENT=tvos` | simulator build, derived data in `tvos/build` | `** BUILD SUCCEEDED **` |
| `make smoke COMPONENT=tvos` | install, launch, terminate on Simulator | `{"target":"smoke","status":"pass"}` |

Branding: edit `app.config.json`, then `make config -C tvos` and commit the regenerated files. Never put tokens in config.

## Recovery
- Config drift: `make -C tvos config`, commit. Contract drift: `make -C tvos sync-contract` (never edit `openapi.yaml` in the package; change `contract/openapi.yaml`).
- Plugin/package errors: builds pass `-skipPackagePluginValidation`; in Xcode, trust the OpenAPIGenerator plugin once. Delete `tvos/build` and `*.xcodeproj`, re-run bootstrap.
- Simulator not found: `xcrun simctl list devices available | grep "Apple TV"`, then `make test SIM_NAME="<name>"`.
- Generated-client shape mismatch after a contract change: fix only the wrapper/`Models.swift`.
- Signing, provisioning and App Store upload are the customer's, never done in CI (`CODE_SIGNING_ALLOWED=NO`).

## Notes
- Tag rails are titled "Tag <id>": the API v2 subset exposes tag ids only and no tag-name endpoint.
- `logo`/`splash` config paths are emitted into `BrandConfig` but not turned into tvOS layered icon assets; supply the App Icon & Top Shelf set in an asset catalog yourself.
- Viewer token lives in Keychain; HTTPS only; the Console app token never enters the app.

## Testing
XCTest with `URLProtocol` stubbing (`Tests/MockProxy.swift`) over `fixtures/mock-proxy/`; sample in `Tests/ProxyIntegrationTests.swift` (config load, login/token flow, tag-filtered clips, stream playback URL parse, non-2xx and network failures). No UI tests. `make test COMPONENT=tvos`.

## Verification status (honest)
Authored on Linux: verified only config generation and drift check, YAML validity, contract sync, root `scripts/validate`. NOT verified (no Xcode/Swift here): XcodeGen output, package resolution, generator plugin output vs. wrapper code, Swift compilation, tests, Simulator run. Spec deviation: generated client is produced by the plugin at build time, not committed under `generated/`; run the first macOS build, then decide whether to commit generator output. Siri Remote focus and hardware decode need a real Apple TV.

## Definition of done
`make validate/test/build/smoke COMPONENT=tvos` pass on macOS; sample test extended for your app; real-device checklist: login, tag rails and search, live/clip/media playback, error and offline states, Siri Remote focus; no secrets in repo.
