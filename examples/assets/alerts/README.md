# Alert assets

The shipped templates are solid-color smoke tests and work without any files in this directory.
Drop your own files here when you are ready to add media, then reference them from a template by
their path relative to this directory, for example `alerts/follower.ogg`.

Rules enforced by the mod:

- paths are logical and slash-separated; `..`, absolute paths, drive letters and symlinks that
  leave this directory are rejected;
- sounds must be Ogg Vorbis (`.ogg`) — the format Minecraft's own sound engine decodes;
- images use Minecraft's native decoder (PNG works everywhere; other static formats depend on the
  platform's stb build); animated GIFs use the bounded JDK GIF reader;
- APNG/WebP animation and video are not enabled by the default backend;
- every file is subject to `media.maxDownloadBytes`, image dimension, and pixel limits.
