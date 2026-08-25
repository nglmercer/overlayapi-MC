package dev.streamoverlay.api;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.alert.AlertRequest;
import dev.streamoverlay.alert.AlertSpecParser;
import dev.streamoverlay.alert.AlertStatus;
import dev.streamoverlay.alert.AlertTemplate;
import dev.streamoverlay.alert.AlertTemplateRepository;
import dev.streamoverlay.alert.ElementSpec;
import dev.streamoverlay.alert.ElementType;
import dev.streamoverlay.command.CancelAlertCommand;
import dev.streamoverlay.command.ClientCommandQueue;
import dev.streamoverlay.command.DebugImageCommand;
import dev.streamoverlay.command.PlayAlertCommand;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.OverlayLayout;
import dev.streamoverlay.security.TokenManager;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The localhost control surface.
 *
 * <p>Handlers do four things and nothing else: authenticate, parse, validate, enqueue. No handler
 * ever touches Minecraft, GPU or audio state — that all happens later on the client thread when
 * the command queue is drained.
 */
public final class RestServer implements StatusProvider {
    private static final String PREFIX = "/v1";

    private final ModConfig config;
    private final TokenManager tokens;
    private final ClientCommandQueue commands;
    private final AlertManager alerts;
    private final AlertTemplateRepository templates;
    private final AlertSpecParser parser;
    private final StatusProvider status;

    private final AtomicLong authFailures = new AtomicLong();
    private final SecureRandom requestIds = new SecureRandom();

    private HttpServer server;
    private ExecutorService executor;

    public RestServer(ModConfig config,
                      TokenManager tokens,
                      ClientCommandQueue commands,
                      AlertManager alerts,
                      AlertTemplateRepository templates,
                      AlertSpecParser parser,
                      StatusProvider status) {
        this.config = config;
        this.tokens = tokens;
        this.commands = commands;
        this.alerts = alerts;
        this.templates = templates;
        this.parser = parser;
        this.status = status;
    }

