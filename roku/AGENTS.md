# roku/AGENTS.md

Status: **stub**. The template is not implemented yet. Read the root `AGENTS.md` first.

- **Stack:** BrightScript, plain SceneGraph. No SGDEX (support ends 2027-01-31). Video node for playback. BrightScript client is hand-written and validated against `contract/openapi.yaml` by a fixture test.
- **Prerequisites:** Node 18+, BrighterScript; a Roku device with developer mode (one sideloaded app at a time). Run `scripts/doctor roku`.
- **Commands:** `make bootstrap|validate|test|build|smoke COMPONENT=roku` (reports `blocked` until a component Makefile exists).
- **Expected output:** build produces a sideloadable package; `make test` reports passed/failed/blocked.
- **Recovery:** if sideload fails, re-check developer mode, device IP and password handling (never paste the device password into chat).
- **Completion checks:** login, tag rails and search, live/clip/media playback, error states, remote focus, Roku certification tests.
- **Testing:** Rooibos against `fixtures/mock-proxy/`; run on a physical device and report passed/failed/blocked. Sample test will live in this directory; extend it for the customer's own app. Never claim a device run that did not happen.
