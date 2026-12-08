package io.github.chengxixian.dsl.core.domain;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TruncatedNormalTeleportTest {

    @Test
    void samplesStayWithinHalfRangeAndConcentrateNearOrigin() {
        Random rng = new Random(42L);
        int range = 1920;
        double half = range / 2.0;
        int innerCount = 0;
        int samples = 5000;

        for (int i = 0; i < samples; i++) {
            double[] xz = TruncatedNormalTeleport.sampleXZ(range, rng);
            assertTrue(xz[0] >= -half && xz[0] <= half);
            assertTrue(xz[1] >= -half && xz[1] <= half);
            if (Math.abs(xz[0]) <= half / 2.0 && Math.abs(xz[1]) <= half / 2.0) {
                innerCount++;
            }
        }
        // 1D P(|Z| <= 1.2879) ~= 0.802, so 2D P(|X|<=half/2 & |Z|<=half/2) ~= 0.643 (vs 0.25 uniform)
        assertTrue(innerCount > samples * 0.55, "Expected central concentration, got " + innerCount);
    }
}
