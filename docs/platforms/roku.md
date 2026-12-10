# Roku

Agent-oriented summary. Full commands, layout and recovery: `roku/AGENTS.md`. Shared rules: root `AGENTS.md`, `docs/CLIENT_SEMANTICS.md`, `docs/STORE_SUBMISSION.md`.

- **Stack:** BrighterScript (`.bs`), plain SceneGraph, `Video` node. No SGDEX.
- **API client:** Hand-written `src/source/api/ApiClient.bs` (no codegen; validated against the contract by tests).
- **Branding:** copy `examples/config/roku.app.config.json` to the repo-root `app.config.json` (git-ignored), edit it (HTTPS proxy `baseUrl`, colors, assets; no secrets), then run the config step: `scripts/generate-config.js` -> package `config`.
- **Prerequisites:** Node 18+ (`make bootstrap` installs BrighterScript). Run `python3 scripts/doctor roku` first.
- **Target device:** Roku with developer mode (sideload; one dev app at a time).
- **Build output:** `build/app.zip`.
- **Stable targets:** `make bootstrap|validate|test|build|smoke COMPONENT=roku`. Each prints JSON status lines; report `pass`/`fail`/`blocked` exactly as printed.
- **Contract changes:** regenerate the client (`make -C roku codegen` where it exists), then `make validate COMPONENT=roku` must show no drift.
- **Caveat:** Device tests and sideload report `blocked` without `ROKU_HOST`/`ROKU_PASSWORD`; never claim a device run that did not happen.
- **Content:** live streams, clips by tag, search, and the media-files rail (imported clips played via `/clips/{id}/media`; see `docs/SPEC.md` section 4).
- **Store:** Roku Channel Store (checklist in `docs/STORE_SUBMISSION.md`).
