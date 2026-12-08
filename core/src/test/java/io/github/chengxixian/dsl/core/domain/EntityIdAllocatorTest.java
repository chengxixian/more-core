package io.github.chengxixian.dsl.core.domain;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class EntityIdAllocatorTest {

    @Test
    void rangesAreDisjointAndStrictlyPositive() {
        for (int nWorkers : new int[]{1, 2, 5, 11, 32, 64}) {
            long prevEnd = 0;
            for (int w = 1; w <= nWorkers; w++) {
                int start = EntityIdAllocator.rangeStart(w, nWorkers);
                int end = EntityIdAllocator.rangeEnd(w, nWorkers);
                assertTrue(start > prevEnd, "Overlap for nWorkers=" + nWorkers + " worker=" + w);
                assertTrue(end > start);
                prevEnd = end;
            }
        }
    }

    @Test
    void initializesAtomicCounterAtRangeStart() {
        AtomicInteger counter = new AtomicInteger(0);
        EntityIdAllocator.initializeCounter(counter, 2, 4);
        int id1 = counter.incrementAndGet();
        int id2 = counter.incrementAndGet();
        assertEquals(EntityIdAllocator.rangeStart(2, 4), id1);
        assertEquals(id1 + 1, id2);
    }
}
