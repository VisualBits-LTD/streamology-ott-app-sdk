# Streamology OTT App SDK

Ready-made, fully native apps that let your audience watch your Streamology live streams, clips and media files on their TV, phone and tablet. Pick a template, add your branding, and publish it under your own name in the app stores.

## What you get

| Platform | Device |
| --- | --- |
| Roku | Roku TVs and players |
| Apple TV (tvOS) | Apple TV |
| iPhone / iPad (iOS) | Apple phones and tablets |
| Android | Android phones and tablets |
| Android TV / Fire TV | Android TV and Amazon Fire TV (Android-based) |

Each app is written in the language and toolkit its platform expects. There are no web-view wrappers and no cross-platform runtimes.

It also includes a small **proxy**: a ready-to-deploy service that sits between your apps and your Streamology account, so a working, password-protected app needs no custom backend.

## How the pieces fit

```mermaid
flowchart LR
  V[Your viewers] --> A[Your branded app]
  A --> P[Your proxy<br/>sign-in and safety checks]
  P --> S[Streamology]
  S --> P
  P --> A
  A --> M[Video delivery]
```

Your Streamology access key stays inside the proxy. It is never placed in an app, so it cannot be pulled out of a downloaded copy.

## What viewers see

- Live streams, with a clear live or offline state
- Clips grouped into rows and categories by **tag**, plus search
- Media files
- Smooth native video playback, with full remote control on TVs

## Getting started

Follow [SETUP.md](SETUP.md). It has a short checklist and a ready-made prompt you can give to an AI assistant, which can do most of the work for you. The goal is a branded, working app in about two hours.

## Learn more

- [Concepts](docs/CONCEPTS.md): the ideas in plain language
- [Architecture](docs/ARCHITECTURE.md): diagrams of how everything connects
- [Specification](docs/SPEC.md): the full approved design

## Status

The five app templates (Roku, Android TV / Fire TV, Android, iOS, tvOS) and both proxies (Cloudflare Worker, self-hosted Go) are implemented. The specification is **Approved**, not yet marked Implemented: the Roku, iOS, tvOS and Android UIs have never been run on physical devices, and the Xcode tests run in CI on macOS runners. Device checklists remain for you to complete. See the specification.

## License

Apache-2.0. See [LICENSE](LICENSE). The Streamology name and logos are not covered by that license; see [TRADEMARKS.md](TRADEMARKS.md).
