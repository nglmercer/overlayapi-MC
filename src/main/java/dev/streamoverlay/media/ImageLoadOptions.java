package dev.streamoverlay.media;

/** Decode-time limits and hints for a still image. */
public record ImageLoadOptions(long maxPixels, int maxWidth, int maxHeight) {
    public static ImageLoadOptions defaults() {
        return new ImageLoadOptions(16_777_216L, 8192, 8192);
    }
}
