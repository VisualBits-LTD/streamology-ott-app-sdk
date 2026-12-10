# Android (phone/tablet)

Agent-oriented summary. Full commands, layout and recovery: `android/AGENTS.md`. Shared rules: root `AGENTS.md`, `docs/CLIENT_SEMANTICS.md`, `docs/STORE_SUBMISSION.md`.

- **Stack:** Kotlin, Jetpack Compose, Media3/ExoPlayer.
- **API client:** `generated/` (OpenAPI Generator, never hand-edited) wrapped by `client/` (`StreamologyClient`, `TokenProvider`, errors, `HomeRepository`).
- **Branding:** copy `examples/config/android.app.config.json` to the repo-root `app.config.json` (git-ignored), edit it (HTTPS proxy `baseUrl`, colors, assets; no secrets), then run the config step: `scripts/gen-config.py` -> `BrandConfig.kt`, `brand.xml`, `brand.properties`.
- **Prerequisites:** JDK 17-21, Gradle wrapper, Android SDK (platform 35) only for `make build`. Run `python3 scripts/doctor android` first.
- **Target device:** Android phone/tablet or emulator.
- **Build output:** `app/build/outputs/apk/debug/app-debug.apk` (unsigned).
- **Stable targets:** `make bootstrap|validate|test|build|smoke COMPONENT=android`. Each prints JSON status lines; report `pass`/`fail`/`blocked` exactly as printed.
- **Contract changes:** regenerate the client (`make -C android codegen` where it exists), then `make validate COMPONENT=android` must show no drift.
- **Caveat:** `make build` reports `blocked` without an Android SDK; viewer token is kept in encrypted preferences.
- **Content:** live streams, clips by tag, search, and the media-files rail (imported clips played via `/clips/{id}/media`; see `docs/SPEC.md` section 4).
- **Store:** Google Play (checklist in `docs/STORE_SUBMISSION.md`).
