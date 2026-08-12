# Configuration

## Location

Recommended root:

```text
.minecraft/config/streamoverlay/
```

Example:

```text
streamoverlay/
  config.json
  token.txt
  templates/
    new_follower.json
    donation.json
  assets/
    alerts/
      follower.webm
      follower.ogg
  cache/
    images/
```

Do not permit REST callers to escape these controlled directories.

## Example `config.json`

```json
{
  "api": {
    "enabled": true,
    "bind": "127.0.0.1",
    "port": 8765,
    "authRequired": true,
    "maxRequestBytes": 65536
  },
  "alerts": {
    "maxQueued": 32,
    "maxActive": 3,
    "defaultDurationMs": 5000,
    "maxDurationMs": 30000,
    "duplicateEventRetentionMs": 300000
  },
  "media": {
    "allowRemoteHttps": true,
    "allowRemoteHttp": false,
    "maxDownloadBytes": 20971520,
    "maxImagePixels": 16777216,
    "maxVideoWidth": 1920,
    "maxVideoHeight": 1080,
    "maxConcurrentDownloads": 4,
    "maxConcurrentVideos": 2
  },
  "cache": {
    "enabled": true,
    "maxDiskBytes": 268435456,
    "maxEntries": 1000,
    "maxAgeDays": 30
  },
  "audio": {
    "masterVolume": 1.0
  }
}
```

Values are starting points, not immutable requirements. Validate bounds when loading.

## Token management

- Generate a cryptographically random token on first run.
- Store separately from general config if practical.
- Do not print it to normal logs.
- Provide an explicit UI/action to regenerate it.
- Document that regeneration invalidates existing integrations.

## Templates

Template example:

```json
{
  "id": "new_follower",
  "durationMs": 5000,
  "elements": [
    {
      "id": "background",
      "type": "video",
      "source": { "kind": "asset", "path": "alerts/follower.webm" },
      "layout": {
        "anchor": "TOP_RIGHT",
        "x": -20,
        "y": 20,
        "width": 480,
        "height": 180
      },
      "zIndex": 0
    },
    {
      "id": "avatar",
      "type": "image",
      "source": { "kind": "variable", "name": "avatarUrl" },
      "layout": {
        "anchor": "TOP_RIGHT",
        "x": -400,
        "y": 55,
        "width": 96,
        "height": 96
      },
      "zIndex": 10
    },
    {
      "id": "sound",
      "type": "audio",
      "source": { "kind": "asset", "path": "alerts/follower.ogg" },
      "volume": 0.8
    }
  ]
}
```

Template variable interpolation must be typed/controlled. Do not perform arbitrary string templating into filesystem paths, code, or shell commands.

## Configuration reload

Prefer an explicit reload operation that:

1. parses into a new immutable configuration;
2. validates all fields;
3. atomically swaps configuration if valid;
4. leaves the old valid configuration active on failure.
