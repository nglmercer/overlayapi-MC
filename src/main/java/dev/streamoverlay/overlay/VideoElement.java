package dev.streamoverlay.overlay;

import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.VideoHandle;
import dev.streamoverlay.render.OverlayRenderContext;

/**
 * A short video clip drawn as a HUD overlay.
 *
 * <p>All decoding lives behind {@link VideoHandle}; this class only maps the backend's reported
 * progress onto the shared overlay lifecycle and draws whatever frame is currently presented.
 */
public final class VideoElement extends AbstractOverlayElement {
    private final OverlayLayout layout;
    private final VideoHandle video;

    private boolean started;

    public VideoElement(String id, int zIndex, float opacity, OverlayLayout layout, VideoHandle video) {
        super(id, zIndex, opacity);
        this.layout = layout;
        this.video = video;
    }

    @Override
    public void tick(long nowNanos) {
        if (state() == OverlayState.NEW) {
            transition(OverlayState.LOADING);
        }
        if (state().isTerminal()) {
            return;
        }

        try {
            video.tick(nowNanos);

            if (video.isFailed()) {
                fail("video backend reported a decode failure");
                return;
            }
            if (state() == OverlayState.LOADING && video.currentFrame() != null) {
                transition(OverlayState.READY);
            }
            if (state() == OverlayState.READY) {
                if (!started) {
                    video.play();
                    started = true;
                }
                transition(OverlayState.PLAYING);
            }
            if (state() == OverlayState.PLAYING && video.isFinished()) {
                transition(OverlayState.FINISHED);
            }
        } catch (RuntimeException e) {
            fail(rootMessage(e));
            video.stop();
        }
    }

    @Override
    public void render(OverlayRenderContext context) {
        ImageHandle frame = video.currentFrame();
        if (frame == null || !frame.isValid()) {
            return;
        }
        ScreenRect rect = LayoutSolver.solve(layout, context.guiWidth(), context.guiHeight());
        context.drawImage(frame, rect, opacity());
    }

    @Override
    public void cancel() {
        super.cancel();
        video.stop();
    }

    @Override
    protected void onClose() {
        // Tears the decoder down immediately; nothing is kept alive for reuse by default.
        video.stop();
        video.close();
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
