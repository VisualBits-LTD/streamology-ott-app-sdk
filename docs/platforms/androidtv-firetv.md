# Android TV / Fire TV

Agent-oriented summary. Full commands, layout and recovery: `androidtv-firetv/AGENTS.md`. Shared rules: root `AGENTS.md`, `docs/CLIENT_SEMANTICS.md`, `docs/STORE_SUBMISSION.md`.

- **Stack:** Kotlin, Compose for TV, Media3/ExoPlayer. Android-based Fire OS only (Vega OS is not covered; confirm the device first).
- **API client:** `generated/` (never hand-edited) wrapped by `sdk/` (`StreamologyClient`, errors, playback).
- **Branding:** copy `examples/config/androidtv-firetv.app.config.json` to the repo-root `app.config.json` (git-ignored), edit it (HTTPS proxy `baseUrl`, colors, assets; no secrets), then run the config step: `tools/gen-config.py` -> `BrandConfig.kt`, `brand.xml`, `brand.properties`.
- **Prerequisites:** JDK 17-21, Gradle wrapper, Android SDK for builds. Run `python3 scripts/doctor androidtv-firetv` first.
- **Target device:** Android TV or Android-based Fire OS device (`minSdk 23`).
- **Build output:** debug APK under `app/build/outputs/apk/debug/`.
- **Stable targets:** `make bootstrap|validate|test|build|smoke COMPONENT=androidtv-firetv`. Each prints JSON status lines; report `pass`/`fail`/`blocked` exactly as printed.
- **Contract changes:** regenerate the client (`make -C androidtv-firetv codegen` where it exists), then `make validate COMPONENT=androidtv-firetv` must show no drift.
- **Caveat:** Verify D-pad navigation on a real device; viewer token is kept in encrypted preferences.
- **Content:** live streams, clips by tag, search, and the media-files rail (imported clips played via `/clips/{id}/media`; see `docs/SPEC.md` section 4).
- **Store:** Google Play (Android TV) and Amazon Appstore (checklist in `docs/STORE_SUBMISSION.md`).
