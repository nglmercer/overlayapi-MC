package dev.streamoverlay.render;

import dev.streamoverlay.media.ImageHandle;

import java.util.List;

/**
 * A bounded sequence of Minecraft textures with a client-thread animation clock.
 *
 * <p>Each frame owns its own registered texture. That makes disposal deterministic and avoids
 * updating a texture that another alert might still be drawing. The alert duration controls when
 * the element stops; GIF loop metadata is intentionally not allowed to keep an alert alive.
 */
public final class AnimatedMinecraftImageHandle implements ImageHandle {
    private final List<MinecraftImageHandle> frames;
    private final long[] durationsNanos;
    private final int width;
    private final int height;

    private int frameIndex;
    private boolean clockStarted;
    private long nextFrameNanos;
    private boolean valid = true;

    public AnimatedMinecraftImageHandle(List<MinecraftImageHandle> frames, long[] durationsNanos) {
        if (frames == null || frames.size() < 2) {
            throw new IllegalArgumentException("an animated image needs at least two frames");
        }
        if (durationsNanos == null || durationsNanos.length != frames.size()) {
            throw new IllegalArgumentException("every animation frame needs a duration");
        }
        this.frames = List.copyOf(frames);
        this.durationsNanos = durationsNanos.clone();
        this.width = frames.getFirst().width();
        this.height = frames.getFirst().height();
    }

    public MinecraftImageHandle currentFrame() {
        return frames.get(frameIndex);
    }

    @Override
    public void tick(long nowNanos) {
        if (!valid || frames.size() < 2) {
            return;
        }
        if (!clockStarted) {
            clockStarted = true;
            nextFrameNanos = nowNanos + durationsNanos[frameIndex];
            return;
        }

        int advances = 0;
        while (nowNanos >= nextFrameNanos && advances < frames.size() * 2) {
            frameIndex = (frameIndex + 1) % frames.size();
            nextFrameNanos += durationsNanos[frameIndex];
            advances++;
        }
        if (nowNanos >= nextFrameNanos) {
            // A paused client may jump over many loops; resume from the current frame without an
            // unbounded catch-up loop on the next frame.
            nextFrameNanos = nowNanos + durationsNanos[frameIndex];
        }
    }

    @Override
    public String id() {
        return "animated:" + frames.getFirst().id();
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public boolean isValid() {
        return valid && currentFrame().isValid();
    }

    @Override
    public void close() {
        if (!valid) {
            return;
        }
        valid = false;
        for (MinecraftImageHandle frame : frames) {
            frame.close();
        }
    }
}
