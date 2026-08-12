package dev.streamoverlay.media;

/** Per-clip playback options, already clamped against the media configuration. */
public record VideoOptions(boolean loop, float volume, int maxWidth, int maxHeight, boolean muted) {
    public static VideoOptions defaults() {
        return new VideoOptions(false, 1.0f, 1920, 1080, false);
    }
}
