package dev.streamoverlay.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.command.DebugImageFactory;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.ImageElement;
import dev.streamoverlay.overlay.OverlayElement;
import dev.streamoverlay.overlay.OverlayLayout;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minecraft-native implementation of {@code /v1/debug/test-image}.
 *
 * <p>The factory is called only from the client command drain. The REST thread merely enqueues the
 * command, so allocation, texture creation and registration remain on the client/render thread.
 */
public final class MinecraftDebugImageFactory implements DebugImageFactory {
    private static final int SIZE = 64;
    private static final AtomicLong SEQUENCE = new AtomicLong();

    @Override
    public OverlayElement create() {
        NativeImage image = new NativeImage(SIZE, SIZE, false);
        DynamicTexture texture = null;
        try {
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    boolean checker = ((x / 8) + (y / 8)) % 2 == 0;
                    image.setPixel(x, y, checker ? 0xFFFF00FF : 0xFF202020);
                }
            }

            Identifier identifier = Identifier.fromNamespaceAndPath(
                    StreamOverlay.MOD_ID, "dynamic/debug_image_" + SEQUENCE.incrementAndGet());
            texture = new DynamicTexture(() -> "streamoverlay debug image", image);
            image = null;
            ImageHandle handle = null;
            try {
                handle = new MinecraftImageHandle(identifier, texture, SIZE, SIZE);
                texture = null;
                return new ImageElement("debug-image", 0, 1.0f,
                        OverlayLayout.pixels(Anchor.TOP_RIGHT, -20, 20, SIZE, SIZE),
                        CompletableFuture.completedFuture(handle));
            } catch (RuntimeException e) {
                if (handle != null) {
                    handle.close();
                }
                throw e;
            }
        } finally {
            if (image != null) {
                image.close();
            }
            if (texture != null) {
                texture.close();
            }
        }
    }
}
