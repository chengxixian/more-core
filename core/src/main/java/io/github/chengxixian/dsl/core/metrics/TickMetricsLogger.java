package io.github.chengxixian.dsl.core.metrics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/**
 * Per-tick CSV metrics writer for {@code Server.log_tick_time = true} (Thesis Chapter 7).
 * Outputs {@code logs/dsl-metrics-worker-<id>.csv} with MSPT, TPS, heap memory, chunks, and players.
 */
public final class TickMetricsLogger implements Closeable {
    private static final Logger LOGGER = LoggerFactory.getLogger(TickMetricsLogger.class);

    private final BufferedWriter writer;
    private int linesSinceFlush;

    public TickMetricsLogger(Path csvPath) throws IOException {
        if (csvPath.getParent() != null) {
            Files.createDirectories(csvPath.getParent());
        }
        boolean existsAndNonEmpty = Files.exists(csvPath) && Files.size(csvPath) > 0;
        this.writer = Files.newBufferedWriter(
                csvPath,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        );
        if (!existsAndNonEmpty) {
            writer.write("tick,mspt_ms,tps,used_memory_bytes,loaded_chunks,real_players,fake_players");
            writer.newLine();
            writer.flush();
        }
    }

    public static TickMetricsLogger forWorker(int workerId) {
        Path path = Path.of("logs", "dsl-metrics-worker-" + workerId + ".csv");
        try {
            return new TickMetricsLogger(path);
        } catch (IOException e) {
            LOGGER.warn("Unable to open tick metrics CSV at {}", path, e);
            return null;
        }
    }

    public synchronized void recordTick(
            long tick,
            double msptMs,
            int loadedChunks,
            int realPlayers,
            int fakePlayers
    ) {
        double tps = msptMs <= 50.0 ? 20.0 : Math.min(20.0, 1000.0 / msptMs);
        Runtime rt = Runtime.getRuntime();
        long usedMem = rt.totalMemory() - rt.freeMemory();
        try {
            writer.write(String.format(
                    Locale.ROOT,
                    "%d,%.3f,%.2f,%d,%d,%d,%d",
                    tick, msptMs, tps, usedMem, loadedChunks, realPlayers, fakePlayers
            ));
            writer.newLine();
            if (++linesSinceFlush >= 20) {
                writer.flush();
                linesSinceFlush = 0;
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to append tick metrics row", e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            writer.flush();
            writer.close();
        } catch (IOException ignored) {
        }
    }
}
