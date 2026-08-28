# Security

StreamOverlay exposes a local API that can drive pixels and audio on screen. The threat model is therefore **local attacker, malicious remote media, and confused integration** — not a public web service — but the same discipline applies.

## Principles

1. **Treat all URLs and REST payloads as untrusted** (`AGENTS.md:11`).
2. **No arbitrary code, file, or shell access** — no JS, no `file://`, no shell commands (`AGENTS.md:12`).
3. **Fail closed** — security-sensitive config defaults to the safe value; bad input is rejected, not coerced.
4. **Least privilege** — REST threads never touch Minecraft/GPU state; bearer tokens are never logged.

## Attack Surface

| Surface | Mitigation |
|---------|------------|
| REST API (`127.0.0.1:8765`) | Bearer token, rate-limited auth-failure logging, bounded request size, fixed 4-thread pool. |
| `source.url` (remote media) | `UrlPolicy`: scheme allow-list, host allow-list, SSRF destination-address check on every hop, byte/pixel/dimension caps. |
| `source.path` (local asset) | `AssetPathResolver`: normalized, symlink-safe root; `..` escapes rejected. No `file://`. |
| `variables` interpolation | Re-validated after substitution as URL or path — cannot inject a new scheme or traverse the filesystem. |
| Templates on disk | `AlertTemplateRepository` parses through the same `AlertSpecParser` as the API. |
| Cache on disk | Keys are `SHA-256(url)` — never a caller-controlled filename (`AssetCache.java:132`). |

## Authentication

`src/main/java/dev/streamoverlay/security/TokenManager.java`, `src/main/java/dev/streamoverlay/api/RestServer.java:319`.

- Token is 32 random bytes from `SecureRandom`, hex-encoded, written to `token.txt` with owner-only permissions where the filesystem supports it.
- Required for every endpoint except `GET /v1/health` when `api.authRequired: true` (the default).
- **Fail-closed:** `authRequired` is forced to `true` whenever `bind` is not loopback (`127.0.0.1`, `::1`, `localhost`) — `src/main/java/dev/streamoverlay/config/ModConfig.java:38`. Binding off loopback without auth is not possible.
- Token is **never logged**, never returned by `GET /v1/status`, never accepted as a query parameter (query params end up in logs and browser history; `RestServer.authenticate():319` only reads the `Authorization` header).
- `Authorization` header parsing is `case-insensitive` for `Bearer ` and trims the value — `RestServer.java:324`.
- Auth failures increment `authFailures`; logging is rate-limited (first 5 + every 100th) so a scanner cannot fill the log file (`RestServer.java:330`).
- Deleting `token.txt` rotates the token on next start — old value is rejected.

```
Authorization: Bearer <hex-token>
```

Rotate:

```bash
rm ~/.minecraft/config/streamoverlay/token.txt
# restart the game
cat ~/.minecraft/config/streamoverlay/token.txt
```

## URL Policy (SSRF Protection)

`src/main/java/dev/streamoverlay/security/UrlPolicy.java:18` — applied to **every** remote URL and **every** redirect target.

```
caller URL ──► syntax check ──► scheme check ──► host allow-list ──► DNS ──► address check
redirect   ──► (same checks again)
```

| Rule | Detail |
|------|--------|
| Max length | 2048 chars (`UrlPolicy.MAX_URL_LENGTH:20`) — longer → `400`. |
| Allowed schemes | `https` (if `allowRemoteHttps`) and `http` (only if `allowRemoteHttp: true`). Everything else — `file:`, `jar:`, `data:`, `javascript:`, `ftp:` — is rejected (`UrlPolicy.java:68`). |
| HTTPS-only default | `allowRemoteHttp: false` → `http://` → `"http media is disabled; use https"`. |
| Host allow-list | When `media.allowedHosts` is non-empty, the normalized host must match an entry exactly or as a subdomain when the entry is written `.example.com` (`UrlPolicy.java:100`). |
| DNS + address check | When `allowPrivateNetworks: false` (default), every A/AAAA record for the host is resolved and checked (`UrlPolicy.java:118`). **One** private address is enough to reject the URL. Redirects are re-checked — a public host cannot launder a private destination. |

Blocked address classes (`UrlPolicy.isBlockedAddress():140`):

