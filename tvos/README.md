# Apple TV (tvOS) template

A branded, fully native Apple TV (tvOS) app that plays your Streamology live streams, clips (organized by tag) and media files through your proxy.

1. Copy `../examples/config/tvos.app.config.json` to `../app.config.json`, then set your app name, colors, assets and proxy `baseUrl`. Never put an access key in the app.
2. Run the setup checks: `python3 ../scripts/doctor tvos`, then `make bootstrap validate test build COMPONENT=tvos` from the repository root.
3. Run the app on a device and check sign-in, rows, search and playback.

An AI coding assistant should start from [`AGENTS.md`](AGENTS.md) in this folder and [`../docs/platforms/tvos.md`](../docs/platforms/tvos.md). Store steps: [`../docs/STORE_SUBMISSION.md`](../docs/STORE_SUBMISSION.md).
