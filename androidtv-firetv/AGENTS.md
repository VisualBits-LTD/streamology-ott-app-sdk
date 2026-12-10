# androidtv-firetv/AGENTS.md

Status: **stub**. The template is not implemented yet. Read the root `AGENTS.md` first.

- **First step:** confirm the target device generation. This template covers Android TV and Android-based Fire OS only. **Vega OS (React Native) Fire TV devices are not covered**; stop and tell the user.
- **Stack:** Kotlin, Compose for TV (Leanback decision pending, SPEC section 12), Media3/ExoPlayer; generated client under `generated/`, never hand-edited.
- **Prerequisites:** JDK 17, Gradle wrapper. Run `scripts/doctor androidtv-firetv`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=androidtv-firetv` (reports `blocked` until a component Makefile exists).
- **Expected output:** debug build succeeds; `make test` passes on the JVM.
- **Recovery:** on codegen drift, regenerate and commit.
- **Completion checks:** login, tag rails and search, live/clip/media playback, errors, full D-pad focus navigation on a real device.
- **Testing:** JUnit + OkHttp MockWebServer using `fixtures/mock-proxy/`; no emulator or UI tests. A sample integration test will live here; extend it for the customer's own app.
