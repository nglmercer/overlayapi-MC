package dev.streamoverlay.command;

import dev.streamoverlay.StreamOverlay;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The bounded hand-off between HTTP threads and the client thread.
 *
 * <p>{@link #offer} never blocks: if the queue is full the command is refused so the caller gets
 * an immediate 503 instead of an HTTP thread parked inside the game loop's back pressure. Draining
 * happens once per client tick.
 */
public final class ClientCommandQueue {
    private final BlockingQueue<ClientCommand> queue;
    private final AtomicBoolean accepting = new AtomicBoolean(true);
    private final AtomicLong rejected = new AtomicLong();

    /** Reused across drains so a steady alert rate does not allocate every tick. */
    private final List<ClientCommand> batch = new ArrayList<>();

    public ClientCommandQueue(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
    }

    /** @return false if the queue is full or shutting down */
    public boolean offer(ClientCommand command) {
        if (!accepting.get()) {
            return false;
        }
        boolean added = queue.offer(command);
        if (!added) {
            rejected.incrementAndGet();
        }
        return added;
    }

    /**
     * Runs every pending command. Must be called from the client thread.
     *
     * <p>Commands are drained into a batch first so a command that enqueues another one cannot
     * spin this loop forever within a single tick.
     */
    public void drain(ClientCommandContext context) {
        batch.clear();
        queue.drainTo(batch);
        for (ClientCommand command : batch) {
            try {
                command.execute(context);
            } catch (RuntimeException e) {
                StreamOverlay.LOGGER.error("Command threw while executing on the client thread", e);
            }
        }
        batch.clear();
    }

    public int size() {
        return queue.size();
    }

    public long rejectedCount() {
        return rejected.get();
    }

    /** Stops accepting new commands and discards anything still pending. */
    public void shutdown() {
        accepting.set(false);
        queue.clear();
    }
}
