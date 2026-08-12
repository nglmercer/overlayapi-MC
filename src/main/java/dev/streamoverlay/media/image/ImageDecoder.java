package dev.streamoverlay.media.image;

import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaException;

/**
 * Decodes compressed image bytes and uploads them to the GPU.
 *
 * <p>Implementations are Minecraft-specific and must only be invoked on the client thread. The
 * interface exists so the download/cache pipeline above it stays testable and renderer-agnostic.
 */
public interface ImageDecoder {

    /**
     * @param data      compressed image bytes, already size-checked
     * @param debugName a short identifier used for the texture name in logs and debug dumps
     * @throws MediaException if the format is unsupported or the decoded size exceeds the limits
     */
    ImageHandle decodeAndUpload(byte[] data, String debugName, ImageLoadOptions options)
            throws MediaException;
}
