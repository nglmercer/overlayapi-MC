package dev.streamoverlay.media;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.audio.MinecraftAudioHandle;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.media.image.ImageDecoder;
import dev.streamoverlay.mixin.SoundEngineAccessor;
import dev.streamoverlay.mixin.SoundManagerAccessor;
import dev.streamoverlay.security.AssetPathResolver;
import dev.streamoverlay.security.PolicyException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.JOrbisAudioStream;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The default backend: Minecraft's own image/GIF decoder and sound engine, no video.
 *
 * <p>This is the zero-dependency baseline described in {@code MEDIA_PIPELINE.md}. It covers
 * profile pictures, static/animated overlays and alert sounds without adding a multimedia library
 * or any native code beyond what the game already ships. Video requires a backend that reports
 * {@link BackendCapabilities#supportsVideo()}.
 */
public final class MinecraftMediaBackend implements MediaBackend {
    private static final AtomicLong SOUND_SEQUENCE = new AtomicLong();

    private final ImageDecoder imageDecoder;
    private final AssetPathResolver assetPaths;
    private final ModConfig.Media config;

    public MinecraftMediaBackend(ImageDecoder imageDecoder, AssetPathResolver assetPaths,
                                 ModConfig.Media config) {
        this.imageDecoder = imageDecoder;
        this.assetPaths = assetPaths;
        this.config = config;
    }

    @Override
    public BackendCapabilities capabilities() {
        return BackendCapabilities.imagesAndSoundWithAnimatedImages("minecraft");
    }

    @Override
    public ImageHandle loadImage(MediaSource source, ImageLoadOptions options) throws MediaException {
        // Still images normally arrive through ImagePipeline, which owns caching and threading.
        // This direct path exists for callers that already hold the bytes.
        if (!(source instanceof MediaSource.Asset asset)) {
            throw new MediaException("this backend loads images from assets only; "
                    + "use the image pipeline for remote sources");
        }
        return imageDecoder.decodeAndUpload(readAsset(asset.logicalPath()), asset.logicalPath(), options);
    }

    @Override
    public VideoHandle createVideo(MediaSource source, VideoOptions options) throws MediaException {
        throw new MediaException("no video backend is configured");
    }

    @Override
    public AudioHandle createAudio(MediaSource source, AudioOptions options) throws MediaException {
        if (!(source instanceof MediaSource.Asset asset)) {
            // Remote audio would mean streaming an untrusted body into the audio decoder; it is
            // deliberately not part of v1.
            throw new MediaException("alert sounds must be local assets");
        }
        String path = asset.logicalPath().toLowerCase(Locale.ROOT);
        if (!path.endsWith(".ogg")) {
            throw new MediaException("alert sounds must be Ogg Vorbis (.ogg) files");
        }

        byte[] data = readAsset(asset.logicalPath());
        Library library = library();
        if (library == null) {
            throw new MediaException("the sound engine is not available");
        }

        SoundBuffer buffer;
        try (JOrbisAudioStream stream = new JOrbisAudioStream(new ByteArrayInputStream(data))) {
            ByteBuffer pcm = stream.readAll();
            buffer = new SoundBuffer(pcm, stream.getFormat());
        } catch (IOException | RuntimeException e) {
            throw new MediaException("sound could not be decoded", e);
        }

        Channel channel = library.acquireChannel(Library.Pool.STATIC);
        if (channel == null) {
            buffer.discardAlBuffer();
            throw new MediaException("no free audio channel");
        }
        String id = "sound_" + SOUND_SEQUENCE.incrementAndGet();
        return new MinecraftAudioHandle(id, library, channel, buffer, options.loop());
    }

    private byte[] readAsset(String logicalPath) throws MediaException {
        try {
            Path file = assetPaths.resolve(logicalPath);
            if (Files.size(file) > config.maxDownloadBytes()) {
                throw new MediaException("asset exceeds the configured size limit");
            }
            return Files.readAllBytes(file);
        } catch (PolicyException e) {
            throw new MediaException(e.getMessage());
        } catch (IOException e) {
            throw new MediaException("asset could not be read", e);
        }
    }

    /** Reaches the OpenAL library the game already owns, via the accessor mixins. */
    private static Library library() {
        try {
            SoundManagerAccessor manager = (SoundManagerAccessor) Minecraft.getInstance().getSoundManager();
            SoundEngineAccessor engine = (SoundEngineAccessor) (Object) manager.streamoverlay$soundEngine();
            return engine.streamoverlay$library();
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.error("Could not reach the sound engine", e);
            return null;
        }
    }

    @Override
    public void close() {
        // Nothing global to release: handles own their own channels and buffers.
    }
}
