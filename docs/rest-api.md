# REST API

Local control surface for the overlay. Binds to `127.0.0.1:8765` by default (`src/main/java/dev/streamoverlay/api/RestServer.java:76`). Every handler does only **authenticate → parse → validate → enqueue** — no handler ever touches Minecraft, GPU, or audio state (`RestServer.java:39`). All mutations are marshalled to the client/render thread via `ClientCommandQueue`.

Base path: `/v1`. Thread pool: fixed 4 daemon threads (`RestServer.java:94`).

## Authentication

All endpoints except `GET /v1/health` require a bearer token when `api.authRequired` is `true` (the default).

```
Authorization: Bearer <token>
```

- Token lives in `.minecraft/config/streamoverlay/token.txt`, generated with `SecureRandom` and written owner-only where the filesystem supports it.
- It is **never logged**, never returned by `/v1/status`, and **never accepted as a query parameter** (`RestServer.java:319`).
- Deleting `token.txt` rotates it on next start (old integrations break).
- Failed auth is rate-limited in logs (first 5 + every 100th) (`RestServer.java:330`).
- Auth cannot be disabled off-loopback — `ModConfig.Api.validated():38` forces it on.

```bash
export STREAM_OVERLAY_TOKEN=$(cat ~/.minecraft/config/streamoverlay/token.txt)
```

### Without bearer auth (`authRequired: false`)

Only possible on loopback (`127.0.0.1` / `::1` / `localhost`) — off-loopback forces `authRequired: true` closed (`src/main/java/dev/streamoverlay/config/ModConfig.java:38`, `src/main/java/dev/streamoverlay/api/RestServer.java:319`).

```jsonc
// .minecraft/config/streamoverlay/config.json
{
  "api": {
    "bind": "127.0.0.1",
    "port": 8765,
    "authRequired": false
  }
}
```

Then omit `Authorization` entirely — no header, no `?token=` query (query tokens are never accepted, `RestServer.java:319`). `GET /v1/health` never needs auth regardless of this setting.

```bash
# health — always without auth
curl -i http://127.0.0.1:8765/v1/health
# 200 {"status":"ok"}

# status — without bearer when authRequired:false
curl -i http://127.0.0.1:8765/v1/status

# template play — without bearer
curl -i -X POST http://127.0.0.1:8765/v1/alerts/play \
  -H "Content-Type: application/json" \
  -d '{"template":"donation","eventId":"evt_noauth_1","variables":{}}'

# direct alert — without bearer
curl -i -X POST http://127.0.0.1:8765/v1/alerts \
  -H "Content-Type: application/json" \
  -d '{"durationMs":4000,"elements":[{"id":"hello","type":"solid","color":4278190335,"layout":{"anchor":"CENTER","x":0,"y":0,"width":320,"height":80}}]}'

# poll / cancel / debug — same, just no Authorization header
curl -i http://127.0.0.1:8765/v1/alerts/alert_1
curl -i -X POST http://127.0.0.1:8765/v1/alerts/alert_1/cancel
curl -i -X POST http://127.0.0.1:8765/v1/debug/test-alert
curl -i -X POST http://127.0.0.1:8765/v1/debug/test-image
```

> Keep `authRequired: false` only for local dev on loopback. Never bind off-loopback without auth — anything that can reach the port can drive your overlay (`RestServer.java:82`).

## Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| `GET` | `/v1/health` | no | Liveness probe. No I/O, no auth. |
| `GET` | `/v1/status` | yes | Active/queued counts, backend caps. |
| `POST` | `/v1/alerts/play` | yes | Submit via **named template** + variables. |
| `POST` | `/v1/alerts` | yes | Submit a **direct alert spec**. |
| `GET` | `/v1/alerts/{id}` | yes | Status of a specific alert. |
| `POST` | `/v1/alerts/{id}/cancel` | yes | Cancel a queued or playing alert. |
| `POST` | `/v1/debug/test-alert` | yes | Solid-color smoke test (no I/O). |
| `POST` | `/v1/debug/test-image` | yes | Minecraft-native 64×64 texture smoke test. |

