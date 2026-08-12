package dev.streamoverlay.media;

/** Per-sound options. */
public record AudioOptions(float volume, boolean loop) {
    public static AudioOptions defaults() {
        return new AudioOptions(1.0f, false);
    }
}
