package io.github.chengxixian.dsl.core.sync;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Implements the max-time consensus protocol (Thesis Section 4.4.10, Fig. 4.11):
 * Proxy polls all workers periodically, collects per-dimension {@code (gameTime, dayTime)},
 * and selects the maximum across healthy workers as the global reference time.
 */
public final class TimeSyncCoordinator {
    public record TimeSnapshot(long gameTime, long dayTime) {
    }

    private final AtomicLong nextRequestId = new AtomicLong(1L);
    private long activeRequestId = -1L;
    private Set<Integer> expectedWorkers = Set.of();
    private final Set<Integer> respondedWorkers = new HashSet<>();
    private final Map<String, TimeSnapshot> maxPerDimension = new HashMap<>();

    public synchronized long beginRound(Set<Integer> activeWorkerIds) {
        long id = nextRequestId.getAndIncrement();
        this.activeRequestId = id;
        this.expectedWorkers = Set.copyOf(activeWorkerIds);
        this.respondedWorkers.clear();
        this.maxPerDimension.clear();
        return id;
    }

    /**
     * Records a worker response. Returns the finalized max-time map as soon as all expected
     * workers have responded, or {@link Optional#empty()} if still waiting (or stale request).
     */
    public synchronized Optional<Map<String, TimeSnapshot>> recordResponse(
            long requestId,
            int workerId,
            Map<String, TimeSnapshot> workerTimes
    ) {
        if (requestId != activeRequestId || !expectedWorkers.contains(workerId)) {
            return Optional.empty();
        }
        respondedWorkers.add(workerId);
        for (Map.Entry<String, TimeSnapshot> entry : workerTimes.entrySet()) {
            maxPerDimension.merge(entry.getKey(), entry.getValue(), TimeSyncCoordinator::pickMax);
        }
        if (respondedWorkers.size() >= expectedWorkers.size()) {
            Map<String, TimeSnapshot> result = Map.copyOf(maxPerDimension);
            this.activeRequestId = -1L;
            return Optional.of(result);
        }
        return Optional.empty();
    }

    /**
     * Forces completion with partial responses received so far (e.g., if a worker lagged out).
     */
    public synchronized Optional<Map<String, TimeSnapshot>> flushPartialIfAny(long requestId) {
        if (requestId != activeRequestId || respondedWorkers.isEmpty()) {
            return Optional.empty();
        }
        Map<String, TimeSnapshot> result = Map.copyOf(maxPerDimension);
        this.activeRequestId = -1L;
        return Optional.of(result);
    }

    public synchronized long activeRequestId() {
        return activeRequestId;
    }

    private static TimeSnapshot pickMax(TimeSnapshot a, TimeSnapshot b) {
        long maxGame = Math.max(a.gameTime(), b.gameTime());
        long maxDay = Math.max(a.dayTime(), b.dayTime());
        return new TimeSnapshot(maxGame, maxDay);
    }
}
