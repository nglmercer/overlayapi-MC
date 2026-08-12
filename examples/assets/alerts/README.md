# Alert assets

Drop your own files here, then reference them from a template by their path relative to this
directory, for example `alerts/follower.ogg`.

Rules enforced by the mod:

- paths are logical and slash-separated; `..`, absolute paths, drive letters and symlinks that
  leave this directory are rejected;
- sounds must be Ogg Vorbis (`.ogg`) — the format Minecraft's own sound engine decodes;
- images use Minecraft's native decoder (PNG works everywhere; other formats depend on the
  platform's stb build);
- every file is subject to `media.maxDownloadBytes` and `media.maxImagePixels`.