- Loopback (`127.0.0.0/8`, `::1`)
- Link-local (`169.254.0.0/16`, `fe80::/10`) — covers the `169.254.169.254` cloud metadata endpoint
- Site-local / RFC1918 (`10/8`, `172.16/12`, `192.168/16`)
- Carrier-grade NAT `100.64.0.0/10`
- IETF `192.0.0.0/24`
- Unique local `fc00::/7` (not covered by `isSiteLocalAddress()`)
- `0.0.0.0` / `::` (wildcard), multicast

For a local dev HTTP server, explicitly opt in:

```json
{"media": {"allowRemoteHttp": true, "allowPrivateNetworks": true}}
```

For normal operation, leave both `false` and use `asset` sources or public HTTPS.

## Filesystem Safety

`src/main/java/dev/streamoverlay/security/AssetPathResolver.java`.

- All `asset` paths are resolved against `config/streamoverlay/assets/` — the **only** readable root.
- Resolution normalizes, follows symlinks, and asserts the final path is still inside the root; `..` or a symlink that escapes → `PolicyException` → `400`.
- `cache/images/` keys are `SHA-256(url)` hex — caller input never becomes a filename (`AssetCache.java:132`).
- No `file://` URLs are accepted — `UrlPolicy` rejects the scheme before path resolution is even attempted.

Rules that are never relaxed:

- No arbitrary JavaScript / HTML / CSS execution.
- No arbitrary file paths.
- No shell commands.
- No unrestricted `file://` access.

## Input Validation

`src/main/java/dev/streamoverlay/alert/AlertSpecParser.java:26` — reflective-free, explicit parsing:

- Strings must be strings; numbers must be finite numbers; booleans must be booleans. Type mismatches → `400`.
- `MAX_STRING_LENGTH` is 2048 for IDs and variable values.
- `MAX_VARIABLES` is 32.
- `maxElementsPerAlert` (default 16) is enforced before any work is enqueued.
- `layout` numbers are checked against `OverlayLayout.MAX_DIMENSION` (8192) and the `PERCENT` 0…1.0 rule.
- Duplicate element `id` within an alert → `400`.
- `requestId` (`req_<hex>`) is random per request (`SecureRandom`) and included in error envelopes for correlation without leaking internals.

Request body size is capped by `api.maxRequestBytes` (default 64 KiB) before JSON parsing (`RestServer.java:215`).

## Threading & State

| Invariant | Enforcement |
|-----------|-------------|
| REST threads never mutate rendering state | `RestServer` only does authenticate → parse → validate → `commands.offer()` (`RestServer.java:39`). |
| GPU / Minecraft mutations on the client/render thread only | `ClientCommand.execute()` + `OverlayManager.attach/detach` + `MinecraftImageHandle` upload are all drained on the client thread (`command/ClientCommandQueue.java`, `alert/AlertManager.java:122`). |
| No blocking work on the render thread | Network and decode run off the render thread; `RestServer`'s pool is 4 threads, never the render thread. |
| Deterministic resource lifecycle | `OverlayState` transitions are enumerated (`canTransitionTo()`) — out-of-order backend reports cannot leave an inconsistent state. `DISPOSED` always frees resources. |

## Logging

- Bearer tokens are **never** written to logs (`AGENTS.md:26`). `StatusProvider` and `RestServer.statusBody()` never include the token.
- Auth-failure logging is rate-limited.
- `error` fields in `GET /v1/alerts/{id}` are single-line, ≤ 512 chars (`AlertManager.safeError():177`) — no stack traces to the caller (`RestServer.java:124`).

## Checklist for Integrators

- [ ] Keep `bind` at `127.0.0.1`. If you must bind elsewhere, put a reverse proxy in front and keep the token secret.
- [ ] Use `https://` for remote media; avoid `allowRemoteHttp` outside a local dev server.
- [ ] Restrict `media.allowedHosts` to the CDN(s) you actually use (e.g. `["cdn.example.com", ".twitchcdn.net"]`).
- [ ] Prefer `asset` sources for overlays you control — no network, no SSRF, no timeout.
- [ ] Rotate `token.txt` if it was ever exposed and restart the game.
- [ ] Treat every `variables` value as untrusted — the mod re-validates it, but your upstream should too.
