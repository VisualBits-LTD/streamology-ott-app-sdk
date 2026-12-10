# iPhone / iPad (iOS)

Agent-oriented summary. Full commands, layout and recovery: `ios/AGENTS.md`. Shared rules: root `AGENTS.md`, `docs/CLIENT_SEMANTICS.md`, `docs/STORE_SUBMISSION.md`.

- **Stack:** Swift, SwiftUI, AVKit; XcodeGen project.
- **API client:** `generated/OTTGeneratedAPI/` (never hand-edited) wrapped by `Packages/OTTKit/` (`OTTClient`, `OTTError`).
- **Branding:** copy `examples/config/ios.app.config.json` to the repo-root `app.config.json` (git-ignored), edit it (HTTPS proxy `baseUrl`, colors, assets; no secrets), then run the config step: `scripts/gen-config` -> `generated/Brand/`.
- **Prerequisites:** macOS, Xcode 16+, XcodeGen, Python 3 (codegen drift needs Docker). Run `python3 scripts/doctor ios` first.
- **Target device:** iPhone/iPad or Simulator.
- **Build output:** Xcode archive (macOS).
- **Stable targets:** `make bootstrap|validate|test|build|smoke COMPONENT=ios`. Each prints JSON status lines; report `pass`/`fail`/`blocked` exactly as printed.
- **Contract changes:** regenerate the client (`make -C ios codegen` where it exists), then `make validate COMPONENT=ios` must show no drift.
- **Caveat:** Every Xcode target reports `blocked` off macOS; Simulator has decode and PiP limits.
- **Content:** live streams, clips by tag, search, and the media-files rail (imported clips played via `/clips/{id}/media`; see `docs/SPEC.md` section 4).
- **Store:** Apple App Store (checklist in `docs/STORE_SUBMISSION.md`).
