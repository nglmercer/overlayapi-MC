package dev.streamoverlay.audio;

import dev.streamoverlay.media.AudioHandle;
import dev.streamoverlay.overlay.AbstractOverlayElement;
import dev.streamoverlay.overlay.OverlayState;
import dev.streamoverlay.render.OverlayRenderContext;

/**
 * A sound attached to an alert.
 *
 * <p>Modelled as an overlay element with no drawing so that a single alert owns one uniform list
 * of children with one lifecycle, one cancel path and one disposal path.
 */
public final class AudioElement extends AbstractOverlayElement {
    private final AudioHandle audio;
    private final float volume;

    private boolean started;

    public AudioElement(String id, AudioHandle audio, float volume) {
        super(id, Integer.MIN_VALUE, 1.0f);
        this.audio = audio;
        this.volume = Math.clamp(volume, 0.0f, 1.0f);
    }

    @Override
    public void tick(long nowNanos) {
        try {
            if (state() == OverlayState.NEW) {
                transition(OverlayState.LOADING);
                transition(OverlayState.READY);
            }
            if (state() == OverlayState.READY && !started) {
                audio.setVolume(volume);
                audio.play();
                started = true;
                transition(OverlayState.PLAYING);
            }
            if (state() == OverlayState.PLAYING && audio.isFinished()) {
                transition(OverlayState.FINISHED);
            }
        } catch (RuntimeException e) {
            fail(rootMessage(e));
            audio.stop();
        }
    }

    @Override
    public void render(OverlayRenderContext context) {
        // Audio draws nothing.
    }

    @Override
    public void cancel() {
        super.cancel();
        audio.stop();
    }

    @Override
    protected void onClose() {
        audio.stop();
        audio.close();
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
