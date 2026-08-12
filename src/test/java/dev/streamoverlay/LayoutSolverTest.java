package dev.streamoverlay;

import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.LayoutSolver;
import dev.streamoverlay.overlay.OverlayLayout;
import dev.streamoverlay.overlay.ScreenRect;
import dev.streamoverlay.overlay.SizeMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutSolverTest {

    @Test
    void topLeftPlacesTheElementAtTheOffset() {
        ScreenRect rect = LayoutSolver.solve(
                OverlayLayout.pixels(Anchor.TOP_LEFT, 10, 20, 96, 96), 640, 360);

        assertEquals(10, rect.x());
        assertEquals(20, rect.y());
        assertEquals(96, rect.width());
        assertEquals(96, rect.height());
    }

    @Test
    void topRightMeasuresFromTheRightEdgeRegardlessOfWidth() {
        ScreenRect narrow = LayoutSolver.solve(
                OverlayLayout.pixels(Anchor.TOP_RIGHT, -24, 24, 96, 96), 640, 360);
        ScreenRect wide = LayoutSolver.solve(
                OverlayLayout.pixels(Anchor.TOP_RIGHT, -24, 24, 480, 96), 640, 360);

        assertEquals(640 - 24, narrow.right());
        assertEquals(640 - 24, wide.right(), "the right edge must not move when the width changes");
    }

    @Test
    void centerCentresTheElementOnBothAxes() {
        ScreenRect rect = LayoutSolver.solve(
                OverlayLayout.pixels(Anchor.CENTER, 0, 0, 100, 50), 640, 360);

        assertEquals((640 - 100) / 2, rect.x());
        assertEquals((360 - 50) / 2, rect.y());
    }

    @Test
    void bottomRightAnchorsToTheOppositeCorner() {
        ScreenRect rect = LayoutSolver.solve(
                OverlayLayout.pixels(Anchor.BOTTOM_RIGHT, 0, 0, 40, 40), 640, 360);

        assertEquals(640, rect.right());
        assertEquals(360, rect.bottom());
    }

    @Test
    void percentSizeScalesWithTheScreen() {
        OverlayLayout half = new OverlayLayout(Anchor.TOP_LEFT, 0, 0, 0.5, 0.25, SizeMode.PERCENT);

        assertEquals(320, LayoutSolver.solve(half, 640, 360).width());
        assertEquals(90, LayoutSolver.solve(half, 640, 360).height());
        // Same layout, a different GUI scale: the proportion holds.
        assertEquals(960, LayoutSolver.solve(half, 1920, 1080).width());
    }

    @Test
    void resolvedSizeIsNeverZero() {
        OverlayLayout tiny = new OverlayLayout(Anchor.TOP_LEFT, 0, 0, 0.0001, 0.0001, SizeMode.PERCENT);
        ScreenRect rect = LayoutSolver.solve(tiny, 640, 360);

        assertTrue(rect.width() >= 1 && rect.height() >= 1);
    }

    @Test
    void invalidLayoutsAreRejectedAtConstruction() {
        assertThrows(IllegalArgumentException.class,
                () -> OverlayLayout.pixels(Anchor.TOP_LEFT, 0, 0, 0, 100));
        assertThrows(IllegalArgumentException.class,
                () -> OverlayLayout.pixels(Anchor.TOP_LEFT, 0, 0, Double.NaN, 100));
        assertThrows(IllegalArgumentException.class,
                () -> new OverlayLayout(Anchor.TOP_LEFT, 0, 0, 2.0, 0.5, SizeMode.PERCENT));
    }

    @Test
    void anchorParsingIsCaseInsensitiveAndRejectsJunk() {
        assertEquals(Anchor.BOTTOM_CENTER, Anchor.parse("bottom_center"));
        assertThrows(IllegalArgumentException.class, () -> Anchor.parse("MIDDLE"));
    }
}
