# AGENTS.md

Entry point for AI agents. Keep this file short; it holds invariants only.

## Invariants

1. **API v2 only.** Never call or reference API v1 endpoints. No VOD.
2. **Generated code is never hand-edited.** Change the contract or generator and regenerate.
3. **No secrets** in chat, apps, config, fixtures or the repo. Never ask the user to paste the Console token into chat or embed it in any shipped artifact. Placeholders only.
4. **Native runtimes only.** No React Native, Flutter, KMP-UI or web-view shells.
5. **Proxy parity.** `proxy/cloudflare-worker` and `proxy/selfhosted-go` must stay behaviorally identical per `proxy/CONTRACT.md` and pass `proxy/conformance/`.
6. **Tests are integration-only** against the proxy/API contract and `fixtures/mock-proxy/`. No UI or emulator tests.
7. Never claim a device test ran when it did not. Report each check as `passed`, `failed` or `blocked`.

## Workflow

- Read `SETUP.md`, then the nested `AGENTS.md` of the component you work in.
- Run `scripts/doctor` first. Use only the stable targets: `make bootstrap | validate | test | build | smoke` (optionally `COMPONENT=<dir>`).
- Config lives in one `app.config.json` validated by `app.config.schema.json`; it permits no secrets.
- Ask for confirmation before any deployment.

## Map

- `docs/SPEC.md` approved specification; `contract/openapi.yaml` curated v2 subset (proposed for publication by Console).
- `fixtures/mock-proxy/` shared JSON responses; `proxy/CONTRACT.md` proxy contract.
- `llms.txt` index of the above.
