# REST API Specification — v1

## Base URL

Default:

```text
http://127.0.0.1:8765/v1
```

The port is configurable.

## Authentication

All endpoints except optionally `/health` require:

```http
Authorization: Bearer <token>
```

Never accept a token in query parameters.

## Content type

```http
Content-Type: application/json
```

## Common error envelope

```json
{
  "error": {
    "code": "INVALID_REQUEST",
    "message": "Human-readable summary",
    "requestId": "req_..."
  }
}
```

Do not expose stack traces over HTTP.

## `GET /v1/health`

Purpose: lightweight liveness.

Example response:

```json
{
  "status": "ok"
}
```

## `GET /v1/status`

Example:

```json
{
  "minecraftVersion": "26.2",
  "modVersion": "0.1.0",
  "apiVersion": "v1",
  "backend": "watermedia",
  "backendReady": true,
  "activeAlerts": 1,
  "queuedAlerts": 0,
  "imageCacheEntries": 42
}
```

Avoid leaking filesystem paths or secrets.

## `POST /v1/alerts/play`

Preferred high-level endpoint.

Request:

```json
{
  "eventId": "evt_123",
  "template": "new_follower",
  "variables": {
    "username": "Alex",
    "avatarUrl": "https://cdn.example/avatar.webp"
  }
}
```

Response:

```json
{
  "accepted": true,
  "eventId": "evt_123",
  "alertId": "alert_456"
}
```

Return `202 Accepted` when queued rather than completed synchronously.

### Idempotency

`eventId` is supplied by the caller and should be deduplicated for a configurable retention window. A repeated `eventId` must not accidentally replay an alert unless an explicit replay option is introduced.

## `POST /v1/alerts`

Low-level alert creation for testing/integration.

Example:

```json
{
  "eventId": "evt_124",
  "durationMs": 5000,
  "elements": [
    {
      "id": "avatar",
      "type": "image",
      "source": {
        "kind": "remote",
        "url": "https://cdn.example/avatar.webp"
      },
      "layout": {
        "anchor": "TOP_RIGHT",
        "x": -24,
        "y": 24,
        "width": 96,
        "height": 96
      },
      "zIndex": 10,
      "opacity": 1.0
    },
    {
      "id": "animation",
      "type": "video",
      "source": {
        "kind": "asset",
        "path": "alerts/follower.webm"
      },
      "layout": {
        "anchor": "TOP_RIGHT",
        "x": -12,
        "y": 12,
        "width": 480,
        "height": 180
      },
      "zIndex": 5,
      "loop": false
    },
    {
      "id": "sound",
      "type": "audio",
      "source": {
        "kind": "asset",
        "path": "alerts/follower.ogg"
      },
      "volume": 0.8
    }
  ]
}
```

`asset.path` is a **logical path relative to a controlled assets directory**, not an arbitrary OS path.

## `POST /v1/alerts/{alertId}/cancel`

Cancels a running or queued alert.

Response:

```json
{
  "cancelled": true,
  "alertId": "alert_456"
}
```

## `GET /v1/alerts/{alertId}`

Example:

```json
{
  "alertId": "alert_456",
  "eventId": "evt_123",
  "state": "PLAYING",
  "startedAt": "2026-08-12T19:15:00Z"
}
```

## Optional debug endpoints

Development builds may expose authenticated test endpoints, for example:

```text
POST /v1/debug/test-alert
POST /v1/debug/cache/clear
```

Do not ship dangerous arbitrary-file or arbitrary-code endpoints.

## Validation limits

At minimum validate:

- maximum JSON body bytes;
- string lengths;
- maximum elements per alert;
- allowed element types;
- width/height ranges;
- opacity `[0, 1]`;
- volume `[0, 1]` by default;
- duration maximum;
- URL scheme/host policy;
- logical asset path normalization;
- queue capacity.

## Threading contract

HTTP handlers may validate and enqueue only. A handler must never call Minecraft render/audio APIs directly.
