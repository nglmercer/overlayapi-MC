# Alerts & Templates

An **alert** is a timed bundle of visual and audio elements. A **template** is a stored alert spec on disk that can be instantiated with variables — the preferred way to drive the overlay from a bot or OBS integration.

## Concepts

| Term | What it is |
|------|------------|
| `AlertRequest` | Validated JSON the HTTP layer produces (`src/main/java/dev/streamoverlay/alert/AlertRequest.java`). |
| `AlertInstance` | A live alert with owned `OverlayElement`s and a duration. |
| `AlertTemplate` | JSON file in `templates/` — same schema as a direct alert, minus `eventId`/`variables`. |
| `ElementSpec` | One element's validated description (`src/main/java/dev/streamoverlay/alert/ElementSpec.java:10`). |
| `SourceSpec` | Where an element's media comes from: `asset`, `remote`, or `variable` (`SourceSpec.java:10`). |

## Lifecycle

Every alert and every element has a deterministic state machine.

### Alert states (`src/main/java/dev/streamoverlay/alert/AlertState.java:4`)

```
QUEUED ──▶ PLAYING ──▶ FINISHED
  │           │
  └─────▶ FAILED
  └─────▶ CANCELLED
```

- `QUEUED` — accepted by the HTTP layer, waiting for a `maxActive` slot (`AlertManager.java:89`).
- `PLAYING` — attached to the HUD, ticking and rendering.
- `FINISHED` — duration elapsed and all elements disposed.
- `FAILED` — build failure, queue rejection, or all elements failed to load.
- `CANCELLED` — explicit `POST /v1/alerts/{id}/cancel`.

Published via `GET /v1/alerts/{id}` and `GET /v1/status` from a `ConcurrentHashMap` so HTTP threads can read without entering the client thread (`AlertManager.java:45`). Terminal entries are capped at 512.

### Element states (`src/main/java/dev/streamoverlay/overlay/OverlayState.java:13`)

```
NEW → LOADING → READY → PLAYING → FINISHED
 │       │        │        │
 └───────┴────────┴────────┴──▶ FAILED / CANCELLED → DISPOSED
```

Every media resource obeys `NEW → LOADING → READY → PLAYING → FINISHED/FAILED → DISPOSED` — enforced by `OverlayState.canTransitionTo()` (`OverlayState.java:34`). `DISPOSED` is terminal; resources are freed on success **and** on failure. Video decoders do not outlive the alert unless explicitly configured for reuse.

`isVisible()` is `READY || PLAYING` — only those states are drawn (`OverlayState.java:44`).

## Alert Spec Schema

Used by `POST /v1/alerts` and by template files. Validated by `AlertSpecParser` (`src/main/java/dev/streamoverlay/alert/AlertSpecParser.java:26`) — every field has a stated type, range, and length; anything unparseable is a `400`.

```json
{
  "eventId": "evt_123",
  "durationMs": 5000,
  "elements": [ /* 1..maxElementsPerAlert */ ]
}
```

| Field | Type | Required | Constraints |
|-------|------|----------|-------------|
| `eventId` | string | no | ≤ 2048 chars. Drives deduplication. `null` → no dedup. |
| `durationMs` | number | no | 1 … `alerts.maxDurationMs` (default 30000). Falls back to `alerts.defaultDurationMs` (5000). Non-finite → `400`. |
| `elements` | array | **yes** | 1 … `maxElementsPerAlert` (default 16). Each element is an object; duplicate `id` → `400`. |

### Element Object

```json
{
  "id": "avatar",
  "type": "image",
  "source": {"kind": "remote", "url": "https://cdn.example.com/a.png"},
  "layout": {"anchor": "TOP_LEFT", "x": 16, "y": 16, "width": 128, "height": 128, "sizeMode": "PIXELS"},
  "zIndex": 10,
  "opacity": 1.0,
  "volume": 1.0,
  "loop": false,
  "color": 4294967295
}
```

| Field | Type | Required | Constraints |
|-------|------|----------|-------------|
| `id` | string | **yes** | 1–64 chars, non-blank, unique within the alert. |
| `type` | string | **yes** | `image` \| `video` \| `audio` \| `solid` (case-insensitive). Unknown → `400` (`ElementType.java:10`). |
| `source` | object | **yes** for non-`solid` | See *Source* below. Absent for `solid`. |
| `layout` | object | **yes** for non-`audio` | See *Layout* below. Absent for `audio` (no placement). |
| `zIndex` | integer | no | −10000 … 10000. Higher draws later (on top). Default `0`. |
| `opacity` | number | no | 0.0–1.0, finite. Default `1.0`. |
| `volume` | number | no | 0.0–1.0, finite. Default `1.0`. Only for `audio`/`video`. |
| `loop` | bool | no | Default `false`. Only for `audio`/`video`. |
| `color` | number (uint32) | no | ARGB as unsigned 32-bit int. Only for `solid`. Default `0xFFFFFFFF`. |

