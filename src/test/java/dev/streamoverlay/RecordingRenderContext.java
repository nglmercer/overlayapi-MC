package dev.streamoverlay;

import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.overlay.ScreenRect;
import dev.streamoverlay.render.OverlayRenderContext;

import java.util.ArrayList;
import java.util.List;

/** Captures draw calls so ordering and geometry can be asserted without a client. */
final class RecordingRenderContext implements OverlayRenderContext {
    final List<String> drawn = new ArrayList<>();

    @Override
    public int guiWidth() {
        return 640;
    }

    @Override
    public int guiHeight() {
        return 360;
    }

    @Override
    public void fill(ScreenRect rect, int argb) {
        drawn.add("fill");
    }

    @Override
    public void drawImage(ImageHandle image, ScreenRect rect, float opacity) {
        drawn.add("image");
    }
}
