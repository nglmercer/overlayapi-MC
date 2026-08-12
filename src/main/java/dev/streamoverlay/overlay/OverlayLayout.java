package dev.streamoverlay.overlay;

/**
 * Anchor-relative placement of a visual element, expressed in GUI-scaled coordinates.
 *
 * <p>{@code x}/{@code y} are always GUI pixel offsets from the anchor point. {@code width} and
 * {@code height} are interpreted according to {@link SizeMode}: GUI pixels, or a fraction of the
 * screen in the same axis.
 */
public record OverlayLayout(
        Anchor anchor,
        double x,
        double y,
        double width,
        double height,
        SizeMode sizeMode
) {
    /** Upper bound on any single dimension, guarding against absurd REST input. */
    public static final double MAX_DIMENSION = 8192.0;

    public OverlayLayout {
        if (anchor == null) {
            throw new IllegalArgumentException("anchor is required");
        }
        if (sizeMode == null) {
            throw new IllegalArgumentException("sizeMode is required");
        }
        requireFinite(x, "x");
        requireFinite(y, "y");
        requireFinite(width, "width");
        requireFinite(height, "height");
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("width and height must be positive");
        }
        if (sizeMode == SizeMode.PIXELS && (width > MAX_DIMENSION || height > MAX_DIMENSION)) {
            throw new IllegalArgumentException("width and height must not exceed " + MAX_DIMENSION);
        }
        if (sizeMode == SizeMode.PERCENT && (width > 1.0 || height > 1.0)) {
            throw new IllegalArgumentException("percentage size must be within (0, 1]");
        }
        if (Math.abs(x) > MAX_DIMENSION || Math.abs(y) > MAX_DIMENSION) {
            throw new IllegalArgumentException("offsets must not exceed " + MAX_DIMENSION);
        }
    }

    public static OverlayLayout pixels(Anchor anchor, double x, double y, double width, double height) {
        return new OverlayLayout(anchor, x, y, width, height, SizeMode.PIXELS);
    }

    private static void requireFinite(double value, String name) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be a finite number");
        }
    }
}
