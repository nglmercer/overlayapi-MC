package dev.streamoverlay.overlay;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.render.OverlayRenderContext;

import java.util.concurrent.CompletableFuture;

/**
 * A still image or profile picture.
 *
 * <p>The handle arrives as a future produced by the download/decode pipeline. {@link #tick(long)}
 * only ever <em>polls</em> that future, never joins it, so a slow CDN delays the alert instead of
 * the frame.
 */
public final class ImageElement extends AbstractOverlayElement {
    private final OverlayLayout layout;
    private final CompletableFuture<ImageHandle> pending;

    private ImageHandle image;

    public ImageElement(String id, int zIndex, float opacity, OverlayLayout layout,
                        CompletableFuture<ImageHandle> pending) {
        super(id, zIndex, opacity);
        this.layout = layout;
        this.pending = pending;
    }

    @Override
    public void tick(long nowNanos) {
        if (state() == OverlayState.PLAYING && image != null) {
            try {
                image.tick(nowNanos);
            } catch (RuntimeException e) {
                fail(rootMessage(e));
            }
            return;
        }
        if (state() == OverlayState.NEW) {
            transition(OverlayState.LOADING);
        }
        if (state() != OverlayState.LOADING || !pending.isDone()) {
            return;
        }
        try {
            ImageHandle handle = pending.join();
            if (handle == null || !handle.isValid()) {
                throw new IllegalStateException("image handle is not usable");
            }
            image = handle;
            image.tick(nowNanos);
            transition(OverlayState.READY);
            transition(OverlayState.PLAYING);
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.warn("Image element {} failed to load: {}", id(), rootMessage(e));
            fail(rootMessage(e));
        }
    }

    @Override
    public void render(OverlayRenderContext context) {
        if (image == null || !image.isValid()) {
            return;
        }
        ScreenRect rect = LayoutSolver.solve(layout, context.guiWidth(), context.guiHeight());
        context.drawImage(image, rect, opacity());
    }

    @Override
    protected void onClose() {
        if (image != null) {
            image.close();
            image = null;
            return;
        }
        // The load is still in flight. Cancel it, and close the handle anyway if the pipeline
        // completes despite the cancellation — otherwise that texture would leak.
        pending.cancel(true);
        pending.whenComplete((handle, error) -> {
            if (handle != null) {
                handle.close();
            }
        });
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
