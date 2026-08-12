# Integration Examples

These examples define expected API usage; exact token/port values come from local configuration.

## Health

```bash
curl http://127.0.0.1:8765/v1/health
```

## Status

```bash
curl \
  -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/status
```

## Play follower template

```bash
curl \
  -X POST \
  -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  -H "Content-Type: application/json" \
  http://127.0.0.1:8765/v1/alerts/play \
  -d '{
    "eventId": "follow-20260812-0001",
    "template": "new_follower",
    "variables": {
      "username": "Alex",
      "avatarUrl": "https://cdn.example/avatar.webp"
    }
  }'
```

## Direct test alert

```bash
curl \
  -X POST \
  -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  -H "Content-Type: application/json" \
  http://127.0.0.1:8765/v1/alerts \
  -d '{
    "eventId": "manual-test-1",
    "durationMs": 4000,
    "elements": [
      {
        "id": "avatar",
        "type": "image",
        "source": {
          "kind": "remote",
          "url": "https://cdn.example/avatar.png"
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
        "id": "sound",
        "type": "audio",
        "source": {
          "kind": "asset",
          "path": "alerts/follower.ogg"
        },
        "volume": 0.8
      }
    ]
  }'
```

## Companion-app integration pattern

The external application should own Twitch/YouTube/Kick/event-provider authentication. It converts provider-specific events to the mod's stable API:

```text
Twitch/YouTube/etc
      |
companion integration
      |
normalizes event
      |
POST localhost:8765/v1/alerts/play
      |
Minecraft overlay mod
```

Do not embed provider OAuth or scraping into the Minecraft mod for v1.