    public void start() throws IOException {
        ModConfig.Api api = config.api();
        if (!api.enabled()) {
            StreamOverlay.LOGGER.info("REST API is disabled by configuration");
            return;
        }
        if (!api.isLoopbackOnly()) {
            StreamOverlay.LOGGER.warn("REST API is bound to {} rather than loopback. "
                    + "Anything that can reach this address can drive your overlay.", api.bind());
        }

        // A small fixed pool bounds how many requests can be in flight at once; the work each one
        // does is trivial, so queueing beyond this is a sign of abuse rather than load.
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "streamoverlay-http");
            thread.setDaemon(true);
            return thread;
        };
        executor = Executors.newFixedThreadPool(4, factory);

        server = HttpServer.create(new InetSocketAddress(api.bind(), api.port()), api.backlog());
        server.setExecutor(executor);
        server.createContext("/", this::dispatch);
        server.start();

        StreamOverlay.LOGGER.info("REST API listening on http://{}:{}{}", api.bind(), api.port(), PREFIX);
    }

    /** Stops accepting requests first, then lets in-flight ones finish briefly. */
    public void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    // --- routing ---------------------------------------------------------------------------

    private void dispatch(HttpExchange exchange) throws IOException {
        String requestId = "req_" + HexFormat.of().formatHex(randomBytes());
        try {
            route(exchange, requestId);
        } catch (ApiException e) {
            JsonCodec.writeError(exchange, e.error(), requestId);
        } catch (RuntimeException e) {
            // Never leak an exception message or stack trace to the caller.
            StreamOverlay.LOGGER.error("Unhandled error for request {}", requestId, e);
            JsonCodec.writeError(exchange, ApiError.internal(), requestId);
        } finally {
            exchange.close();
        }
    }

    private void route(HttpExchange exchange, String requestId) throws IOException, ApiException {
        String path = exchange.getRequestURI().getPath();
        if (!path.startsWith(PREFIX)) {
            throw new ApiException(ApiError.notFound("Unknown endpoint"));
        }
        String route = path.substring(PREFIX.length());

        // Health is the one endpoint that may skip authentication, so a supervisor can poll it.
        if (route.equals("/health")) {
            requireMethod(exchange, "GET");
            JsonObject body = new JsonObject();
            body.addProperty("status", "ok");
            JsonCodec.writeJson(exchange, 200, body);
            return;
        }

        authenticate(exchange);

        switch (route) {
            case "/status" -> {
                requireMethod(exchange, "GET");
                JsonCodec.writeJson(exchange, 200, statusBody());
            }
            case "/alerts/play" -> {
                requireMethod(exchange, "POST");
                handlePlay(exchange, requestId);
            }
            case "/alerts" -> {
                requireMethod(exchange, "POST");
                handleCreate(exchange, requestId);
            }
            case "/debug/test-alert" -> {
                requireMethod(exchange, "POST");
                handleTestAlert(exchange, requestId);
            }
            case "/debug/test-image" -> {
                requireMethod(exchange, "POST");
                handleTestImage(exchange, requestId);
            }
            default -> routeAlertById(exchange, route);
        }
    }

    private void routeAlertById(HttpExchange exchange, String route) throws IOException, ApiException {
        if (!route.startsWith("/alerts/")) {
            throw new ApiException(ApiError.notFound("Unknown endpoint"));
        }
        String remainder = route.substring("/alerts/".length());

        if (remainder.endsWith("/cancel")) {
            requireMethod(exchange, "POST");
            String alertId = remainder.substring(0, remainder.length() - "/cancel".length());
            requireAlertId(alertId);
            commands.offer(new CancelAlertCommand(alertId));

            JsonObject body = new JsonObject();
            body.addProperty("cancelled", true);
            body.addProperty("alertId", alertId);
            JsonCodec.writeJson(exchange, 202, body);
            return;
        }

        requireMethod(exchange, "GET");
        requireAlertId(remainder);
        Optional<AlertStatus> found = alerts.status(remainder);
        if (found.isEmpty()) {
            throw new ApiException(ApiError.notFound("Unknown alert"));
        }
        AlertStatus alert = found.get();

        JsonObject body = new JsonObject();
        body.addProperty("alertId", alert.alertId());
        body.addProperty("eventId", alert.eventId());
        body.addProperty("state", alert.state().name());
        body.addProperty("startedAt", alert.startedAt() == null ? null : alert.startedAt().toString());
        body.addProperty("error", alert.error());
        JsonCodec.writeJson(exchange, 200, body);
    }

    // --- handlers --------------------------------------------------------------------------

    private void handlePlay(HttpExchange exchange, String requestId) throws IOException, ApiException {
        JsonObject root = JsonCodec.readObject(exchange, config.api().maxRequestBytes());
        AlertSpecParser.PlayRequest request;
        try {
            request = parser.parsePlayRequest(root);
        } catch (AlertSpecParser.ValidationException e) {
            throw new ApiException(ApiError.badRequest(e.getMessage()));
        }

        AlertTemplate template = templates.find(request.template())
                .orElseThrow(() -> new ApiException(ApiError.notFound("Unknown template")));

        AlertRequest alert = new AlertRequest(request.eventId(), template.id(), template.durationMs(),
                template.elements(), request.variables());
        accept(exchange, requestId, alert, request.eventId());
    }

    private void handleCreate(HttpExchange exchange, String requestId) throws IOException, ApiException {
        JsonObject root = JsonCodec.readObject(exchange, config.api().maxRequestBytes());
        AlertRequest alert;
        try {
            alert = parser.parseAlertRequest(root);
        } catch (AlertSpecParser.ValidationException e) {
            throw new ApiException(ApiError.badRequest(e.getMessage()));
        }
        accept(exchange, requestId, alert, alert.eventId());
    }

    /**
     * Assigns the alert id and enqueues the command.
     *
     * <p>Returns 202 rather than 200: nothing has played yet, and the caller should poll
     * {@code GET /v1/alerts/{alertId}} if it cares about the outcome.
     */
    private void accept(HttpExchange exchange, String requestId, AlertRequest alert, String eventId)
            throws IOException, ApiException {
        String alertId = AlertManager.nextAlertId();
        if (!commands.offer(new PlayAlertCommand(alertId, alert))) {
            StreamOverlay.LOGGER.warn("Command queue saturated; rejecting request {}", requestId);
            throw new ApiException(ApiError.unavailable("The overlay is busy; retry shortly"));
        }
        alerts.registerPending(alertId, eventId);
        JsonObject body = new JsonObject();
        body.addProperty("accepted", true);
        body.addProperty("eventId", eventId);
        body.addProperty("alertId", alertId);
        JsonCodec.writeJson(exchange, 202, body);
    }

    /** Enqueues a Minecraft-native texture diagnostic; all GPU work happens in its command. */
    private void handleTestImage(HttpExchange exchange, String requestId)
            throws IOException, ApiException {
        String alertId = AlertManager.nextAlertId();
        if (!commands.offer(new DebugImageCommand(alertId, 3000L))) {
            StreamOverlay.LOGGER.warn("Command queue saturated; rejecting request {}", requestId);
            throw new ApiException(ApiError.unavailable("The overlay is busy; retry shortly"));
        }
        alerts.registerPending(alertId, null);
        JsonObject body = new JsonObject();
        body.addProperty("accepted", true);
        body.addProperty("eventId", (String) null);
        body.addProperty("alertId", alertId);
        JsonCodec.writeJson(exchange, 202, body);
    }

    /**
     * Shows a plain coloured rectangle for a few seconds.
     *
     * <p>Needs no assets, no network and no media backend, so it isolates "is the API reaching the
     * HUD at all?" from any media problem. Deliberately the only debug endpoint: it cannot read a
     * file or reach a URL.
     */
    private void handleTestAlert(HttpExchange exchange, String requestId) throws IOException, ApiException {
        ElementSpec rectangle = new ElementSpec(
                "debug",
                ElementType.SOLID,
                null,
                OverlayLayout.pixels(Anchor.TOP_RIGHT, -20, 20, 240, 80),
                0,
                1.0f,
                1.0f,
                false,
                0xC0FF00FF);

        AlertRequest alert = new AlertRequest(null, "debug", 3000L, List.of(rectangle), Map.of());
        accept(exchange, requestId, alert, null);
    }

    private JsonObject statusBody() {
        JsonObject body = new JsonObject();
        body.addProperty("minecraftVersion", "26.2");
        body.addProperty("modVersion", StreamOverlay.MOD_VERSION);
        body.addProperty("apiVersion", StreamOverlay.API_VERSION);
        body.addProperty("backend", status.backendName());
        body.addProperty("backendReady", status.backendReady());
        body.addProperty("activeAlerts", alerts.publishedActiveCount());
        body.addProperty("queuedAlerts", alerts.publishedQueuedCount());
        body.addProperty("queuedCommands", status.commandQueueDepth());
        body.addProperty("imageCacheEntries", status.imageCacheEntries());
        body.addProperty("templates", templates.size());
        return body;
    }

    // --- cross-cutting ---------------------------------------------------------------------

    private void authenticate(HttpExchange exchange) throws ApiException {
        if (!config.api().authRequired()) {
            return;
        }
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        String presented = null;
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            presented = header.substring(7).trim();
        }
        if (!tokens.matches(presented)) {
            long failures = authFailures.incrementAndGet();
            // Rate-limited logging: a scanner hitting the port should not fill the log file.
            if (failures <= 5 || failures % 100 == 0) {
                StreamOverlay.LOGGER.warn("Rejected an unauthenticated API request (total: {})", failures);
            }
            throw new ApiException(ApiError.unauthorized());
        }
    }

    private static void requireMethod(HttpExchange exchange, String expected) throws ApiException {
        if (!expected.equals(exchange.getRequestMethod())) {
            throw new ApiException(ApiError.methodNotAllowed());
        }
    }

    private static void requireAlertId(String alertId) throws ApiException {
        if (alertId.isBlank() || alertId.length() > 64 || alertId.indexOf('/') >= 0) {
            throw new ApiException(ApiError.badRequest("Malformed alert id"));
        }
    }

    private byte[] randomBytes() {
        byte[] bytes = new byte[8];
        requestIds.nextBytes(bytes);
        return bytes;
    }

    // --- StatusProvider passthrough for callers that only hold the server -------------------

    @Override
    public String backendName() {
        return status.backendName();
    }

    @Override
    public boolean backendReady() {
        return status.backendReady();
    }

    @Override
    public int imageCacheEntries() {
        return status.imageCacheEntries();
    }

    @Override
    public int commandQueueDepth() {
        return status.commandQueueDepth();
    }

    /** Exposed for diagnostics and tests. */
    public Map<String, Long> counters() {
        return Map.of("authFailures", authFailures.get(),
                "rejectedCommands", commands.rejectedCount());
    }
}
