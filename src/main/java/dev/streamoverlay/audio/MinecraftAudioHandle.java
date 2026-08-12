package dev.streamoverlay.audio;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.AudioHandle;

/**
 * A one-shot sound played on a channel borrowed from the game's own OpenAL library.
 *
 * <p>The channel is released and the buffer discarded as soon as playback ends or the alert is
 * cancelled, so a long stream never accumulates idle channels.
 */
public final class MinecraftAudioHandle implements AudioHandle {
    private final String id;
    private final Library library;
    private final Channel channel;
    private final SoundBuffer buffer;
    private final boolean loop;

    private boolean started;
    private boolean released;

    public MinecraftAudioHandle(String id, Library library, Channel channel, SoundBuffer buffer,
                                boolean loop) {
        this.id = id;
        this.library = library;
        this.channel = channel;
        this.buffer = buffer;
        this.loop = loop;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public void play() {
        if (started || released) {
            return;
        }
        started = true;
        // Relative + no attenuation: an alert should sound the same wherever the player stands.
        channel.setRelative(true);
        channel.disableAttenuation();
        channel.setLooping(loop);
        channel.attachStaticBuffer(buffer);
        channel.play();
    }

    @Override
    public void stop() {
        if (released) {
            return;
        }
        try {
            channel.stop();
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.debug("Failed to stop audio channel for {}", id, e);
        }
    }

    @Override
    public void setVolume(float volume) {
        if (!released) {
            channel.setVolume(Math.clamp(volume, 0.0f, 1.0f));
        }
    }

    @Override
    public boolean isFinished() {
        if (released) {
            return true;
        }
        // A looping sound only ends when something stops it.
        return started && !loop && channel.stopped();
    }

    @Override
    public void close() {
        if (released) {
            return;
        }
        released = true;
        try {
            channel.stop();
            library.releaseChannel(channel);
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.warn("Failed to release audio channel for {}", id, e);
        } finally {
            buffer.discardAlBuffer();
        }
    }
}
