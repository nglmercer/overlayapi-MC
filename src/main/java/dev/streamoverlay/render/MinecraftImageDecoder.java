package dev.streamoverlay.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.image.ImageDecoder;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Decodes image bytes with Minecraft's own {@link NativeImage} and uploads them as a texture.
 *
 * <p>This is the cheap path from {@code MEDIA_PIPELINE.md}: no FFmpeg, no extra dependency, and
 * the same decoder the game already uses for its own resources. Must run on the client thread.
 *
 * <p>Dimensions are checked <em>after</em> decoding as well as against the byte limit before it,
 * because a small compressed file can still expand into an enormous surface (a decompression
 * bomb). The texture is only created once the size is known to be acceptable.
 */
public final class MinecraftImageDecoder implements ImageDecoder {
    private static final AtomicLong TEXTURE_SEQUENCE = new AtomicLong();

    @Override
    public ImageHandle decodeAndUpload(byte[] data, String debugName, ImageLoadOptions options)
            throws MediaException {
        NativeImage image;
        try {
            image = NativeImage.read(data);
        } catch (IOException | RuntimeException e) {
            // Covers unsupported formats and anything that merely claims to be an image.
            throw new MediaException("image could not be decoded", e);
        }

        try {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width <= 0 || height <= 0) {
                throw new MediaException("image has no pixels");
            }
            if ((long) width * height > options.maxPixels()) {
                throw new MediaException("image exceeds the configured pixel limit");
            }
            if (width > options.maxWidth() || height > options.maxHeight()) {
                throw new MediaException("image is larger than " + options.maxWidth()
                        + "x" + options.maxHeight());
            }

            Identifier identifier = nextIdentifier();
            // DynamicTexture takes ownership of the NativeImage from here on.
            DynamicTexture texture = new DynamicTexture(() -> debugName, image);
            image = null;
            texture.upload();
            return new MinecraftImageHandle(identifier, texture, width, height);
        } finally {
            if (image != null) {
                // Failed before handing ownership over: release the native buffer now.
                image.close();
            }
        }
    }

    private static Identifier nextIdentifier() {
        String path = "dynamic/overlay_" + TEXTURE_SEQUENCE.incrementAndGet();
        Identifier identifier = Identifier.fromNamespaceAndPath(
                StreamOverlay.MOD_ID, path.toLowerCase(Locale.ROOT));
        return identifier;
    }
}