Unknown paths under `/v1` → `404`. Wrong method → `405`.

### Common Error Envelope

Every error is JSON with a bounded, single-line message. Stack traces are never leaked (`RestServer.java:124`):

```json
{
  "error": "bad_request",
  "message": "alert must contain at least one element",
  "requestId": "req_a3f9..."
}
```

| `error` | HTTP | Meaning |
|---------|------|---------|
| `bad_request` | 400 | Validation failed (parser message). |
| `unauthorized` | 401 | Missing/invalid bearer token. |
| `not_found` | 404 | Unknown endpoint, template, or alert id. |
| `method_not_allowed` | 405 | Wrong HTTP method. |
| `unavailable` | 503 | Command queue saturated or alert queue full. |
| `internal` | 500 | Unhandled exception (logged server-side, generic message to caller). |

`alertId` values are validated: non-blank, ≤ 64 chars, no `/` (`RestServer.java:344`).

---

### `GET /v1/health`

```bash
curl http://127.0.0.1:8765/v1/health
# 200 {"status":"ok"}
```

No auth, no side effects. Use for supervisor polling.

### `GET /v1/status`

```bash
curl -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/status
```

```json
{
  "minecraftVersion": "26.2",
  "modVersion": "0.1.0",
  "apiVersion": "1",
  "backend": "minecraft",
  "backendReady": true,
  "activeAlerts": 1,
  "queuedAlerts": 4,
  "queuedCommands": 2,
  "imageCacheEntries": 12,
  "templates": 2
}
```

`backend` is the `MediaBackend` name (`MinecraftMediaBackend` by default, `WaterMediaBackend` when present). `backendReady` reflects `BackendCapabilities`.

### `POST /v1/alerts/play` — Template Playback

Renders a stored template with optional variable substitution (`src/main/java/dev/streamoverlay/alert/AlertSpecParser.java:62`).

**Request:**

```json
{
  "template": "donation",
  "eventId": "evt_123",
  "variables": {
    "avatarUrl": "https://cdn.example.com/avatars/alice.png",
    "soundUrl": "https://cdn.example.com/sfx/ding.ogg"
  }
}
```

| Field | Required | Constraints |
|-------|----------|-------------|
| `template` | yes | Non-blank string, must match a file in `templates/`. Unknown → `404`. |
| `eventId` | no | String ≤ 2048 chars. Used for deduplication (see [Alerts](alerts-and-templates.md)). |
| `variables` | no | Object of ≤ 32 scalar string entries, each value ≤ 2048 chars. Non-scalar → `400`. |

Variable resolution: a `{"kind":"variable","name":"avatarUrl"}` source in the template is replaced by the variable's value, then re-classified as a remote URL or asset path and validated again — interpolation can never smuggle an arbitrary file or scheme (`src/main/java/dev/streamoverlay/alert/SourceSpec.java:13`).

**Response:** `202 Accepted`

```json
{"accepted": true, "eventId": "evt_123", "alertId": "alert_42"}
```

Nothing has played yet. Poll `GET /v1/alerts/{alertId}` for `QUEUED → PLAYING → FINISHED/FAILED`.

### `POST /v1/alerts` — Direct Alert Spec

Submit a full alert without a template (`AlertSpecParser.java:45`).

```json
{
  "eventId": "evt_124",
  "durationMs": 5000,
  "elements": [
    {
      "id": "avatar",
      "type": "image",
      "source": {"kind": "remote", "url": "https://cdn.example.com/avatars/bob.png"},
      "layout": {"anchor": "TOP_LEFT", "x": 16, "y": 16, "width": 128, "height": 128},
      "zIndex": 10,
      "opacity": 1.0
    },
    {
      "id": "ding",
      "type": "audio",
      "source": {"kind": "remote", "url": "https://cdn.example.com/sfx/ding.ogg"},
      "volume": 0.8
    },
    {
      "id": "banner",
      "type": "solid",
      "color": 4278190335,
      "layout": {"anchor": "CENTER", "x": 0, "y": 0, "width": 320, "height": 64},
      "zIndex": 5
    }
  ]
}
```

