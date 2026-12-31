package com.example.reclaimbackend.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Allows only so many tries per key in a period, such as wrong passwords per email.
 * Kept in memory: a restart clears it, and it only works for a single server.
 */
@Component
public class AttemptLimiter {

    /** Old entries are cleared out once there are this many. */
    private static final int CLEANUP_SIZE = 10_000;

    private record Tries(int count, Instant endsAt) {
    }

    private final Map<String, Tries> triesByKey = new ConcurrentHashMap<>();

    /**
     * Counts one try. The period starts at the first try and is not extended.
     * Call it before the work, so many requests at once cannot slip past.
     *
     * @return false if the limit was already reached
     */
    public boolean tryUse(String key, int limit, Duration period) {
        Instant now = Instant.now();
        if (triesByKey.size() >= CLEANUP_SIZE) {
            triesByKey.values().removeIf(tries -> !tries.endsAt().isAfter(now));
        }
        Tries updated = triesByKey.compute(key, (k, old) ->
                old == null || !old.endsAt().isAfter(now)
                        ? new Tries(1, now.plus(period))
                        : new Tries(Math.min(old.count(), limit) + 1, old.endsAt()));
        return updated.count() <= limit;
    }

    /** Forgets the tries for this key. */
    public void clear(String key) {
        triesByKey.remove(key);
    }
}
