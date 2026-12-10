# tvos/AGENTS.md

Status: **stub**. The template is not implemented yet. Read the root `AGENTS.md` first.

- **Stack:** Swift, SwiftUI, AVPlayer; generated Swift client under `generated/`, never hand-edited.
- **Prerequisites:** macOS with Xcode 16+. Run `scripts/doctor tvos`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=tvos` (reports `blocked` until a component Makefile exists).
- **Expected output:** `xcodebuild` build succeeds for the tvOS Simulator; tests pass.
- **Recovery:** on codegen drift, regenerate and commit; signing and provisioning are the customer's and never done in CI.
- **Completion checks:** login, tag rails and search, live/clip/media playback, errors, Siri Remote focus. The simulator cannot prove remote/focus or hardware decode behavior; verify on a real Apple TV.
- **Testing:** XCTest with `URLProtocol` stubbing or a local mock server using `fixtures/mock-proxy/`; `xcodebuild test` on the Simulator. No UI tests. A sample integration test will live here; extend it for the customer's own app.