See [Alerts & Templates](alerts-and-templates.md) for the full element schema, anchors, and validation limits. Response is the same `202` envelope as `/alerts/play`. Accepted alerts are `QUEUED` until a playback slot frees (`AlertManager.java:98`).

Queue full → `503 {"error":"unavailable","message":"alert queue is full"}`. Duplicate `eventId` within the retention window → accepted but immediately marked `FAILED` with `"duplicate eventId"` and the element resources are disposed (`AlertManager.java:79`).

### `GET /v1/alerts/{id}`

```bash
curl -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/alerts/alert_42
```

```json
{
  "alertId": "alert_42",
  "eventId": "evt_123",
  "state": "PLAYING",
  "startedAt": "2026-08-27T14:03:11.123Z",
  "error": null
}
```

`state` is one of `QUEUED`, `PLAYING`, `FINISHED`, `CANCELLED`, `FAILED` (`src/main/java/dev/streamoverlay/alert/AlertState.java:4`). `error` is a bounded single line (≤ 512 chars, newlines collapsed) or `null`; present only when `FAILED`. Unknown id → `404`.

The status map is `ConcurrentHashMap` and published both from the HTTP thread (pending registration) and the client thread (lifecycle updates) (`AlertManager.java:45`). The map is trimmed to 512 terminal entries; beyond that, terminal statuses are evicted to bound memory (`AlertManager.java:170`).

### `POST /v1/alerts/{id}/cancel`

```bash
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/alerts/alert_42/cancel
# 202 {"cancelled":true,"alertId":"alert_42"}
```

Cancels whether the alert is queued or playing. Queued alerts are removed from the queue; active ones are cancelled and their elements disposed (`AlertManager.java:206`). Dispatched as a `CancelAlertCommand` through the queue so cancellation is also marshalled to the client thread (`RestServer.java:186`).

### `POST /v1/debug/test-alert`

```bash
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-alert
# 202 {"accepted":true,"alertId":"alert_43"}
```

Draws a `0xC0FF00FF` magenta rectangle at `TOP_RIGHT (-20, 20) 240×80` for 3 seconds (`RestServer.java:287`). Touches no files, no network, no media backend — it isolates "is the API reaching the HUD?" from any media problem. Uses a plain `SOLID` element so failures here are not media failures.

### `POST /v1/debug/test-image`

```bash
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-image
# 202 {"accepted":true,"alertId":"alert_44"}
```

Generates a 64×64 checkerboard in memory and goes through Minecraft texture registration → upload → textured blit (`MinecraftDebugImageFactory`). No file or URL involved; it validates the GPU path without I/O. If `test-alert` passed but this fails, the problem is the texture pipeline.

Both debug endpoints return an `alertId` and are `QUEUED` exactly like normal alerts.

## Threading Guarantee

```
HTTP thread (4 workers)          Client / Render thread
─────────────────────            ──────────────────────
authenticate
parse JSON
validate (AlertSpecParser,
 UrlPolicy, AssetPathResolver)
offer(ClientCommand) ──────────▶ drain queue
                                 build elements / resolve sources
                                 OverlayManager.attach()
                                 render() per frame
                                 dispose on FINISHED/FAILED
```

`RestServer` never touches `OverlayManager`, `MediaBackend`, or any Blaze3D state. The 202 response means *validated and enqueued*, not *rendered*.

## cURL Cookbook

```bash
# Poll until finished
for id in alert_42; do
  while true; do
    s=$(curl -s -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
      http://127.0.0.1:8765/v1/alerts/$id | jq -r .state)
    echo "$s"; [[ "$s" == FINISHED || "$s" == FAILED ]] && break
    sleep 0.2
  done
done

# Template with an avatar + sound
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"template":"new_follower","variables":{"avatarUrl":"https://cdn.example.com/a.png"}}' \
  http://127.0.0.1:8765/v1/alerts/play

# Cancel everything queued (example: iterate /v1/status, then cancel each)
curl -s -H "Authorization: Bearer $TOKEN" http://127.0.0.1:8765/v1/status | jq .
```
