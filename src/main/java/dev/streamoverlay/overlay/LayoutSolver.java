package dev.streamoverlay.overlay;

/**
 * The single place where anchor + offset + size becomes screen pixels.
 *
 * <p>Element classes never do coordinate maths themselves; they render into the rectangle this
 * produces. Keeping it in one pure function is also what makes the layout unit testable without
 * a running client.
 */
public final class LayoutSolver {

    private LayoutSolver() {
    }

    /**
     * @param layout     placement description
     * @param guiWidth   current GUI-scaled screen width
     * @param guiHeight  current GUI-scaled screen height
     * @return the rectangle the element should occupy, clamped to at least 1x1
     */
    public static ScreenRect solve(OverlayLayout layout, int guiWidth, int guiHeight) {
        double width = layout.sizeMode() == SizeMode.PERCENT
                ? layout.width() * guiWidth
                : layout.width();
        double height = layout.sizeMode() == SizeMode.PERCENT
                ? layout.height() * guiHeight
                : layout.height();

        int pixelWidth = Math.max(1, (int) Math.round(width));
        int pixelHeight = Math.max(1, (int) Math.round(height));

        // The anchor point on the screen, and the same relative point on the element itself.
        double anchorX = layout.anchor().fractionX() * guiWidth;
        double anchorY = layout.anchor().fractionY() * guiHeight;
        double originX = anchorX - layout.anchor().fractionX() * pixelWidth + layout.x();
        double originY = anchorY - layout.anchor().fractionY() * pixelHeight + layout.y();

        return new ScreenRect(
                (int) Math.round(originX),
                (int) Math.round(originY),
                pixelWidth,
                pixelHeight
        );
    }
}
