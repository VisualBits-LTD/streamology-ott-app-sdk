# iPhone / iPad (iOS) template

A branded, fully native iPhone / iPad (iOS) app that plays your Streamology live streams, clips (organized by tag) and media files through your proxy.

1. Copy `../examples/config/ios.app.config.json` to `../app.config.json`, then set your app name, colors, assets and proxy `baseUrl`. Never put an access key in the app.
2. Run the setup checks: `python3 ../scripts/doctor ios`, then `make bootstrap validate test build COMPONENT=ios` from the repository root.
3. Run the app on a device and check sign-in, rows, search and playback.

An AI coding assistant should start from [`AGENTS.md`](AGENTS.md) in this folder and [`../docs/platforms/ios.md`](../docs/platforms/ios.md). Store steps: [`../docs/STORE_SUBMISSION.md`](../docs/STORE_SUBMISSION.md).
