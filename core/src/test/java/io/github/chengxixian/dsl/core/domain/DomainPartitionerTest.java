package io.github.chengxixian.dsl.core.domain;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DomainPartitionerTest {

    @Test
    void concentricRingsPositiveAndNegativeSymmetry() {
        // regionSize = 2 -> s = 4 chunks per region (0..3, -4..-1, 4..7, -8..-5)
        int r = 2;
        int n = 4;

        // Ring 1: regions (0,0), (-1,0), (0,-1), (-1,-1) => chunks [-4, 3] x [-4, 3]
        assertEquals(1, DomainPartitioner.computeWorkerIdChunk(0, 0, r, n));
        assertEquals(1, DomainPartitioner.computeWorkerIdChunk(3, 3, r, n));
        assertEquals(1, DomainPartitioner.computeWorkerIdChunk(-1, -1, r, n));
        assertEquals(1, DomainPartitioner.computeWorkerIdChunk(-4, -4, r, n));
        assertEquals(1, DomainPartitioner.computeWorkerIdChunk(-4, 3, r, n));

        // Ring 2: chunkX = 4 (regionX = 1) or chunkX = -5 (regionX = -2 -> folded = 1)
        assertEquals(2, DomainPartitioner.computeWorkerIdChunk(4, 0, r, n));
        assertEquals(2, DomainPartitioner.computeWorkerIdChunk(-5, 0, r, n));
        assertEquals(2, DomainPartitioner.computeWorkerIdChunk(0, 4, r, n));
        assertEquals(2, DomainPartitioner.computeWorkerIdChunk(0, -5, r, n));
        assertEquals(2, DomainPartitioner.computeWorkerIdChunk(7, -8, r, n));

        // Ring 3
        assertEquals(3, DomainPartitioner.computeWorkerIdChunk(8, 0, r, n));
        assertEquals(3, DomainPartitioner.computeWorkerIdChunk(-9, -9, r, n));

        // Ring 4+ clamped to nWorkers = 4
        assertEquals(4, DomainPartitioner.computeWorkerIdChunk(12, 0, r, n));
        assertEquals(4, DomainPartitioner.computeWorkerIdChunk(1000, -1000, r, n));
    }

    @Test
    void blockCoordinatesMapCorrectly() {
        // regionSize = 2 => 4 chunks = 64 blocks => Ring 1 covers [-64, 63.99]
        assertEquals(1, DomainPartitioner.computeWorkerIdBlock(0.0, 0.0, 2, 2));
        assertEquals(1, DomainPartitioner.computeWorkerIdBlock(63.9, 63.9, 2, 2));
        assertEquals(1, DomainPartitioner.computeWorkerIdBlock(-64.0, -64.0, 2, 2));
        assertEquals(2, DomainPartitioner.computeWorkerIdBlock(64.0, 0.0, 2, 2));
        assertEquals(2, DomainPartitioner.computeWorkerIdBlock(-64.1, 0.0, 2, 2));
    }

    @Test
    void visibleExternalWorkersDetectBorders() {
        // Worker 1 owns chunks [-4, 3] x [-4, 3] when regionSize=2, nWorkers=2
        // Center at (0, 0) with viewDistance = 2 -> covers [-3, 3] -> only Worker 1
        assertTrue(DomainPartitioner.getVisibleExternalWorkers(0, 0, 2, 1, 2, 2).isEmpty());

        // Center at (3, 0) with viewDistance = 4 -> reaches chunkX = 8 (Worker 2)
        assertEquals(Set.of(2), DomainPartitioner.getVisibleExternalWorkers(3, 0, 4, 1, 2, 2));

        // Player on Worker 2 at (4, 0) with viewDistance = 4 -> reaches chunkX = -1 (Worker 1)
        assertEquals(Set.of(1), DomainPartitioner.getVisibleExternalWorkers(4, 0, 4, 2, 2, 2));
    }
}
