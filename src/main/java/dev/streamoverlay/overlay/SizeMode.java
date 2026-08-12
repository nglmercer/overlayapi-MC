package dev.streamoverlay.overlay;

/** How {@link OverlayLayout} width/height values are interpreted. */
public enum SizeMode {
    /** GUI-scaled pixels. */
    PIXELS,
    /** A fraction in (0, 1] of the screen size on the same axis. */
    PERCENT;

    public static SizeMode parse(String value) {
        if (value == null || value.isBlank()) {
            return PIXELS;
        }
        for (SizeMode mode : values()) {
            if (mode.name().equalsIgnoreCase(value.trim())) {
                return mode;
            }
        }
        throw new IllegalArgumentException("unknown sizeMode: " + value);
    }
}
