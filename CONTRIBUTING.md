# Contributing

Thanks for helping. Read [AGENTS.md](AGENTS.md) and [docs/SPEC.md](docs/SPEC.md) first; they define the invariants.

## Ground rules
- API v2 only, native runtimes only, no secrets, never hand-edit generated code.
- Keep the Worker and Go proxies behaviorally identical and passing `proxy/conformance/`.
- Tests are integration-only against `fixtures/mock-proxy/`; no UI or emulator tests.
- Contract or fixture changes must keep `contract/openapi.yaml` and `fixtures/mock-proxy/` aligned (`make validate`).

## Workflow
1. Open an issue describing the change.
2. Branch, make a focused change, run `make validate test build smoke` for the affected component.
3. Open a pull request linking the issue. By contributing you agree your work is licensed under Apache-2.0.
