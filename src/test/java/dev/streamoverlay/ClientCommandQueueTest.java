package dev.streamoverlay;

import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.command.ClientCommand;
import dev.streamoverlay.command.ClientCommandContext;
import dev.streamoverlay.command.ClientCommandQueue;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.OverlayManager;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientCommandQueueTest {

    private static ClientCommandContext context() {
        ModConfig config = ModConfig.defaults().validated();
        return new ClientCommandContext(
                new AlertManager(new OverlayManager(), config.alerts()), null, config);
    }

    @Test
    void commandsRunOnlyWhenTheQueueIsDrained() {
        ClientCommandQueue queue = new ClientCommandQueue(8);
        AtomicInteger executed = new AtomicInteger();

        assertTrue(queue.offer(ctx -> executed.incrementAndGet()));
        assertEquals(0, executed.get(), "offering must not execute anything inline");

        queue.drain(context());
        assertEquals(1, executed.get());
    }

    @Test
    void aFullQueueRefusesInsteadOfBlocking() {
        ClientCommandQueue queue = new ClientCommandQueue(2);
        ClientCommand noop = ctx -> {
        };

        assertTrue(queue.offer(noop));
        assertTrue(queue.offer(noop));
        assertFalse(queue.offer(noop), "the third offer must be refused, not block");
        assertEquals(1, queue.rejectedCount());
    }

    @Test
    void aThrowingCommandDoesNotStopTheRest() {
        ClientCommandQueue queue = new ClientCommandQueue(8);
        AtomicInteger executed = new AtomicInteger();

        queue.offer(ctx -> {
            throw new IllegalStateException("boom");
        });
        queue.offer(ctx -> executed.incrementAndGet());
        queue.drain(context());

        assertEquals(1, executed.get());
    }

    @Test
    void aCommandEnqueuedDuringDrainWaitsForTheNextTick() {
        ClientCommandQueue queue = new ClientCommandQueue(8);
        AtomicInteger executed = new AtomicInteger();

        queue.offer(ctx -> queue.offer(inner -> executed.incrementAndGet()));
        queue.drain(context());

        assertEquals(0, executed.get(), "one drain must not spin on newly added work");
        queue.drain(context());
        assertEquals(1, executed.get());
    }

    @Test
    void shutdownStopsAcceptingAndDiscardsPendingWork() {
        ClientCommandQueue queue = new ClientCommandQueue(8);
        AtomicInteger executed = new AtomicInteger();

        queue.offer(ctx -> executed.incrementAndGet());
        queue.shutdown();

        assertFalse(queue.offer(ctx -> executed.incrementAndGet()));
        queue.drain(context());
        assertEquals(0, executed.get());
    }

    @Test
    void concurrentProducersNeverLoseOrDuplicateAcceptedCommands() throws Exception {
        int producers = 8;
        int perProducer = 200;
        ClientCommandQueue queue = new ClientCommandQueue(producers * perProducer);
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger executed = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(producers);

        ExecutorService pool = Executors.newFixedThreadPool(producers);
        try {
            for (int i = 0; i < producers; i++) {
                pool.execute(() -> {
                    try {
                        start.await();
                        for (int n = 0; n < perProducer; n++) {
                            if (queue.offer(ctx -> executed.incrementAndGet())) {
                                accepted.incrementAndGet();
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertTrue(done.await(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }

        queue.drain(context());
        assertEquals(producers * perProducer, accepted.get());
        assertEquals(accepted.get(), executed.get());
    }
}
