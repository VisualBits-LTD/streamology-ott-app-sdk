# Architecture

Diagrams only. For the technical specification see [SPEC.md](SPEC.md).

## System overview

```mermaid
flowchart LR
  A[Native app<br/>Roku / Android / TV / iOS] -->|proxy address + viewer pass| P[SDK proxy<br/>Cloudflare Worker or Go<br/>sign-in, read-only, allow-list]
  P -->|access key held by proxy| C[Streamology Console API v2]
  C --> P --> A
  A -->|video playback| CDN[Media delivery]
```

## Sign-in and browsing

```mermaid
sequenceDiagram
  participant V as Viewer app
  participant P as SDK proxy
  participant C as Streamology
  V->>P: Sign in (username, password)
  P->>P: Check password, issue short-lived pass
  P-->>V: Pass (or rejection)
  V->>P: Show clips tagged "news"
  P->>P: Check pass, read-only, allowed route
  P->>C: Same request with the access key
  C-->>P: Clips
  P-->>V: Clips
```

## One contract, many clients

```mermaid
flowchart TD
  K[Console API v2<br/>curated contract] --> G[Generated clients<br/>Kotlin, Swift]
  K --> R[Hand-written Roku client<br/>checked against the contract]
  K --> W[Worker proxy]
  K --> O[Go proxy]
  F[Shared sample data] --> G
  F --> R
  F --> W
  F --> O
  Q[Shared proxy checks] --> W
  Q --> O
```

Every platform and both proxies are built from, and tested against, the same contract and sample data. That is how they stay in step.

## Repository map

```mermaid
flowchart TD
  Root[streamology-ott-app-sdk] --> Apps[roku, android, androidtv-firetv, tvos, ios]
  Root --> Px[proxy<br/>cloudflare-worker, selfhosted-go, conformance]
  Root --> Ct[contract and fixtures]
  Root --> Dc[docs and setup guides]
  Root --> Sc[scripts and CI]
```

## Build and checks

```mermaid
flowchart LR
  E[Edit config] --> Dr[Doctor check]
  Dr --> Va[Validate]
  Va --> Te[Test]
  Te --> Bu[Build]
  Bu --> Sm[Smoke]
  Sm --> Dev[Try on a real device]
```

Everyone, including automation, runs the same five steps.
