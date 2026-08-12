package dev.streamoverlay.alert;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Remembers recently seen {@code eventId}s so a retried webhook does not replay an alert.
 *
 * <p>Retention is bounded both by time and by entry count, so a caller that sends a unique id per
 * request cannot grow this map without limit. Not thread safe: it is only touched while executing
 * commands on the client thread.
 */
public final class EventDeduplicator {
    private static final int MAX_ENTRIES = 4096;

    private final Map<String, Long> seen = new HashMap<>();
    private final long retentionMs;

    public EventDeduplicator(long retentionMs) {
        this.retentionMs = retentionMs;
    }

    /**
     * @return true if this event id has not been seen within the retention window, in which case
     *         it is recorded
     */
    public boolean tryAccept(String eventId, long nowMs) {
        if (eventId == null || eventId.isBlank() || retentionMs <= 0) {
            return true;
        }
        purge(nowMs);
        Long previous = seen.get(eventId);
        if (previous != null && nowMs - previous < retentionMs) {
            return false;
        }
        seen.put(eventId, nowMs);
        return true;
    }

    public int size() {
        return seen.size();
    }

    private void purge(long nowMs) {
        Iterator<Map.Entry<String, Long>> iterator = seen.entrySet().iterator();
        while (iterator.hasNext()) {
            if (nowMs - iterator.next().getValue() >= retentionMs) {
                iterator.remove();
            }
        }
        // Hard ceiling in case retention is long and traffic is high.
        if (seen.size() > MAX_ENTRIES) {
            seen.clear();
        }
    }
}
