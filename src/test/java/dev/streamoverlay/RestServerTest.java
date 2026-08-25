package dev.streamoverlay;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.alert.AlertSpecParser;
import dev.streamoverlay.alert.AlertTemplateRepository;
import dev.streamoverlay.api.RestServer;
import dev.streamoverlay.api.StatusProvider;
import dev.streamoverlay.command.ClientCommand;
import dev.streamoverlay.command.ClientCommandQueue;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.OverlayManager;
import dev.streamoverlay.security.TokenManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives the real HTTP server over a loopback socket.
 *
 * <p>Nothing here touches Minecraft: the point is to prove the handlers only validate and enqueue,
 * so the command queue is inspected directly instead of being drained.
 */
class RestServerTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private RestServer server;
    private ClientCommandQueue queue;
    private AlertManager alerts;
    private String token;
    private int port;

    @BeforeEach
    void startServer(@TempDir Path root) throws IOException {
        port = freePort();
        ModConfig config = new ModConfig(
                new ModConfig.Api(true, "127.0.0.1", port, true, 4096, 8),
                ModConfig.defaults().alerts(),
                ModConfig.defaults().media(),
                ModConfig.defaults().cache(),
                ModConfig.defaults().audio()).validated();

        TokenManager tokens = new TokenManager(root.resolve("token.txt"));
        token = tokens.loadOrCreate();

        queue = new ClientCommandQueue(4);
        alerts = new AlertManager(new OverlayManager(), config.alerts());

        AlertSpecParser parser = new AlertSpecParser(config.alerts());
        Path templateDir = Files.createDirectories(root.resolve("templates"));
        Files.writeString(templateDir.resolve("new_follower.json"), """
                {"durationMs": 3000, "elements": [
                  {"id": "backdrop", "type": "solid",
                   "layout": {"anchor": "TOP_RIGHT", "x": -20, "y": 20, "width": 200, "height": 60}}
                ]}
                """);
        AlertTemplateRepository templates = new AlertTemplateRepository(templateDir, parser);
        templates.reload();

        server = new RestServer(config, tokens, queue, alerts, templates, parser, new StatusProvider() {
            @Override
            public String backendName() {
                return "minecraft";
            }

            @Override
            public boolean backendReady() {
                return true;
            }

            @Override
            public int imageCacheEntries() {
                return 7;
            }

            @Override
            public int commandQueueDepth() {
                return queue.size();
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    // --- health and status --------------------------------------------------------------------

    @Test
    void healthNeedsNoToken() throws Exception {
        HttpResponse<String> response = get("/v1/health", null);

        assertEquals(200, response.statusCode());
        assertEquals("ok", body(response).get("status").getAsString());
    }

    @Test
    void statusRequiresATokenAndLeaksNoSecrets() throws Exception {
        assertEquals(401, get("/v1/status", null).statusCode());
        assertEquals(401, get("/v1/status", "wrong-token").statusCode());

        HttpResponse<String> response = get("/v1/status", token);
        assertEquals(200, response.statusCode());

        JsonObject status = body(response);
        assertEquals("minecraft", status.get("backend").getAsString());
        assertEquals(7, status.get("imageCacheEntries").getAsInt());
        assertEquals(1, status.get("templates").getAsInt());
        assertFalse(response.body().contains(token), "the token must never appear in a response");
    }

    @Test
    void errorsUseTheCommonEnvelopeAndCarryARequestId() throws Exception {
        HttpResponse<String> response = get("/v1/status", null);
        JsonObject error = body(response).getAsJsonObject("error");

        assertEquals("UNAUTHORIZED", error.get("code").getAsString());
        assertNotNull(error.get("message"));
        assertTrue(error.get("requestId").getAsString().startsWith("req_"));
    }

    @Test
    void noCorsHeadersAreEverSent() throws Exception {
        HttpResponse<String> response = get("/v1/health", null);
        assertTrue(response.headers().firstValue("access-control-allow-origin").isEmpty());
    }

    // --- alerts ---------------------------------------------------------------------------------

    @Test
    void playingATemplateEnqueuesACommandAndReturns202() throws Exception {
        HttpResponse<String> response = post("/v1/alerts/play", token, """
                {"template": "new_follower", "eventId": "evt_1"}
                """);

        assertEquals(202, response.statusCode());
        JsonObject body = body(response);
        assertTrue(body.get("accepted").getAsBoolean());
        assertEquals("evt_1", body.get("eventId").getAsString());
        assertTrue(body.get("alertId").getAsString().startsWith("alert_"));

        assertEquals(1, queue.size(), "the handler must enqueue rather than execute");

        String alertId = body.get("alertId").getAsString();
        assertEquals("QUEUED", alerts.status(alertId).orElseThrow().state().name());
    }

    @Test
    void anUnknownTemplateIs404() throws Exception {
        HttpResponse<String> response = post("/v1/alerts/play", token,
                "{\"template\": \"nope\"}");

        assertEquals(404, response.statusCode());
        assertEquals(0, queue.size());
    }

    @Test
    void aMalformedAlertIsRejectedBeforeReachingTheQueue() throws Exception {
        assertEquals(400, post("/v1/alerts", token, "{\"elements\": []}").statusCode());
        assertEquals(400, post("/v1/alerts", token, "not json").statusCode());
        assertEquals(400, post("/v1/alerts", token, """
                {"elements": [{"id": "a", "type": "image",
                  "source": {"kind": "asset", "path": "x.png"},
                  "layout": {"width": -5, "height": 10}}]}
                """).statusCode());

        assertEquals(0, queue.size());
    }

    @Test
    void anOversizedBodyIs413() throws Exception {
        String huge = "{\"template\": \"" + "a".repeat(8192) + "\"}";
        HttpResponse<String> response = post("/v1/alerts/play", token, huge);

        assertEquals(413, response.statusCode());
        assertEquals("PAYLOAD_TOO_LARGE", body(response).getAsJsonObject("error").get("code").getAsString());
    }

    @Test
    void aSaturatedCommandQueueReturns503() throws Exception {
        ClientCommand noop = ctx -> {
        };
        for (int i = 0; i < 4; i++) {
            assertTrue(queue.offer(noop));
        }

        HttpResponse<String> response = post("/v1/alerts/play", token, "{\"template\": \"new_follower\"}");

        assertEquals(503, response.statusCode());
        assertEquals("UNAVAILABLE", body(response).getAsJsonObject("error").get("code").getAsString());
    }

    @Test
    void theDebugAlertNeedsNoAssetsOrTemplate() throws Exception {
        HttpResponse<String> response = post("/v1/debug/test-alert", token, "");

        assertEquals(202, response.statusCode());
        assertEquals(1, queue.size());
    }

    @Test
    void theDebugImageNeedsNoAssetsAndIsQueuedForTheClientThread() throws Exception {
        HttpResponse<String> response = post("/v1/debug/test-image", token, "");

        assertEquals(202, response.statusCode());
        String alertId = body(response).get("alertId").getAsString();
        assertEquals(1, queue.size());
        assertEquals("QUEUED", alerts.status(alertId).orElseThrow().state().name());
    }

    @Test
    void alertStatusReturnsTheBoundedFailureReason() throws Exception {
        alerts.fail("alert_42", "evt_42", "missing sound\nfrom test");

        HttpResponse<String> response = get("/v1/alerts/alert_42", token);

        assertEquals(200, response.statusCode());
        JsonObject status = body(response);
        assertEquals("FAILED", status.get("state").getAsString());
        assertEquals("missing sound from test", status.get("error").getAsString());
    }

    @Test
    void cancellingEnqueuesAndAcceptsAnUnknownId() throws Exception {
        HttpResponse<String> response = post("/v1/alerts/alert_99/cancel", token, "");

        assertEquals(202, response.statusCode());
        assertTrue(body(response).get("cancelled").getAsBoolean());
        assertEquals(1, queue.size());
    }

    @Test
    void queryingAnUnknownAlertIs404() throws Exception {
        assertEquals(404, get("/v1/alerts/alert_99", token).statusCode());
    }

    @Test
    void wrongMethodsAndUnknownPathsAreRejected() throws Exception {
        assertEquals(405, post("/v1/status", token, "{}").statusCode());
        assertEquals(404, get("/v1/nothing", token).statusCode());
        assertEquals(404, get("/", token).statusCode());
    }

    // --- helpers ---------------------------------------------------------------------------------

    private HttpResponse<String> get(String path, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base() + path)).GET();
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String bearer, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }

    private static JsonObject body(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
