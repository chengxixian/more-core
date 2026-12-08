package io.github.chengxixian.dsl.core.domain;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Allocates disjoint per-worker ranges from the positive 32-bit integer space
 * so entities migrating between workers never collide on Minecraft's local integer entity ID
 * (Thesis Chapter 5, pp. 25-26).
 */
public final class EntityIdAllocator {
    private EntityIdAllocator() {
    }

    public static int rangeSize(int nWorkers) {
        if (nWorkers < 1) {
            throw new IllegalArgumentException("nWorkers must be >= 1, got " + nWorkers);
        }
        return Integer.MAX_VALUE / (nWorkers + 1);
    }

    /**
     * Inclusive lower bound for worker {@code workerId} ({@code 1..nWorkers}).
     */
    public static int rangeStart(int workerId, int nWorkers) {
        if (workerId < 1 || workerId > nWorkers) {
            throw new IllegalArgumentException("workerId must be in [1, " + nWorkers + "], got " + workerId);
        }
        return (workerId - 1) * rangeSize(nWorkers) + 1;
    }

    /**
     * Inclusive upper bound for worker {@code workerId} ({@code 1..nWorkers}).
     */
    public static int rangeEnd(int workerId, int nWorkers) {
        if (workerId < 1 || workerId > nWorkers) {
            throw new IllegalArgumentException("workerId must be in [1, " + nWorkers + "], got " + workerId);
        }
        return workerId * rangeSize(nWorkers);
    }

    /**
     * Seeds Minecraft's {@code Entity.ENTITY_COUNTER} just below {@link #rangeStart(int, int)}
     * so the first {@code incrementAndGet()} produces {@code rangeStart}.
     */
    public static void initializeCounter(AtomicInteger entityCounter, int workerId, int nWorkers) {
        int start = rangeStart(workerId, nWorkers);
        entityCounter.set(start - 1);
    }
}
