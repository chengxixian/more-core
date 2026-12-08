package io.github.chengxixian.dsl.core.domain;

import java.util.random.RandomGenerator;

/**
 * Generates spawn coordinates using a 99%-truncated 2D normal distribution
 * centered at {@code (0, 0)} within {@code [-tpRange / 2, +tpRange / 2]}
 * (Thesis Chapters 6 & 7, {@code [Tests].auto_tp}).
 */
public final class TruncatedNormalTeleport {
    private static final double Z_99 = 2.5758293035489004;

    private TruncatedNormalTeleport() {
    }

    public static double[] sampleXZ(int tpRange, RandomGenerator rng) {
        if (tpRange <= 0) {
            throw new IllegalArgumentException("tpRange must be > 0, got " + tpRange);
        }
        double halfRange = tpRange / 2.0;
        double sigma = halfRange / Z_99;
        return new double[]{
                sampleTruncated(sigma, halfRange, rng),
                sampleTruncated(sigma, halfRange, rng)
        };
    }

    private static double sampleTruncated(double sigma, double halfRange, RandomGenerator rng) {
        for (int attempt = 0; attempt < 32; attempt++) {
            double candidate = rng.nextGaussian() * sigma;
            if (candidate >= -halfRange && candidate <= halfRange) {
                return candidate;
            }
        }
        return (rng.nextDouble() * 2.0 - 1.0) * halfRange;
    }
}
