package dev.streamoverlay;

import dev.streamoverlay.cache.AssetCache;
import dev.streamoverlay.cache.RemoteAssetDownloader;
import dev.streamoverlay.command.ClientExecutor;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.MediaSource;
import dev.streamoverlay.media.image.ImageDecoder;
import dev.streamoverlay.media.image.ImagePipeline;
import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.ImageElement;
import dev.streamoverlay.overlay.OverlayLayout;
import dev.streamoverlay.overlay.OverlayState;
import dev.streamoverlay.security.AssetPathResolver;
import dev.streamoverlay.security.UrlPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImagePipelineTest {

    /** Records the bytes it was given and hands back a closable stand-in for a texture. */
    private static final class FakeDecoder implements ImageDecoder {
        final AtomicInteger decodes = new AtomicInteger();
        volatile byte[] lastBytes;
        volatile ImageLoadOptions lastOptions;

        @Override
        public ImageHandle decodeAndUpload(byte[] data, String debugName, ImageLoadOptions options) {
            decodes.incrementAndGet();
            lastBytes = data;
            lastOptions = options;
            return new FakeImageHandle(debugName);
        }
    }

    private static final class FakeImageHandle implements ImageHandle {
        private final String id;
        boolean closed;

        FakeImageHandle(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public int width() {
            return 96;
        }

        @Override
        public int height() {
            return 96;
        }

        @Override
        public boolean isValid() {
            return !closed;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    /** Defers client-thread work so the "still loading" state can be observed. */
    private static final class DeferredClientExecutor implements ClientExecutor {
        final Deque<Runnable> pending = new ArrayDeque<>();

        @Override
        public void execute(Runnable task) {
            pending.add(task);
        }

        void runAll() {
            while (!pending.isEmpty()) {
                pending.poll().run();
            }
        }
    }

    private record Fixture(ImagePipeline pipeline, FakeDecoder decoder,
                           DeferredClientExecutor client, AssetCache cache) {
    }

    private static Fixture fixture(Path root) throws IOException {
        ModConfig config = ModConfig.defaults().validated();
        Files.createDirectories(root.resolve("assets"));
        Files.createDirectories(root.resolve("cache"));

        AssetPathResolver assets = new AssetPathResolver(root.resolve("assets"));
        AssetCache cache = new AssetCache(root.resolve("cache"), config.cache());
        UrlPolicy policy = new UrlPolicy(config.media());
        RemoteAssetDownloader downloader = new RemoteAssetDownloader(config.media(), policy);

        FakeDecoder decoder = new FakeDecoder();
        DeferredClientExecutor client = new DeferredClientExecutor();
        // Same-thread IO executor keeps the test deterministic.
        ImagePipeline pipeline = new ImagePipeline(Runnable::run, client, cache, downloader,
                assets, decoder, config.media());
        return new Fixture(pipeline, decoder, client, cache);
    }

    @Test
    void decodingHappensOnTheClientThreadNotTheIoThread(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);
        Files.write(root.resolve("assets/logo.png"), new byte[]{1, 2, 3});

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("logo.png"));

        assertFalse(future.isDone(), "the upload must wait for the client thread");
        assertEquals(0, fixture.decoder().decodes.get());

        fixture.client().runAll();

        assertTrue(future.isDone());
        assertEquals(1, fixture.decoder().decodes.get());
        assertEquals(96, future.get().width());
        assertEquals(8192, fixture.decoder().lastOptions.maxWidth(),
                "image loading must not reuse the 1920px video width cap");
        assertEquals(8192, fixture.decoder().lastOptions.maxHeight(),
                "image loading must not reuse the 1080px video height cap");
    }

    @Test
    void aMissingAssetFailsTheFutureWithAMediaException(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("nope.png"));
        fixture.client().runAll();

        ExecutionException error = assertThrows(ExecutionException.class, future::get);
        assertInstanceOf(MediaException.class, error.getCause());
    }

    @Test
    void traversalOutsideTheAssetRootIsRefused(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);
        Files.write(root.resolve("secret.bin"), new byte[]{9});

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("../secret.bin"));
        fixture.client().runAll();

        assertThrows(ExecutionException.class, future::get);
    }

    @Test
    void anElementDisposedMidLoadDoesNotLeakTheTexture(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);
        Files.write(root.resolve("assets/logo.png"), new byte[]{1});

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("logo.png"));

        ImageElement element = new ImageElement("avatar", 0, 1.0f,
                OverlayLayout.pixels(Anchor.CENTER, 0, 0, 96, 96), future);
        element.tick(1);
        assertEquals(OverlayState.LOADING, element.state());

        // Disposed while the upload is still queued.
        element.close();
        fixture.client().runAll();

        // The pipeline created a handle after cancellation; it must have closed it again.
        assertTrue(future.isCancelled() || ((FakeImageHandle) future.getNow(null)).closed);
    }

    @Test
    void anElementBecomesVisibleOnceTheImageArrives(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);
        Files.write(root.resolve("assets/logo.png"), new byte[]{1});

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("logo.png"));
        ImageElement element = new ImageElement("avatar", 0, 1.0f,
                OverlayLayout.pixels(Anchor.CENTER, 0, 0, 96, 96), future);

        element.tick(1);
        assertFalse(element.state().isVisible());

        fixture.client().runAll();
        element.tick(2);

        assertEquals(OverlayState.PLAYING, element.state());
        RecordingRenderContext context = new RecordingRenderContext();
        element.render(context);
        assertEquals(1, context.drawn.size());
    }

    @Test
    void aFailedLoadMovesTheElementToFailedInsteadOfThrowing(@TempDir Path root) throws Exception {
        Fixture fixture = fixture(root);

        CompletableFuture<ImageHandle> future =
                fixture.pipeline().load(new MediaSource.Asset("missing.png"));
        ImageElement element = new ImageElement("avatar", 0, 1.0f,
                OverlayLayout.pixels(Anchor.CENTER, 0, 0, 96, 96), future);

        fixture.client().runAll();
        element.tick(1);
        element.tick(2);

        assertEquals(OverlayState.FAILED, element.state());
        RecordingRenderContext context = new RecordingRenderContext();
        element.render(context);
        assertTrue(context.drawn.isEmpty(), "a failed element must draw nothing");
    }
}
