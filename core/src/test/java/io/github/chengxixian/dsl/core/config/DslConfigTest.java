package io.github.chengxixian.dsl.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DslConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesDefaultTomlAndParsesAllSections() {
        Path cfgPath = tempDir.resolve("dsl-server.toml");
        DslConfig cfg = DslConfig.loadFromFile(cfgPath);

        assertTrue(Files.exists(cfgPath));
        assertTrue(cfg.isProxy());
        assertEquals(0, cfg.workerId());
        assertFalse(cfg.logTickTime());
        assertEquals(2, cfg.workerSize());
        assertEquals(5, cfg.regionSize());
        assertFalse(cfg.useArbiter());
        assertEquals("http://localhost:8080", cfg.arbiterAddr());
        assertEquals(25565, cfg.thisPort());
        assertEquals(2, cfg.connections().size());
        assertEquals(new DslConfig.WorkerEndpoint(1, "127.0.0.1", 25566), cfg.connections().get(0));
        assertEquals(new DslConfig.WorkerEndpoint(2, "127.0.0.1", 25567), cfg.connections().get(1));
        assertFalse(cfg.autoTp());
        assertEquals(1920, cfg.tpRange());
    }

    @Test
    void rejectsInvalidWorkerId() {
        Path cfgPath = tempDir.resolve("bad-worker.toml");
        try {
            Files.writeString(cfgPath, """
                    [Server]
                    is_proxy = false
                    worker_id = 3
                    [Nodes]
                    worker_size = 2
                    region_size = 5
                    """);
        } catch (Exception e) {
            fail(e);
        }
        assertThrows(IllegalArgumentException.class, () -> DslConfig.loadFromFile(cfgPath));
    }

    @Test
    void parsesIpv6AndHostnameEndpoints() {
        DslConfig.WorkerEndpoint ipv6 = DslConfig.WorkerEndpoint.parse("[::1]:25568:3");
        assertEquals(3, ipv6.workerId());
        assertEquals("::1", ipv6.host());
        assertEquals(25568, ipv6.port());
    }
}
