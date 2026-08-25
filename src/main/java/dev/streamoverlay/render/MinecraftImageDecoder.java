package dev.streamoverlay.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.image.ImageDecoder;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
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
        if (isGif(data)) {
            return decodeGif(data, debugName, options);
        }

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
            DynamicTexture texture = null;
            try {
                texture = new DynamicTexture(() -> debugName, image);
                image = null;
                MinecraftImageHandle handle = new MinecraftImageHandle(identifier, texture, width, height);
                texture = null;
                return handle;
            } finally {
                if (texture != null) {
                    texture.close();
                }
            }
        } finally {
            if (image != null) {
                // Failed before handing ownership over: release the native buffer now.
                image.close();
            }
        }
    }

    /**
     * Minecraft's NativeImage/STB path returns only one surface. GIF is decoded here with the JDK
     * reader so frame timing and disposal rules are retained before each frame is uploaded through
     * DynamicTexture. APNG/WebP animation is deliberately not guessed at: those formats remain
     * static/unsupported according to the native decoder available on the running client.
     */
    private ImageHandle decodeGif(byte[] data, String debugName, ImageLoadOptions options)
            throws MediaException {
        List<BufferedImage> frames = new ArrayList<>();
        List<Long> durations = new ArrayList<>();
        ImageReader reader = null;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) {
                throw new MediaException("animated image could not be opened");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) {
                throw new MediaException("GIF decoding is unavailable in this Java runtime");
            }
            reader = readers.next();
            reader.setInput(input, false, false);
            int frameCount = reader.getNumImages(true);
            if (frameCount <= 0) {
                throw new MediaException("animated image contains no frames");
            }
            if (frameCount > options.maxAnimationFrames()) {
                throw new MediaException("animated image exceeds the frame limit");
            }

            int canvasWidth = reader.getWidth(0);
            int canvasHeight = reader.getHeight(0);
            if (canvasWidth <= 0 || canvasHeight <= 0
                    || canvasWidth > options.maxWidth() || canvasHeight > options.maxHeight()
                    || (long) canvasWidth * canvasHeight > options.maxPixels()) {
                throw new MediaException("animated image is larger than the configured limits");
            }

            BufferedImage canvas = new BufferedImage(canvasWidth, canvasHeight,
                    BufferedImage.TYPE_INT_ARGB);
            long totalPixels = 0L;
            for (int index = 0; index < frameCount; index++) {
                IIOMetadata metadata = reader.getImageMetadata(index);
                BufferedImage frame = reader.read(index);
                if (frame.getWidth() <= 0 || frame.getHeight() <= 0
                        || frame.getWidth() > options.maxWidth()
                        || frame.getHeight() > options.maxHeight()
                        || (long) frame.getWidth() * frame.getHeight() > options.maxPixels()) {
                    throw new MediaException("animated image frame is larger than the configured limits");
                }
                int left = intAttribute(metadata, "ImageDescriptor", "imageLeftPosition", 0);
                int top = intAttribute(metadata, "ImageDescriptor", "imageTopPosition", 0);
                BufferedImage before = deepCopy(canvas);

                Graphics2D graphics = canvas.createGraphics();
                graphics.setComposite(AlphaComposite.SrcOver);
                graphics.drawImage(frame, left, top, null);
                graphics.dispose();

                BufferedImage snapshot = deepCopy(canvas);
                frames.add(snapshot);
                durations.add(frameDurationNanos(metadata));
                totalPixels += (long) snapshot.getWidth() * snapshot.getHeight();
                if (totalPixels > options.maxAnimationPixels()) {
                    throw new MediaException("animated image exceeds the decoded pixel limit");
                }

                String disposal = stringAttribute(metadata, "GraphicControlExtension",
                        "disposalMethod", "none");
                if ("restoreToBackgroundColor".equals(disposal)) {
                    Graphics2D clear = canvas.createGraphics();
                    clear.setComposite(AlphaComposite.Clear);
                    clear.fillRect(left, top, frame.getWidth(), frame.getHeight());
                    clear.dispose();
                } else if ("restoreToPrevious".equals(disposal)) {
                    canvas = before;
                }
            }
            return uploadFrames(frames, durations, debugName);
        } catch (MediaException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new MediaException("animated image could not be decoded", e);
        } finally {
            if (reader != null) {
                reader.dispose();
            }
        }
    }

    private ImageHandle uploadFrames(List<BufferedImage> frames, List<Long> durations,
                                     String debugName)
            throws MediaException {
        List<MinecraftImageHandle> uploaded = new ArrayList<>(frames.size());
        try {
            for (int index = 0; index < frames.size(); index++) {
                final int frameIndex = index;
                BufferedImage frame = frames.get(index);
                NativeImage image = toNativeImage(frame);
                DynamicTexture texture = null;
                try {
                    texture = new DynamicTexture(() -> debugName + "#frame-" + frameIndex, image);
                    image = null;
                    Identifier identifier = nextIdentifier();
                    uploaded.add(new MinecraftImageHandle(identifier, texture,
                            frame.getWidth(), frame.getHeight()));
                    texture = null;
                } finally {
                    if (image != null) {
                        image.close();
                    }
                    if (texture != null) {
                        texture.close();
                    }
                }
            }
            if (uploaded.size() == 1) {
                return uploaded.getFirst();
            }
            long[] frameDurations = new long[durations.size()];
            for (int index = 0; index < frameDurations.length; index++) {
                frameDurations[index] = durations.get(index);
            }
            return new AnimatedMinecraftImageHandle(uploaded, frameDurations);
        } catch (MediaException | RuntimeException e) {
            for (MinecraftImageHandle handle : uploaded) {
                handle.close();
            }
            if (e instanceof MediaException mediaException) {
                throw mediaException;
            }
            throw new MediaException("animated image could not be uploaded", e);
        }
    }

    private static NativeImage toNativeImage(BufferedImage source) throws MediaException {
        NativeImage image = null;
        try {
            image = new NativeImage(source.getWidth(), source.getHeight(), false);
            for (int y = 0; y < source.getHeight(); y++) {
                for (int x = 0; x < source.getWidth(); x++) {
                    image.setPixel(x, y, source.getRGB(x, y));
                }
            }
            return image;
        } catch (RuntimeException e) {
            if (image != null) {
                image.close();
            }
            throw new MediaException("animated image frame could not be converted", e);
        }
    }

    private static BufferedImage deepCopy(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return copy;
    }

    private static long frameDurationNanos(IIOMetadata metadata) {
        int hundredths = intAttribute(metadata, "GraphicControlExtension", "delayTime", 10);
        // GIF delays of zero are conventionally treated as roughly 100ms by browsers/players.
        return Math.max(1, hundredths) * 10_000_000L;
    }

    private static int intAttribute(IIOMetadata metadata, String nodeName, String attribute,
                                    int fallback) {
        String value = stringAttribute(metadata, nodeName, attribute, null);
        if (value == null) {
            return fallback;
        }
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String stringAttribute(IIOMetadata metadata, String nodeName, String attribute,
                                          String fallback) {
        try {
            IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree("javax_imageio_gif_image_1.0");
            var nodes = root.getElementsByTagName(nodeName);
            if (nodes.getLength() == 0) {
                return fallback;
            }
            String value = nodes.item(0).getAttributes().getNamedItem(attribute) == null
                    ? null
                    : nodes.item(0).getAttributes().getNamedItem(attribute).getNodeValue();
            return value == null ? fallback : value;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean isGif(byte[] data) {
        return data != null && data.length >= 6
                && data[0] == 'G' && data[1] == 'I' && data[2] == 'F'
                && data[3] == '8' && (data[4] == '7' || data[4] == '9') && data[5] == 'a';
    }

    private static Identifier nextIdentifier() {
        String path = "dynamic/overlay_" + TEXTURE_SEQUENCE.incrementAndGet();
        Identifier identifier = Identifier.fromNamespaceAndPath(
                StreamOverlay.MOD_ID, path.toLowerCase(Locale.ROOT));
        return identifier;
    }
}
