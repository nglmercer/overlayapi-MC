package dev.streamoverlay.overlay;

/**
 * Screen anchor for an overlay element.
 *
 * <p>Each constant carries the fraction of the screen it attaches to. The element is aligned to
 * the matching point of its own bounding box, so {@code TOP_RIGHT} with {@code x = -24} sits 24
 * GUI pixels in from the right edge regardless of the element's width or the current resolution.
 */
public enum Anchor {
    TOP_LEFT(0.0, 0.0),
    TOP_CENTER(0.5, 0.0),
    TOP_RIGHT(1.0, 0.0),
    CENTER_LEFT(0.0, 0.5),
    CENTER(0.5, 0.5),
    CENTER_RIGHT(1.0, 0.5),
    BOTTOM_LEFT(0.0, 1.0),
    BOTTOM_CENTER(0.5, 1.0),
    BOTTOM_RIGHT(1.0, 1.0);

    private final double fractionX;
    private final double fractionY;

    Anchor(double fractionX, double fractionY) {
        this.fractionX = fractionX;
        this.fractionY = fractionY;
    }

    public double fractionX() {
        return fractionX;
    }

    public double fractionY() {
        return fractionY;
    }

    /** Case-insensitive lookup for REST/template input. */
    public static Anchor parse(String value) {
        if (value == null) {
            return TOP_LEFT;
        }
        for (Anchor anchor : values()) {
            if (anchor.name().equalsIgnoreCase(value.trim())) {
                return anchor;
            }
        }
        throw new IllegalArgumentException("unknown anchor: " + value);
    }
}
