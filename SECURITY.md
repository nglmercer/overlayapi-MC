# Security Model

## Threat model

The REST API and remote media URLs are input boundaries. Even if the API is intended for localhost, other local applications and browser-based attacks may attempt to contact localhost services.

## Safe defaults

- bind `127.0.0.1` only;
- bearer authentication required;
- reject missing/invalid token before expensive work;
- CORS disabled or explicit allowlist only;
- no JSONP;
- no arbitrary file paths;
- HTTPS remote media only by default;
- strict request/download/decode limits;
- no code execution endpoints.

## Network binding

Changing bind address away from loopback must be an advanced opt-in setting with a warning.

If LAN access is added, require authentication and preferably explicit allowed CIDRs/addresses. Do not silently expose the API on all interfaces.

## URL policy

Allow only explicit schemes. Default:

```text
https: allowed
http: denied unless configured
file: denied for remote API input
jar: denied
javascript: denied
data: denied by default
ftp: denied
```

Guard against SSRF if remote URLs are permitted. At minimum consider blocking or requiring explicit opt-in for:

- loopback destinations;
- link-local addresses;
- private RFC1918 ranges;
- cloud metadata addresses;
- redirects from public to blocked ranges.

Resolve/revalidate redirects and DNS targets according to the chosen policy.

## Filesystem policy

API requests reference **logical asset paths** under the configured asset root.

Normalize paths and reject traversal:

```text
../
..\\
absolute paths
UNC paths
symlink escapes where relevant
```

## Resource-exhaustion controls

Bound:

- HTTP request bytes;
- JSON nesting if parser supports constraints;
- URL length;
- simultaneous HTTP requests;
- command queue size;
- alert queue size;
- active overlays;
- concurrent video decoders;
- concurrent downloads;
- download bytes;
- decoded image pixels;
- video resolution;
- media duration;
- cache bytes/entries.

## Authentication token

Generate using a cryptographically secure RNG with sufficient entropy. Compare credentials safely and never include the token in:

- logs;
- error messages;
- `/status`;
- crash telemetry.

## Logging

Log security-relevant events without secrets:

- authentication failures (rate-limited);
- rejected URL scheme/host;
- oversized payload/media;
- path traversal attempts;
- queue saturation.

## Dependency and native-code risk

Multimedia backends parse complex untrusted formats and may include native code. Therefore:

- pin versions;
- track upstream security updates;
- prefer remote profile images from expected CDNs/domains when possible;
- allow domain allowlists;
- keep media size/duration constraints tight;
- do not load arbitrary codecs/files merely because FFmpeg can parse them.

## Licensing is not security, but is a release gate

WATERMeDIA v3 currently declares a restrictive license for commercial use. Before distributing/monetizing a build that bundles or depends on it, perform license review. Keep the backend replaceable.
