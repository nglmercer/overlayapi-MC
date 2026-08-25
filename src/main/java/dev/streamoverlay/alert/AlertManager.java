package dev.streamoverlay.alert;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.OverlayElement;
import dev.streamoverlay.overlay.OverlayManager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Playback policy and ownership for alerts.
 *
 * <p>Playback collections are confined to the client thread: playback methods are called either
 * from {@link dev.streamoverlay.command.ClientCommand#execute} or from the client tick. The
 * immutable status map is concurrent because HTTP handlers publish the pending ID and read it
 * without entering the client state.
 *
 * <p>Policy: up to {@code maxActive} alerts play at once, further alerts wait in a bounded queue,
 * and once the queue is full new alerts are rejected rather than dropping older ones — a
 * backpressure signal the caller can see is better than silently losing an alert.
 */
public final class AlertManager {
    private static final AtomicLong ALERT_SEQUENCE = new AtomicLong();
    private static final int MAX_PUBLISHED_STATUSES = 512;

    private final OverlayManager overlayManager;
    private final ModConfig.Alerts config;
    private final EventDeduplicator deduplicator;

    private final List<AlertInstance> active = new ArrayList<>();
    private final Deque<AlertInstance> queued = new ArrayDeque<>();
    private final Map<String, AlertInstance> byId = new HashMap<>();

    // Published for HTTP readers; the maps above stay client-thread-only.
    private final Map<String, AlertStatus> statuses = new ConcurrentHashMap<>();
    private volatile int publishedActive;
    private volatile int publishedQueued;

    public AlertManager(OverlayManager overlayManager, ModConfig.Alerts config) {
        this.overlayManager = overlayManager;
        this.config = config;
        this.deduplicator = new EventDeduplicator(config.duplicateEventRetentionMs());
    }

    /** Why a submission was refused, so the HTTP layer can pick an accurate status code. */
    public enum SubmitResult {
        ACCEPTED,
        DUPLICATE_EVENT,
        QUEUE_FULL
    }

    public record Submission(SubmitResult result, String alertId) {
    }

    public static String nextAlertId() {
        return "alert_" + ALERT_SEQUENCE.incrementAndGet();
    }

    /**
     * Registers a built alert for playback.
     *
     * <p>On any refusal the instance is disposed here, because the caller has already created its
     * elements and nobody else owns them.
     */
    public Submission submit(AlertInstance instance, long nowMs) {
        if (!deduplicator.tryAccept(instance.eventId(), nowMs)) {
            StreamOverlay.LOGGER.info("Ignoring duplicate eventId {}", instance.eventId());
            instance.dispose();
            publishFailure(instance.alertId(), instance.eventId(), "duplicate eventId");
            return new Submission(SubmitResult.DUPLICATE_EVENT, instance.alertId());
        }
        if (queued.size() >= config.maxQueued()) {
            StreamOverlay.LOGGER.warn("Alert queue is full ({}); rejecting alert {}",
                    config.maxQueued(), instance.alertId());
            instance.dispose();
            publishFailure(instance.alertId(), instance.eventId(), "alert queue is full");
            return new Submission(SubmitResult.QUEUE_FULL, instance.alertId());
        }
        queued.addLast(instance);
        byId.put(instance.alertId(), instance);
        publish(instance);
        return new Submission(SubmitResult.ACCEPTED, instance.alertId());
    }

    /**
     * Advances playback. Called once per client tick.
     *
     * <p>Finished alerts are retired before the queue is promoted, so a waiting alert starts on
     * the same tick the previous one ends rather than after a one-tick gap.
     */
    public void tick(long nowNanos) {
        Iterator<AlertInstance> iterator = active.iterator();
        while (iterator.hasNext()) {
            AlertInstance instance = iterator.next();
            AlertState before = instance.state();
            String errorBefore = instance.failureReason();
            instance.tick(nowNanos);
            if (instance.state() != before
                    || !Objects.equals(errorBefore, instance.failureReason())) {
                publish(instance);
            }
            if (instance.state().isTerminal()) {
                iterator.remove();
                retire(instance);
            }
        }

        promoteQueued(nowNanos);
        publishCounts();
    }

    private void promoteQueued(long nowNanos) {
        while (active.size() < config.maxActive() && !queued.isEmpty()) {
            AlertInstance instance = queued.pollFirst();
            instance.start(nowNanos);
            active.add(instance);
            overlayManager.attach(instance);
            publish(instance);
        }
    }

    private void retire(AlertInstance instance) {
        overlayManager.detach(instance);
        if (instance.allElementsFailed()) {
            StreamOverlay.LOGGER.warn("Every element of alert {} failed", instance.alertId());
        }
        instance.dispose();
        byId.remove(instance.alertId());
        publish(instance);
        publishCounts();
    }

    private void publish(AlertInstance instance) {
        statuses.put(instance.alertId(), AlertStatus.of(instance));
        trimStatuses();
    }

    /**
     * Publishes the ID as queued before its command is drained. This closes the race where a fast
     * HTTP client polls immediately after receiving 202, while preserving any later client-thread
     * status that may already have been published.
     */
    public void registerPending(String alertId, String eventId) {
        statuses.computeIfAbsent(alertId,
                ignored -> new AlertStatus(alertId, eventId, AlertState.QUEUED, null, null));
        trimStatuses();
    }

    /** Publishes a build or command failure for an ID that was accepted by the HTTP layer. */
    public void fail(String alertId, String eventId, String error) {
        publishFailure(alertId, eventId, error);
    }

    private void publishFailure(String alertId, String eventId, String error) {
        statuses.put(alertId, new AlertStatus(alertId, eventId, AlertState.FAILED, null,
                safeError(error)));
        trimStatuses();
    }

    private void trimStatuses() {
        // Keep the status map from growing without bound over a long stream.
        if (statuses.size() > MAX_PUBLISHED_STATUSES) {
            statuses.entrySet().removeIf(entry -> entry.getValue().state().isTerminal());
        }
    }

    private static String safeError(String error) {
        if (error == null || error.isBlank()) {
            return "alert failed";
        }
        String singleLine = error.replaceAll("[\\r\\n\\t]+", " ").trim();
        return singleLine.length() <= 512 ? singleLine : singleLine.substring(0, 512);
    }

    private void publishCounts() {
        publishedActive = active.size();
        publishedQueued = queued.size();
    }

    /** Thread-safe read for {@code GET /v1/alerts/{alertId}}. */
    public Optional<AlertStatus> status(String alertId) {
        return Optional.ofNullable(statuses.get(alertId));
    }

    /** Thread-safe read for {@code GET /v1/status}. */
    public int publishedActiveCount() {
        return publishedActive;
    }

    /** Thread-safe read for {@code GET /v1/status}. */
    public int publishedQueuedCount() {
        return publishedQueued;
    }

    /** @return true if an alert with this id existed and was cancelled */
    public boolean cancel(String alertId) {
        AlertInstance instance = byId.get(alertId);
        if (instance == null) {
            return false;
        }
        instance.cancel();
        queued.remove(instance);
        active.remove(instance);
        retire(instance);
        return true;
    }

    public Optional<AlertInstance> find(String alertId) {
        return Optional.ofNullable(byId.get(alertId));
    }

    public int activeCount() {
        return active.size();
    }

    public int queuedCount() {
        return queued.size();
    }

    /** Cancels and disposes everything. Used on world leave and at shutdown. */
    public void clear() {
        List<AlertInstance> all = new ArrayList<>(active);
        all.addAll(queued);
        active.clear();
        queued.clear();
        for (AlertInstance instance : all) {
            instance.cancel();
            retire(instance);
        }
        byId.clear();
        statuses.clear();
        overlayManager.detachAll();
        publishCounts();
    }

    /** Convenience used by the command layer to build an instance with a generated id. */
    public static AlertInstance instanceOf(String eventId, String templateId, long durationMs,
                                           List<OverlayElement> elements) {
        return new AlertInstance(nextAlertId(), eventId, templateId, durationMs, elements);
    }
}
