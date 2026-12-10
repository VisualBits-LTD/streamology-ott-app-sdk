# Setup

Target: a branded, authenticated app plus proxy running in about two hours. This is a target to be verified with real users, not a guarantee.

## Checklist

1. Create a read-only app token (a project token with read-only permissions; see the SPEC dependency note). Keep it out of chat, the app and this repo.
2. Deploy the proxy: `wrangler deploy` (Cloudflare Worker, recommended) or `docker run` (Go, self-hosted), with the token set as a secret.
3. Set viewer credentials (usernames and hashed passwords) in the proxy secret or environment configuration.
4. Fill in `app.config.json` (proxy `baseUrl`, branding; start from `examples/config/`) and run the config generator.
5. Build the platform app, run it on a device, then replace assets, sign and submit.

Run `make bootstrap` then `scripts/doctor` first to see what your machine is missing.

## Starter prompt

Paste this into your AI coding assistant from the repo root:

> Read AGENTS.md and the selected platform and proxy guides. Run doctor; ask only for missing choices. Help me brand [app name] for [platform] using [Worker/Go]. Never request secrets in chat or embed the app token in the app. Validate and build, request confirmation before deployment, then guide me through device playback. Report passed, failed and blocked checks.

## Current state

All five app templates and both proxies are implemented. The Roku, iOS, tvOS and Android UIs have not been run on physical devices; complete the device checklist yourself. Xcode targets report `blocked` off macOS and are tested in CI on macOS runners.
