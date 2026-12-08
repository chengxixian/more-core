package io.github.chengxixian.dsl.core.domain;

import io.github.chengxixian.dsl.core.config.DslConfig;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Concentric square-ring spatial domain partitioner (Thesis Section 4.4.5).
 * Maps any chunk coordinate {@code (chunkX, chunkZ)} deterministically to a worker ID
 * in {@code [1, nWorkers]} based on Chebyshev distance in region units of side {@code 2^regionSize} chunks.
 */
public final class DomainPartitioner {
    private DomainPartitioner() {
    }

    /**
     * Computes owning worker ID in {@code [1, nWorkers]} for the given chunk coordinates.
     *
     * @param chunkX     chunk X coordinate
     * @param chunkZ     chunk Z coordinate
     * @param regionSize exponent {@code r} such that region side length is {@code 2^r} chunks
     * @param nWorkers   total worker count
     * @return worker ID in {@code [1, nWorkers]}
     */
    public static int computeWorkerIdChunk(int chunkX, int chunkZ, int regionSize, int nWorkers) {
        if (nWorkers < 1) {
            throw new IllegalArgumentException("nWorkers must be >= 1, got " + nWorkers);
        }
        int regionX = chunkX >> regionSize;
        int regionZ = chunkZ >> regionSize;
        int foldedX = regionX ^ (regionX >> 31);
        int foldedZ = regionZ ^ (regionZ >> 31);
        return Math.min(Math.max(foldedX, foldedZ) + 1, nWorkers);
    }

    public static int computeWorkerIdChunk(int chunkX, int chunkZ) {
        DslConfig cfg = DslConfig.get();
        return computeWorkerIdChunk(chunkX, chunkZ, cfg.regionSize(), cfg.workerSize());
    }

    /**
     * Computes owning worker ID in {@code [1, nWorkers]} for world block/entity coordinates.
     */
    public static int computeWorkerIdBlock(double blockX, double blockZ, int regionSize, int nWorkers) {
        int chunkX = Math.floorDiv((int) Math.floor(blockX), 16);
        int chunkZ = Math.floorDiv((int) Math.floor(blockZ), 16);
        return computeWorkerIdChunk(chunkX, chunkZ, regionSize, nWorkers);
    }

    public static int computeWorkerIdBlock(double blockX, double blockZ) {
        DslConfig cfg = DslConfig.get();
        return computeWorkerIdBlock(blockX, blockZ, cfg.regionSize(), cfg.workerSize());
    }

    /**
     * Returns {@code true} if the current node owns {@code (chunkX, chunkZ)} or is the Proxy.
     */
    public static boolean isOwnedByCurrentNode(int chunkX, int chunkZ) {
        DslConfig cfg = DslConfig.get();
        if (cfg.isProxy()) {
            return true;
        }
        return computeWorkerIdChunk(chunkX, chunkZ, cfg.regionSize(), cfg.workerSize()) == cfg.workerId();
    }

    /**
     * Computes all distinct external worker IDs ({@code != ownerWorkerId}) whose domains intersect
     * the player's square tracking radius {@code viewDistance + 1} around {@code (centerChunkX, centerChunkZ)}.
     */
    public static Set<Integer> getVisibleExternalWorkers(
            int centerChunkX,
            int centerChunkZ,
            int viewDistance,
            int ownerWorkerId,
            int regionSize,
            int nWorkers
    ) {
        Set<Integer> external = new LinkedHashSet<>();
        if (nWorkers <= 1) {
            return external;
        }
        int radius = Math.max(0, viewDistance) + 1;
        int minRegionX = (centerChunkX - radius) >> regionSize;
        int maxRegionX = (centerChunkX + radius) >> regionSize;
        int minRegionZ = (centerChunkZ - radius) >> regionSize;
        int maxRegionZ = (centerChunkZ + radius) >> regionSize;

        for (int rx = minRegionX; rx <= maxRegionX; rx++) {
            int foldedX = rx ^ (rx >> 31);
            for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                int foldedZ = rz ^ (rz >> 31);
                int id = Math.min(Math.max(foldedX, foldedZ) + 1, nWorkers);
                if (id != ownerWorkerId) {
                    external.add(id);
                }
            }
        }
        return external;
    }

    public static Set<Integer> getVisibleExternalWorkers(int centerChunkX, int centerChunkZ, int viewDistance) {
        DslConfig cfg = DslConfig.get();
        return getVisibleExternalWorkers(
                centerChunkX,
                centerChunkZ,
                viewDistance,
                cfg.workerId(),
                cfg.regionSize(),
                cfg.workerSize()
        );
    }
}