#### Source

```json
{"kind": "asset",    "path": "avatars/alice.png"}
{"kind": "remote",   "url":  "https://cdn.example.com/a.png"}
{"kind": "variable", "name": "avatarUrl"}
```

- `asset` — local file under `config/streamoverlay/assets/`. Resolved through a normalized, symlink-safe root; `..` escapes are rejected (`AssetPathResolver.java`). `file://` is never accepted.
- `remote` — HTTPS (or HTTP if `media.allowRemoteHttp`) URL, validated by `UrlPolicy` (`src/main/java/dev/streamoverlay/security/UrlPolicy.java:63`): scheme, host allow-list, and destination-address checks (including every redirect).
- `variable` — replaced from the `variables` map supplied to `POST /v1/alerts/play`, then re-validated as `asset` or `remote`. Interpolation cannot inject a new scheme or path.

#### Layout

See [Rendering & Layout](rendering-and-layout.md) for the full reference. Short form:

```json
{"anchor":"TOP_LEFT","x":16,"y":16,"width":128,"height":128,"sizeMode":"PIXELS"}
```

- `anchor` — one of nine screen points (default `TOP_LEFT`).
- `x`, `y` — offset from the anchor in GUI pixels, −8192 … 8192.
- `width`, `height` — element size: pixels (1 … 8192) or fraction of screen (0 … 1.0) when `sizeMode` is `PERCENT`.
- `sizeMode` — `PIXELS` (default) or `PERCENT`.

## Templates

Files in `config/streamoverlay/templates/*.json`. Loaded at startup by `AlertTemplateRepository` (`src/main/java/dev/streamoverlay/alert/AlertTemplateRepository.java`).

```json
{
  "id": "donation",
  "durationMs": 6000,
  "elements": [
    {
      "id": "banner",
      "type": "solid",
      "color": -16711936,
      "layout": {"anchor": "TOP_CENTER", "x": 0, "y": 24, "width": 420, "height": 96},
      "zIndex": 5,
      "opacity": 0.9
    }
  ]
}
```

Differences from a direct alert spec:

- `id` — template identifier (defaults to filename when absent).
- No `eventId` — supplied per-play via `POST /v1/alerts/play`.
- `variables` in the play request fill `variable` sources; missing variables are a build failure for that alert (marked `FAILED`, not `500`).

Shipped examples:

| File | What it tests |
|------|---------------|
| `examples/templates/donation.json:1` | Two `solid` rectangles (banner + highlight). No media. |
| `examples/templates/new_follower.json` | Same pattern, different palette. |

Copy them to `templates/` and `POST /v1/alerts/play` to smoke-test without any images or sounds.

### Variables

`POST /v1/alerts/play` accepts:

```json
{
  "template": "donation",
  "eventId": "evt_42",
  "variables": {"avatarUrl": "https://cdn.example.com/a.png"}
}
```

- `variables` is an object of ≤ 32 scalar string entries, each value ≤ 2048 chars (`AlertSpecParser.java:28`).
- A variable that resolves to a URL is run through `UrlPolicy`; one that resolves to a path is run through `AssetPathResolver`.
- Treat all variable values as **untrusted** — they are caller-supplied and validated identically to direct spec values.

## Queue & Deduplication

`AlertManager` (`src/main/java/dev/streamoverlay/alert/AlertManager.java:32`):

- **Active cap** — up to `alerts.maxActive` (default 3) alerts play at once.
- **Queue cap** — up to `alerts.maxQueued` (default 32) wait. Beyond that, `QUEUE_FULL` → `503`. Older alerts are **never** dropped to make room; backpressure is explicit.
- **Promotion** — finished alerts are retired *before* queued ones are promoted, so there is no one-tick gap (`AlertManager.java:98`).
- **Deduplication** — `EventDeduplicator` remembers `eventId` for `duplicateEventRetentionMs` (default 5 min). A duplicate within the window is immediately marked `FAILED` with `"duplicate eventId"` and its resources disposed — it never reaches the queue (`AlertManager.java:77`). `eventId: null` skips dedup.

`cancel` (`AlertManager.java:206`) removes the alert whether it is queued or active and retires it through the same path, so count publishing and `detach()` stay consistent. `clear()` cancels everything on world leave / shutdown (`AlertManager.java:231`).

## Validation — Fail Fast, Fail Closed

The parser is explicit and reflective-free (`AlertSpecParser.java:26`). Every field is typed:

- Strings must be strings, numbers must be finite numbers, booleans must be booleans — type mismatches are `400`, not coerced.
- `MAX_STRING_LENGTH` is 2048 for identifiers and variable values; longer → `400`.
- Layout numbers are checked against `OverlayLayout.MAX_DIMENSION` (8192) and the `PERCENT` 0…1.0 rule.
- IDs are unique within an alert; duplicate → `400`.

Nothing reaches the command queue until it has passed all of this. The HTTP layer maps `ValidationException` to the common error envelope with the parser's message.
