package dev.streamoverlay.media.image;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.cache.AssetCache;
import dev.streamoverlay.cache.RemoteAssetDownloader;
import dev.streamoverlay.command.ClientExecutor;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.MediaSource;
import dev.streamoverlay.security.AssetPathResolver;
import dev.streamoverlay.security.PolicyException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;

/**
 * The cheap path for still images: fetch bytes off-thread, upload on the client thread.
 *
 * <p>Deliberately does not run through the video backend — an avatar PNG should never spin up a
 * decoder. The disk cache means a repeated avatar URL costs one decode and no network at all.
 *
 * <p>GPU textures are intentionally <em>not</em> shared between elements. Sharing would need
 * reference counting across an asynchronous lifecycle, and the resulting use-after-free risk is a
 * far worse trade than re-uploading a 96x96 avatar. The expensive part — the download — is what
 * the cache removes.
 */
public final class ImagePipeline {
    private final Executor ioExecutor;
    private final ClientExecutor clientExecutor;
    private final AssetCache cache;
    private final RemoteAssetDownloader downloader;
    private final AssetPathResolver assetPaths;
    private final ImageDecoder decoder;
    private final ModConfig.Media mediaConfig;
    private final Semaphore downloadPermits;

    public ImagePipeline(Executor ioExecutor,
                         ClientExecutor clientExecutor,
                         AssetCache cache,
                         RemoteAssetDownloader downloader,
                         AssetPathResolver assetPaths,
                         ImageDecoder decoder,
                         ModConfig.Media mediaConfig) {
        this.ioExecutor = ioExecutor;
        this.clientExecutor = clientExecutor;
        this.cache = cache;
        this.downloader = downloader;
        this.assetPaths = assetPaths;
        this.decoder = decoder;
        this.mediaConfig = mediaConfig;
        this.downloadPermits = new Semaphore(mediaConfig.maxConcurrentDownloads());
    }

    /**
     * Starts loading an image.
     *
     * @return a future completed on the client thread with a ready-to-draw handle, or completed
     *         exceptionally with a {@link MediaException}
     */
    public CompletableFuture<ImageHandle> load(MediaSource source) {
        ImageLoadOptions options = new ImageLoadOptions(
                mediaConfig.maxImagePixels(),
                mediaConfig.maxVideoWidth(),
                mediaConfig.maxVideoHeight());

        return CompletableFuture
                .supplyAsync(() -> fetchBytes(source), ioExecutor)
                .thenCompose(bytes -> uploadOnClientThread(bytes, source, options));
    }

    /** Runs on the IO executor. Never touches Minecraft state. */
    private byte[] fetchBytes(MediaSource source) {
        try {
            return switch (source) {
                case MediaSource.Asset asset -> readAsset(asset);
                case MediaSource.Remote remote -> fetchRemote(remote);
            };
        } catch (MediaException e) {
            throw new java.util.concurrent.CompletionException(e);
        }
    }

    private byte[] readAsset(MediaSource.Asset asset) throws MediaException {
        try {
            Path path = assetPaths.resolve(asset.logicalPath());
            long size = Files.size(path);
            if (size > mediaConfig.maxDownloadBytes()) {
                throw new MediaException("asset exceeds the configured size limit");
            }
            return Files.readAllBytes(path);
        } catch (PolicyException e) {
            throw new MediaException(e.getMessage());
        } catch (IOException e) {
            throw new MediaException("asset could not be read", e);
        }
    }

    private byte[] fetchRemote(MediaSource.Remote remote) throws MediaException {
        Optional<byte[]> cached = cache.get(remote.cacheKey());
        if (cached.isPresent()) {
            return cached.get();
        }
        // Bounding concurrency here, rather than by executor size, keeps slow hosts from
        // occupying every IO thread and starving local asset reads.
        boolean acquired;
        try {
            acquired = downloadPermits.tryAcquire(mediaConfig.connectTimeoutMs(),
                    java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MediaException("download was interrupted");
        }
        if (!acquired) {
            throw new MediaException("too many concurrent downloads");
        }
        try {
            byte[] data = downloader.download(remote.url());
            cache.put(remote.cacheKey(), data);
            return data;
        } catch (RemoteAssetDownloader.DownloadException e) {
            throw new MediaException(e.getMessage(), e);
        } finally {
            downloadPermits.release();
        }
    }

    /** Hops to the client thread, because texture creation and upload belong to it. */
    private CompletableFuture<ImageHandle> uploadOnClientThread(byte[] data, MediaSource source,
                                                                ImageLoadOptions options) {
        CompletableFuture<ImageHandle> result = new CompletableFuture<>();
        clientExecutor.execute(() -> {
            if (result.isCancelled()) {
                return;
            }
            try {
                ImageHandle handle = decoder.decodeAndUpload(data, source.cacheKey(), options);
                if (!result.complete(handle)) {
                    // The element was disposed while we were queued; do not leak the texture.
                    handle.close();
                }
            } catch (MediaException | RuntimeException e) {
                StreamOverlay.LOGGER.debug("Image decode failed for {}", source.cacheKey(), e);
                result.completeExceptionally(e);
            }
        });
        return result;
    }
}
