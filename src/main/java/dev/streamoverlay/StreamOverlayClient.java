package dev.streamoverlay;

import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.alert.AlertSpecParser;
import dev.streamoverlay.alert.AlertTemplateRepository;
import dev.streamoverlay.alert.ElementFactory;
import dev.streamoverlay.api.RestServer;
import dev.streamoverlay.api.StatusProvider;
import dev.streamoverlay.cache.AssetCache;
import dev.streamoverlay.cache.RemoteAssetDownloader;
import dev.streamoverlay.command.ClientCommandContext;
import dev.streamoverlay.command.ClientCommandQueue;
import dev.streamoverlay.command.ClientExecutor;
import dev.streamoverlay.config.ConfigManager;
import dev.streamoverlay.config.ConfigPaths;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.media.MediaBackend;
import dev.streamoverlay.media.MinecraftMediaBackend;
import dev.streamoverlay.media.image.ImagePipeline;
import dev.streamoverlay.overlay.OverlayManager;
import dev.streamoverlay.render.HudOverlayRenderer;
import dev.streamoverlay.render.MinecraftDebugImageFactory;
import dev.streamoverlay.render.MinecraftImageDecoder;
import dev.streamoverlay.security.AssetPathResolver;
import dev.streamoverlay.security.TokenManager;
import dev.streamoverlay.security.UrlPolicy;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Client entrypoint: builds the object graph and hooks it to the client lifecycle.
 *
 * <p>Everything is constructed here rather than through singletons, so the ownership and
 * threading boundaries described in {@code ARCHITECTURE.md} are visible in one place.
 */
public final class StreamOverlayClient implements ClientModInitializer, StatusProvider {

    private ConfigManager configManager;
    private ClientCommandQueue commandQueue;
    private ClientCommandContext commandContext;
    private AlertManager alertManager;
    private RestServer restServer;
    private MediaBackend backend;
    private AssetCache assetCache;
    private ExecutorService ioExecutor;

    @Override
    public void onInitializeClient() {
        ConfigPaths paths = new ConfigPaths(
                FabricLoader.getInstance().getConfigDir().resolve(StreamOverlay.MOD_ID));
        configManager = new ConfigManager(paths);
        ModConfig config = configManager.loadOrCreate();

        TokenManager tokens = new TokenManager(paths.tokenFile());
        try {
            tokens.loadOrCreate();
        } catch (IOException e) {
            StreamOverlay.LOGGER.error("Could not prepare the API token; the REST API stays off", e);
            return;
        }

        // --- core services (no Minecraft types below this point) ---------------------------
        OverlayManager overlayManager = new OverlayManager();
        alertManager = new AlertManager(overlayManager, config.alerts());

        AlertSpecParser parser = new AlertSpecParser(config.alerts());
        AlertTemplateRepository templates = new AlertTemplateRepository(paths.templatesDir(), parser);
        templates.reload();

        AssetPathResolver assetPaths = new AssetPathResolver(paths.assetsDir());
        UrlPolicy urlPolicy = new UrlPolicy(config.media());
        assetCache = new AssetCache(paths.imageCacheDir(), config.cache());
        RemoteAssetDownloader downloader = new RemoteAssetDownloader(config.media(), urlPolicy);

        ioExecutor = Executors.newFixedThreadPool(
                config.media().maxConcurrentDownloads(), namedDaemonFactory("streamoverlay-io"));

        // --- Minecraft-facing adapters ------------------------------------------------------
        ClientExecutor clientExecutor = task -> Minecraft.getInstance().execute(task);
        MinecraftImageDecoder imageDecoder = new MinecraftImageDecoder();
        backend = new MinecraftMediaBackend(imageDecoder, assetPaths, config.media());

        ImagePipeline imagePipeline = new ImagePipeline(ioExecutor, clientExecutor, assetCache,
                downloader, assetPaths, imageDecoder, config.media());

        ElementFactory elementFactory = new ElementFactory(backend, imagePipeline, urlPolicy, config);

        commandQueue = new ClientCommandQueue(config.alerts().commandQueueCapacity());
        commandContext = new ClientCommandContext(alertManager, elementFactory, config,
                new MinecraftDebugImageFactory());

        HudOverlayRenderer renderer = new HudOverlayRenderer(overlayManager);
        renderer.register();

        // --- lifecycle ----------------------------------------------------------------------
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            long now = System.nanoTime();
            commandQueue.drain(commandContext);
            alertManager.tick(now);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> shutdown());

        restServer = new RestServer(config, tokens, commandQueue, alertManager, templates, parser, this);
        try {
            restServer.start();
        } catch (IOException e) {
            StreamOverlay.LOGGER.error("Could not start the REST API on port {}", config.api().port(), e);
            restServer = null;
        }

        StreamOverlay.LOGGER.info("StreamOverlay {} initialised (backend: {})",
                StreamOverlay.MOD_VERSION, backend.capabilities().name());
    }

    /** Shutdown order follows {@code ARCHITECTURE.md}: stop input, then release, then close. */
    private void shutdown() {
        StreamOverlay.LOGGER.info("Shutting down StreamOverlay");
        if (restServer != null) {
            restServer.stop();
            restServer = null;
        }
        if (commandQueue != null) {
            commandQueue.shutdown();
        }
        if (alertManager != null) {
            alertManager.clear();
        }
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
        }
        if (backend != null) {
            backend.close();
            backend = null;
        }
        if (assetCache != null) {
            assetCache.evict();
        }
    }

    private static ThreadFactory namedDaemonFactory(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    // --- StatusProvider ---------------------------------------------------------------------

    @Override
    public String backendName() {
        return backend == null ? "none" : backend.capabilities().name();
    }

    @Override
    public boolean backendReady() {
        return backend != null;
    }

    @Override
    public int imageCacheEntries() {
        return assetCache == null ? 0 : assetCache.entryCount();
    }

    @Override
    public int commandQueueDepth() {
        return commandQueue == null ? 0 : commandQueue.size();
    }
}
