# Apple TV (tvOS)

Agent-oriented summary. Full commands, layout and recovery: `tvos/AGENTS.md`. Shared rules: root `AGENTS.md`, `docs/CLIENT_SEMANTICS.md`, `docs/STORE_SUBMISSION.md`.

- **Stack:** Swift, SwiftUI, AVKit; XcodeGen project.
- **API client:** `Packages/StreamologyAPI/` (swift-openapi-generator plugin from a synced copy of `contract/openapi.yaml`; run `make sync-contract` after contract changes) plus hand-written wrapper.
- **Branding:** copy `examples/config/tvos.app.config.json` to the repo-root `app.config.json` (git-ignored), edit it (HTTPS proxy `baseUrl`, colors, assets; no secrets), then run the config step: `scripts/generate-config` -> `App/Generated/BrandConfig.swift`, `Config/Brand.xcconfig`.
- **Prerequisites:** macOS, Xcode 16+, XcodeGen, Python 3. Run `python3 scripts/doctor tvos` first.
- **Target device:** Apple TV or tvOS Simulator.
- **Build output:** Xcode archive (macOS).
- **Stable targets:** `make bootstrap|validate|test|build|smoke COMPONENT=tvos`. Each prints JSON status lines; report `pass`/`fail`/`blocked` exactly as printed.
- **Contract changes:** regenerate the client (`make -C tvos codegen` where it exists), then `make validate COMPONENT=tvos` must show no drift.
- **Caveat:** Never run on a physical Apple TV; Xcode tests run in CI on macOS runners, and every Xcode target reports `blocked` off macOS.
- **Content:** live streams, clips by tag, search, and the media-files rail (imported clips played via `/clips/{id}/media`; see `docs/SPEC.md` section 4).
- **Store:** Apple App Store (checklist in `docs/STORE_SUBMISSION.md`).
