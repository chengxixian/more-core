package io.github.chengxixian.dsl.core.sync;

import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TimeSyncCoordinatorTest {

    @Test
    void picksMaxTimeAcrossSkewedWorkers() {
        TimeSyncCoordinator coord = new TimeSyncCoordinator();
        long reqId = coord.beginRound(Set.of(1, 2, 3));

        assertTrue(coord.recordResponse(reqId, 1, Map.of(
                "minecraft:overworld", new TimeSnapshot(1000L, 500L)
        )).isEmpty());

        // Stale request ID is ignored
        assertTrue(coord.recordResponse(reqId + 99, 2, Map.of(
                "minecraft:overworld", new TimeSnapshot(99999L, 99999L)
        )).isEmpty());

        assertTrue(coord.recordResponse(reqId, 2, Map.of(
                "minecraft:overworld", new TimeSnapshot(1250L, 480L)
        )).isEmpty());

        Optional<Map<String, TimeSnapshot>> result = coord.recordResponse(reqId, 3, Map.of(
                "minecraft:overworld", new TimeSnapshot(1100L, 620L)
        ));
        assertTrue(result.isPresent());
        assertEquals(new TimeSnapshot(1250L, 620L), result.get().get("minecraft:overworld"));
    }
}
