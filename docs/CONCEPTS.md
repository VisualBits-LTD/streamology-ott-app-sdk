# Concepts

Plain-language ideas behind the SDK. No code and no commands here.

## The building blocks

```mermaid
mindmap
  root((OTT App SDK))
    Apps
      Roku
      Apple TV
      iPhone and iPad
      Android
      Android TV and Fire TV
    Proxy
      Cloudflare Worker
      Self-hosted Go service
    Content
      Live streams
      Clips
      Media files
    Organizing
      Tags
      Rows and categories
      Search
```

## Content types

```mermaid
flowchart TD
  C[Your Streamology account] --> L[Live streams<br/>happening now]
  C --> K[Clips<br/>saved moments]
  C --> F[Media files<br/>clips you imported, with no live source]
  K -->|labelled with| T[Tags]
  T --> R[Home rows, categories, search]
```

Tags are how you organize what viewers see. Label a clip "news" and it can appear in a News row and in search results.

## Who holds which key

```mermaid
flowchart LR
  subgraph Viewer side
    U[Viewer<br/>username and password]
    A[App]
  end
  subgraph Your side
    P[Proxy<br/>holds the access key]
  end
  S[Streamology]
  U --> A
  A -->|short-lived sign-in pass| P
  P -->|access key, read-only| S
```

- The **viewer** signs in with a username and password you give them.
- The **app** only ever holds a short-lived pass, never your access key.
- The **proxy** holds the access key and only allows reading content.

## Your job and the SDK's job

```mermaid
flowchart LR
  subgraph You
    B[Brand the app<br/>name, colours, logo]
    D[Deploy the proxy]
    Sub[Sign and submit to the store]
  end
  subgraph SDK
    T[Native app template]
    X[Proxy]
    G[Shared contract and tests]
  end
  B --> T
  D --> X
  T --> Sub
  G --> T
  G --> X
```

You own your store accounts, signing keys and content rights. The SDK provides everything else.
