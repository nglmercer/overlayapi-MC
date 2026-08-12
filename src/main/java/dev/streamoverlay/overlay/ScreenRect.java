package dev.streamoverlay.overlay;

/** A resolved, integral rectangle in GUI-scaled coordinates. */
public record ScreenRect(int x, int y, int width, int height) {
    public int right() {
        return x + width;
    }

    public int bottom() {
        return y + height;
    }
}
