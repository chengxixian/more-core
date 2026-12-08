package io.github.chengxixian.dsl.core.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Configuration loader and runtime overrides for {@code config/dsl-server.toml},
 * matching the four sections defined in Chapter 6 of the thesis:
 * {@code [Server]}, {@code [Nodes]}, {@code ["Auto start"]}, and {@code [Tests]}.
 */
public final class DslConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(DslConfig.class);
    public static final Path DEFAULT_CONFIG_PATH = Path.of("config", "dsl-server.toml");

    private static volatile DslConfig instance;

    private final boolean isProxy;
    private final int workerId;
    private final boolean logTickTime;
    private final int workerSize;
    private final int regionSize;
    private final boolean useArbiter;
    private final String arbiterAddr;
    private final int thisPort;
    private final List<WorkerEndpoint> connections;
    private final boolean autoTp;
    private final int tpRange;

    public DslConfig(
            boolean isProxy,
            int workerId,
            boolean logTickTime,
            int workerSize,
            int regionSize,
            boolean useArbiter,
            String arbiterAddr,
            int thisPort,
            List<WorkerEndpoint> connections,
            boolean autoTp,
            int tpRange
    ) {
        this.isProxy = isProxy;
        this.workerId = workerId;
        this.logTickTime = logTickTime;
        this.workerSize = workerSize;
        this.regionSize = regionSize;
        this.useArbiter = useArbiter;
        this.arbiterAddr = Objects.requireNonNull(arbiterAddr, "arbiterAddr");
        this.thisPort = thisPort;
        this.connections = List.copyOf(connections);
        this.autoTp = autoTp;
        this.tpRange = tpRange;
        validate();
    }

    public static synchronized DslConfig loadOrCreateDefault() {
        if (instance != null) {
            return instance;
        }
        String customPath = System.getProperty("dsl.config");
        Path path = (customPath != null && !customPath.isBlank()) ? Path.of(customPath) : DEFAULT_CONFIG_PATH;
        instance = loadFromFile(path);
        return instance;
    }

    public static DslConfig get() {
        DslConfig current = instance;
        return current != null ? current : loadOrCreateDefault();
    }

    public static synchronized void resetForTest() {
        instance = null;
    }

    public static DslConfig loadFromFile(Path path) {
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            if (!Files.exists(path)) {
                Files.writeString(path, defaultTomlContent(), StandardCharsets.UTF_8);
                LOGGER.info("Generated default DSL configuration at {}", path.toAbsolutePath());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to prepare DSL config file at " + path, e);
        }

        try (CommentedFileConfig cfg = CommentedFileConfig.builder(path).charset(StandardCharsets.UTF_8).build()) {
            cfg.load();

            boolean isProxy = getBoolOverride("dsl.is_proxy", cfg.getOrElse("Server.is_proxy", true));
            int workerId = getIntOverride("dsl.worker_id", cfg.getOrElse("Server.worker_id", 0));
            boolean logTickTime = getBoolOverride("dsl.log_tick_time", cfg.getOrElse("Server.log_tick_time", false));

            int workerSize = getIntOverride("dsl.worker_size", cfg.getOrElse("Nodes.worker_size", 2));
            int regionSize = getIntOverride("dsl.region_size", cfg.getOrElse("Nodes.region_size", 5));

            boolean useArbiter = getBoolOverride("dsl.use_arbiter",
                    cfg.getOrElse(List.of("Auto start", "use_arbiter"), false));
            String arbiterAddr = getStringOverride("dsl.arbiter_addr",
                    cfg.getOrElse(List.of("Auto start", "arbiter_addr"), "http://localhost:8080"));
            int thisPort = getIntOverride("dsl.this_port",
                    cfg.getOrElse(List.of("Auto start", "this_port"), 25565));

            List<String> rawConnections = parseConnectionsOverride(
                    System.getProperty("dsl.connections"),
                    cfg.getOrElse(List.of("Auto start", "connections"),
                            List.of("127.0.0.1:25566:1", "127.0.0.1:25567:2"))
            );
            List<WorkerEndpoint> endpoints = parseEndpoints(rawConnections);

            boolean autoTp = getBoolOverride("dsl.auto_tp", cfg.getOrElse("Tests.auto_tp", false));
            int tpRange = getIntOverride("dsl.tp_range", cfg.getOrElse("Tests.tp_range", 1920));

            return new DslConfig(
                    isProxy,
                    workerId,
                    logTickTime,
                    workerSize,
                    regionSize,
                    useArbiter,
                    arbiterAddr,
                    thisPort,
                    endpoints,
                    autoTp,
                    tpRange
            );
        }
    }

    public static List<WorkerEndpoint> parseEndpoints(List<String> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        List<WorkerEndpoint> out = new ArrayList<>(entries.size());
        for (String entry : entries) {
            if (entry != null && !entry.isBlank()) {
                out.add(WorkerEndpoint.parse(entry));
            }
        }
        return out;
    }

    private static List<String> parseConnectionsOverride(String prop, List<?> fromConfig) {
        if (prop != null && !prop.isBlank()) {
            String[] parts = prop.split(",");
            List<String> list = new ArrayList<>(parts.length);
            for (String part : parts) {
                if (!part.isBlank()) {
                    list.add(part.trim());
                }
            }
            return list;
        }
        if (fromConfig == null) {
            return List.of();
        }
        List<String> list = new ArrayList<>(fromConfig.size());
        for (Object item : fromConfig) {
            if (item != null) {
                list.add(item.toString());
            }
        }
        return list;
    }

    private static boolean getBoolOverride(String key, boolean fallback) {
        String val = System.getProperty(key);
        return (val != null && !val.isBlank()) ? Boolean.parseBoolean(val.trim()) : fallback;
    }

    private static int getIntOverride(String key, Number fallback) {
        String val = System.getProperty(key);
        return (val != null && !val.isBlank()) ? Integer.parseInt(val.trim()) : fallback.intValue();
    }

    private static String getStringOverride(String key, String fallback) {
        String val = System.getProperty(key);
        return (val != null && !val.isBlank()) ? val.trim() : fallback;
    }

    public void validate() {
        if (workerSize < 1) {
            throw new IllegalArgumentException("Nodes.worker_size must be >= 1, got " + workerSize);
        }
        if (regionSize < 0 || regionSize > 16) {
            throw new IllegalArgumentException("Nodes.region_size must be in [0, 16], got " + regionSize);
        }
        if (!isProxy && (workerId < 1 || workerId > workerSize)) {
            throw new IllegalArgumentException(
                    "Worker Server.worker_id must be in [1, " + workerSize + "], got " + workerId);
        }
        if (thisPort < 0 || thisPort > 65535) {
            throw new IllegalArgumentException("Auto start.this_port must be in [0, 65535], got " + thisPort);
        }
        if (tpRange < 16) {
            throw new IllegalArgumentException("Tests.tp_range must be >= 16, got " + tpRange);
        }
    }

    public static String defaultTomlContent() {
        return """
                [Server]
                # Is this node a proxy? (only one can be the proxy)
                is_proxy = true
                # If false which worker id? (1..worker_size)
                worker_id = 0
                # Log every tick duration of every worker
                log_tick_time = false

                [Nodes]
                # These values need to be equal in all nodes
                # Number of workers
                worker_size = 2
                # Size of each region 2^n chunks. 2 = (4 chunks), 5 = (32 chunks)
                region_size = 5

                ["Auto start"]
                # Address assignment for workers
                # Use the arbiter
                use_arbiter = false
                # Complete address of the arbiter. Ignored if use_arbiter = false
                arbiter_addr = "http://localhost:8080"
                # Port this node listens on when use_arbiter = false
                this_port = 25565
                # If this is proxy and not using arbiter, define worker addresses: ip:port:worker_id
                connections = ["127.0.0.1:25566:1", "127.0.0.1:25567:2"]

                [Tests]
                # Teleport login entity to a 99% truncated normal random position
                auto_tp = false
                # Total span of the teleportation area in blocks (centered at 0,0)
                tp_range = 1920
                """;
    }

    public boolean isProxy() {
        return isProxy;
    }

    public int workerId() {
        return workerId;
    }

    public boolean logTickTime() {
        return logTickTime;
    }

    public int workerSize() {
        return workerSize;
    }

    public int regionSize() {
        return regionSize;
    }

    public boolean useArbiter() {
        return useArbiter;
    }

    public String arbiterAddr() {
        return arbiterAddr;
    }

    public int thisPort() {
        return thisPort;
    }

    public List<WorkerEndpoint> connections() {
        return connections;
    }

    public boolean autoTp() {
        return autoTp;
    }

    public int tpRange() {
        return tpRange;
    }

    public record WorkerEndpoint(int workerId, String host, int port) {
        public static WorkerEndpoint parse(String raw) {
            String trimmed = raw.trim();
            int lastColon = trimmed.lastIndexOf(':');
            if (lastColon <= 0) {
                throw new IllegalArgumentException("Invalid worker endpoint (expected ip:port:worker_id): " + raw);
            }
            int workerId = Integer.parseInt(trimmed.substring(lastColon + 1).trim());
            String hostPort = trimmed.substring(0, lastColon);
            int portColon = hostPort.lastIndexOf(':');
            if (portColon <= 0) {
                throw new IllegalArgumentException("Invalid worker endpoint (expected ip:port:worker_id): " + raw);
            }
            String host = hostPort.substring(0, portColon).trim();
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            int port = Integer.parseInt(hostPort.substring(portColon + 1).trim());
            if (workerId < 1 || port < 1 || port > 65535 || host.isEmpty()) {
                throw new IllegalArgumentException("Out-of-range worker endpoint values: " + raw);
            }
            return new WorkerEndpoint(workerId, host, port);
        }
    }
}
