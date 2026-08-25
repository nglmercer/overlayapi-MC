package dev.streamoverlay;

import dev.streamoverlay.alert.AlertInstance;
import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.alert.AlertState;
import dev.streamoverlay.alert.AlertStatus;
import dev.streamoverlay.alert.EventDeduplicator;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.OverlayManager;
import dev.streamoverlay.overlay.OverlayState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertLifecycleTest {

    private static ModConfig.Alerts alertConfig(int maxActive, int maxQueued) {
        return new ModConfig.Alerts(maxQueued, maxActive, 1000L, 30000L, 300000L, 16, 64).validated();
    }

    private static long ms(long value) {
        return TimeUnit.MILLISECONDS.toNanos(value);
    }

    // --- state machine -----------------------------------------------------------------------

    @Test
    void theLifecycleOnlyAllowsDocumentedTransitions() {
        assertTrue(OverlayState.NEW.canTransitionTo(OverlayState.LOADING));
        assertTrue(OverlayState.LOADING.canTransitionTo(OverlayState.READY));
        assertTrue(OverlayState.PLAYING.canTransitionTo(OverlayState.FINISHED));
        assertTrue(OverlayState.PLAYING.canTransitionTo(OverlayState.CANCELLED));

        assertFalse(OverlayState.NEW.canTransitionTo(OverlayState.PLAYING));
        assertFalse(OverlayState.FINISHED.canTransitionTo(OverlayState.PLAYING));
        assertFalse(OverlayState.DISPOSED.canTransitionTo(OverlayState.LOADING));
    }

    @Test
    void illegalTransitionsAreIgnoredRatherThanApplied() {
        FakeOverlayElement element = new FakeOverlayElement("a", 0);
        element.tick(0);
        assertEquals(OverlayState.PLAYING, element.state());

        element.close();
        assertEquals(OverlayState.DISPOSED, element.state());
        element.tick(1);
        assertEquals(OverlayState.DISPOSED, element.state(), "a disposed element must stay disposed");
    }

    @Test
    void disposalIsIdempotent() {
        FakeOverlayElement element = new FakeOverlayElement("a", 0);
        element.close();
        element.close();
        assertEquals(1, element.closeCount);
    }

    // --- alert instance ----------------------------------------------------------------------

    @Test
    void anAlertFinishesWhenItsDurationExpires() {
        FakeOverlayElement element = new FakeOverlayElement("a", 0);
        AlertInstance alert = new AlertInstance("alert_1", "evt_1", null, 500, List.of(element));

        alert.start(0);
        alert.tick(ms(100));
        assertEquals(AlertState.PLAYING, alert.state());

        alert.tick(ms(500));
        assertEquals(AlertState.FINISHED, alert.state());
    }

    @Test
    void anAlertFinishesEarlyWhenEveryElementIsDone() {
        FakeOverlayElement failing = new FakeOverlayElement("a", 0, true);
        AlertInstance alert = new AlertInstance("alert_1", "evt_1", null, 60_000, List.of(failing));

        alert.start(0);
        alert.tick(ms(1));

        assertEquals(AlertState.FAILED, alert.state(), "an alert with no usable elements must fail");
        assertTrue(alert.allElementsFailed());
    }

    @Test
    void cancellingAnAlertCancelsAndDisposesItsElements() {
        FakeOverlayElement element = new FakeOverlayElement("a", 0);
        AlertInstance alert = new AlertInstance("alert_1", "evt_1", null, 60_000, List.of(element));

        alert.start(0);
        alert.tick(ms(1));
        alert.cancel();
        alert.dispose();

        assertEquals(AlertState.CANCELLED, alert.state());
        assertEquals(OverlayState.DISPOSED, element.state());
        assertEquals(1, element.closeCount);
    }

    // --- manager policy ----------------------------------------------------------------------

    @Test
    void alertsBeyondMaxActiveWaitInTheQueue() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(1, 8));

        manager.submit(new AlertInstance("alert_1", "evt_1", null, 500,
                List.of(new FakeOverlayElement("a", 0))), 0);
        manager.submit(new AlertInstance("alert_2", "evt_2", null, 500,
                List.of(new FakeOverlayElement("b", 0))), 0);

        manager.tick(ms(1));
        assertEquals(1, manager.activeCount());
        assertEquals(1, manager.queuedCount());

        // First alert expires; the queued one is promoted on the next tick.
        manager.tick(ms(600));
        assertEquals(1, manager.activeCount());
        assertEquals(0, manager.queuedCount());
    }

    @Test
    void aFullQueueRejectsAndDisposesRatherThanDroppingOlderAlerts() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(1, 1));

        manager.submit(new AlertInstance("alert_1", "evt_1", null, 500,
                List.of(new FakeOverlayElement("a", 0))), 0);

        FakeOverlayElement rejectedElement = new FakeOverlayElement("b", 0);
        AlertManager.Submission submission = manager.submit(
                new AlertInstance("alert_2", "evt_2", null, 500, List.of(rejectedElement)), 0);

        assertEquals(AlertManager.SubmitResult.QUEUE_FULL, submission.result());
        assertEquals(1, rejectedElement.closeCount, "a rejected alert must not leak its elements");
    }

    @Test
    void aRepeatedEventIdIsNotReplayed() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(4, 8));

        assertEquals(AlertManager.SubmitResult.ACCEPTED, manager.submit(
                new AlertInstance("alert_1", "evt_1", null, 500,
                        List.of(new FakeOverlayElement("a", 0))), 1000).result());

        FakeOverlayElement duplicate = new FakeOverlayElement("b", 0);
        assertEquals(AlertManager.SubmitResult.DUPLICATE_EVENT, manager.submit(
                new AlertInstance("alert_2", "evt_1", null, 500, List.of(duplicate)), 1100).result());
        assertEquals(1, duplicate.closeCount);
    }

    @Test
    void cancellingThroughTheManagerReleasesEverything() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(4, 8));
        FakeOverlayElement element = new FakeOverlayElement("a", 0);

        manager.submit(new AlertInstance("alert_1", "evt_1", null, 60_000, List.of(element)), 0);
        manager.tick(ms(1));
        assertTrue(manager.cancel("alert_1"));

        assertEquals(0, manager.activeCount());
        assertEquals(1, element.closeCount);
        assertEquals(AlertState.CANCELLED, manager.status("alert_1").orElseThrow().state());
        assertFalse(manager.cancel("alert_1"), "cancelling twice must not resurrect the alert");
    }

    @Test
    void clearingDisposesActiveAndQueuedAlerts() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(1, 8));
        FakeOverlayElement active = new FakeOverlayElement("a", 0);
        FakeOverlayElement waiting = new FakeOverlayElement("b", 0);

        manager.submit(new AlertInstance("alert_1", "evt_1", null, 60_000, List.of(active)), 0);
        manager.submit(new AlertInstance("alert_2", "evt_2", null, 60_000, List.of(waiting)), 0);
        manager.tick(ms(1));

        manager.clear();

        assertEquals(0, manager.activeCount());
        assertEquals(0, manager.queuedCount());
        assertEquals(1, active.closeCount);
        assertEquals(1, waiting.closeCount);
    }

    @Test
    void statusIsPublishedForHttpReaders() {
        OverlayManager overlays = new OverlayManager();
        AlertManager manager = new AlertManager(overlays, alertConfig(4, 8));
        manager.submit(new AlertInstance("alert_1", "evt_1", null, 500,
                List.of(new FakeOverlayElement("a", 0))), 0);

        assertEquals(AlertState.QUEUED, manager.status("alert_1").orElseThrow().state());
        manager.tick(ms(1));
        assertEquals(AlertState.PLAYING, manager.status("alert_1").orElseThrow().state());
        assertEquals(1, manager.publishedActiveCount());
    }

    @Test
    void acceptedBuildFailuresRemainQueryableWithAnError() {
        AlertManager manager = new AlertManager(new OverlayManager(), alertConfig(4, 8));

        manager.registerPending("alert_1", "evt_1");
        manager.fail("alert_1", "evt_1", "audio element failed\nmissing asset");

        AlertStatus status = manager.status("alert_1").orElseThrow();
        assertEquals(AlertState.FAILED, status.state());
        assertEquals("audio element failed missing asset", status.error());
        assertEquals(null, status.startedAt());
    }

    // --- deduplication ------------------------------------------------------------------------

    @Test
    void deduplicationExpiresAfterTheRetentionWindow() {
        EventDeduplicator dedupe = new EventDeduplicator(1000);

        assertTrue(dedupe.tryAccept("evt_1", 0));
        assertFalse(dedupe.tryAccept("evt_1", 500));
        assertTrue(dedupe.tryAccept("evt_1", 1500), "the id is replayable once retention lapses");
    }

    @Test
    void blankEventIdsAreNeverDeduplicated() {
        EventDeduplicator dedupe = new EventDeduplicator(1000);

        assertTrue(dedupe.tryAccept(null, 0));
        assertTrue(dedupe.tryAccept(null, 0));
        assertTrue(dedupe.tryAccept("", 0));
        assertEquals(0, dedupe.size());
    }
}
