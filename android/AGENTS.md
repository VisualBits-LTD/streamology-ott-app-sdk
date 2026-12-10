# android/AGENTS.md

Status: **stub**. The template is not implemented yet. Read the root `AGENTS.md` first.

- **Stack:** Kotlin, Jetpack Compose, Media3/ExoPlayer; generated Kotlin client (OpenAPI Generator, kotlinx.serialization) under `generated/`, never hand-edited.
- **Prerequisites:** JDK 17, Gradle wrapper. Run `scripts/doctor android`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=android` (reports `blocked` until a component Makefile exists).
- **Expected output:** debug build succeeds; `make test` passes on the JVM without an emulator.
- **Recovery:** on codegen drift, regenerate and commit; on Gradle failures check JDK version first.
- **Completion checks:** login, tag rails and search, live/clip/media playback, error states, rotation and PiP; verify hardware decode on a real device. Signing is never done in CI.
- **Testing:** JUnit + OkHttp MockWebServer using `fixtures/mock-proxy/`; no emulator or UI tests. A sample integration test will live here; extend it for the customer's own app.
