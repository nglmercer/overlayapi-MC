package dev.streamoverlay.render;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.ImageHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * A texture registered with Minecraft's {@code TextureManager} and addressable by {@link Identifier}.
 *
 * <p>Ownership is explicit: the handle registers the texture on construction and releases it in
 * {@link #close()}. Nothing relies on garbage collection to free GPU memory.
 */
public final class MinecraftImageHandle implements ImageHandle {
    private final Identifier identifier;
    private final DynamicTexture texture;
    private final int width;
    private final int height;

    private boolean valid = true;

    public MinecraftImageHandle(Identifier identifier, DynamicTexture texture, int width, int height) {
        this.identifier = identifier;
        this.texture = texture;
        this.width = width;
        this.height = height;
        Minecraft.getInstance().getTextureManager().register(identifier, texture);
    }

    public Identifier identifier() {
        return identifier;
    }

    @Override
    public String id() {
        return identifier.toString();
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
        return valid;
    }

    @Override
    public void close() {
        if (!valid) {
            return;
        }
        valid = false;
        try {
            // release() closes the underlying texture as well as unregistering it.
            Minecraft.getInstance().getTextureManager().release(identifier);
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.warn("Failed to release texture {}", identifier, e);
            // Keep the lifecycle deterministic even if a client shutdown races the manager.
            try {
                texture.close();
            } catch (RuntimeException closeError) {
                StreamOverlay.LOGGER.warn("Failed to close texture {} after unregister failure",
                        identifier, closeError);
            }
        }
    }
}
