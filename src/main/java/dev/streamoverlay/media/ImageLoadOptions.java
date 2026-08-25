package dev.streamoverlay.media;

/** Decode-time limits and hints for still or bounded animated images. */
public record ImageLoadOptions(long maxPixels, int maxWidth, int maxHeight,
                               int maxAnimationFrames, long maxAnimationPixels) {
    private static final int DEFAULT_MAX_ANIMATION_FRAMES = 60;
    private static final long DEFAULT_MAX_ANIMATION_PIXELS = 67_108_864L;

    /** Compatibility constructor for still-image callers. */
    public ImageLoadOptions(long maxPixels, int maxWidth, int maxHeight) {
        this(maxPixels, maxWidth, maxHeight, DEFAULT_MAX_ANIMATION_FRAMES,
                DEFAULT_MAX_ANIMATION_PIXELS);
    }

    public static ImageLoadOptions defaults() {
        return new ImageLoadOptions(16_777_216L, 8192, 8192);
    }
}
