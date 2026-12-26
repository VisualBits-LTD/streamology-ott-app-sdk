# Console v2 contract refresh

- Status: **Approved** (scope approved by the user 2026-12-26)
- Docmost: Not required
- Contract version: `0.2.0-proposed` (was `0.1.0-proposed`)
- Sources: Streamology Console `API_V2_STREAMS`, `API_V2_CLIPS`, `API_V2_CONVENTIONS`, `PLAYER_REMOTE_CONFIG` docs and the Console Scribe OpenAPI. `contract/openapi.yaml` stays hand-curated; only the viewer-relevant response and query schemas are copied.

## Scope
1. Refresh the existing stream and clip schemas to current v2.
2. Add stream status reads: `GET /streams/status`, `GET /streams/{name}/status`.
3. Add the read-only player read a viewer app needs: `GET /player-config`.

Out of scope: channels/now-playing, schedules, syndication endpoints, `include=syndicated`, publish URLs (`srt`/`rtmp`), player and layout management reads (`/players`, `/players/{id}`, `/player`, `/layouts`).

## Contract changes
| Operation | Change |
| --- | --- |
| `listStreams` | `urls` on every item (`thumbnail`, `dvr_thumbnail`); new filters `sort`, `enabled`, `location`, `region`, `bbox`; `search` is 3 to 255 chars. |
| `getStream` | `urls` adds `hls`, `hls_low_latency`, `dvr`, `thumbnail`, `dvr_thumbnail`. |
| `getStreamsStatus` (new) | `names[]` (1 to 100, distinct) returns `{data: StreamStatus[]}`. |
| `getStreamStatus` (new) | `{data: StreamStatus}`; 404 for a name outside the project. |
| `listClips` | **`q` is renamed `search`** (3 to 255 chars, also matches transcript words); new `sort`, `from`, `to`, `status`; `include` is a comma-separated list (`drafts`, `media`). |
| `getClip` | adds `transcript` (null or `{transcribed_at, words[]}`); `status_detail` is nullable. |
| `getPlayerConfig` (new) | `{data: {player, project_id, version, schema_version, config, layouts}}`; ETag, `private, max-age=60`, 304. |

`PlaybackUrls` now requires `thumbnail` and `dvr_thumbnail` (list items carry only those); `hls`, `hls_low_latency`, `dvr` are optional and nullable. `Stream.urls` is required.

## Decisions and notes
- Breaking rename `q` to `search` follows current Console v2 (target the current contract only; no compatibility shim). Apps and wrappers on all platforms were updated.
- URLs of syndicated streams carry `subscriber_project_id` in the query string; it is opaque. Apps use URLs as given.
- `dvr_thumbnail` is a template containing a literal `{timestamp}`, so it is a plain string, not `format: uri`.
- `/player-config` needs an app token bound to a player; otherwise Streamology answers 404 `not_found`, which the proxy passes through. Management reads that expose masked tokens or need `player_read` are excluded.
- Status enums (`status`, `state`) follow the documented vocabulary; a new server value is a contract change.
- SDKs contain no business logic: no defaults, fallbacks, filtering or capability probing. Which names to poll, how to treat `stale`, and the HLS vs low-latency choice belong to the apps.

## Existing mechanisms examined
Proxy allow-lists (Worker `matchRoute`, Go `allowed`), shared conformance cases and fixtures, per-platform wrappers over generated clients, the handwritten Roku client with its drift check (`roku/scripts/check-contract.js`), and `scripts/validate` fixture/contract pairs. All were extended in place; none duplicated.

## Acceptance criteria
- `make validate` passes: contract hash/version, fixtures match schemas (including the new fixtures), no v1 references.
- Both proxies forward the three new routes and reject malformed variants; shared conformance cases pass on both.
- Generated Android, Android TV/Fire TV and iOS clients regenerate without drift; tvOS contract copy is synced.
- Roku client and drift check cover the new routes and schemas.
- Platform builds and tests that cannot run in the author's environment are reported as blocked, not passed.
