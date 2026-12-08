package io.github.chengxixian.dsl.server;

import com.mojang.datafixers.DataFixer;
import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.arbiter.ArbiterClient;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.config.DslConfig.WorkerEndpoint;
import io.github.chengxixian.dsl.core.domain.EntityIdAllocator;
import io.github.chengxixian.dsl.core.metrics.TickMetricsLogger;
import io.github.chengxixian.dsl.mixin.EntityAccessor;
import io.github.chengxixian.dsl.mixin.MinecraftServerAccessor;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.proxy.ProxyPlayerStore;
import io.github.chengxixian.dsl.proxy.RemotePlayerList;
import io.github.chengxixian.dsl.proxy.Router;
import io.github.chengxixian.dsl.worker.BorderEventHandler;
import io.github.chengxixian.dsl.worker.LocalPlayerList;
import io.github.chengxixian.dsl.worker.WorkerListenerImpl;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import net.minecraft.server.jsonrpc.ManagementServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Custom {@link DedicatedServer} bootstrapped by {@code MainMixin} (Thesis Chapter 5) for MC 26.3.
 * Configures the current JVM as either the Master Proxy node ({@link Router} + {@link RemotePlayerList})
 * or a Sharded Worker node ({@link LocalPlayerList} + {@link WorkerListenerImpl} + {@link EntityIdAllocator}).
 */
public final class CustomDedicatedServer extends DedicatedServer {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final DslConfig dslConfig;
    private Router router;
    private WorkerListenerImpl workerListener;
    private BorderEventHandler borderEventHandler;
    private TickMetricsLogger metricsLogger;

    public CustomDedicatedServer(
            Thread serverThread,
            LevelStorageSource.LevelStorageAccess storageSource,
            PackRepository packRepository,
            WorldStem worldStem,
            Optional<GameRules> gameRules,
            DedicatedServerSettings settings,
            DataFixer fixerUpper,
            Services services,
            @Nullable ManagementServer jsonRpcServer,
            NotificationManager notificationManager
    ) {
        super(serverThread, storageSource, packRepository, worldStem, gameRules, settings,
                fixerUpper, services, jsonRpcServer, notificationManager);
        this.dslConfig = DslConfig.loadOrCreateDefault();
        ((MinecraftServerAccessor) (Object) this).dsl$setConnection(
                new CustomServerConnectionListener(this, () -> this.workerListener));
        if (!dslConfig.isProxy()) {
            EntityIdAllocator.initializeCounter(
                    EntityAccessor.dsl$getEntityCounter(),
                    dslConfig.workerId(),
                    dslConfig.workerSize()
            );
            LOGGER.info("Initialized DSL Worker {} / {} (regionSize={}, rangeStart={})",
                    dslConfig.workerId(),
                    dslConfig.workerSize(),
                    dslConfig.regionSize(),
                    EntityIdAllocator.rangeStart(dslConfig.workerId(), dslConfig.workerSize()));
        } else {
            LOGGER.info("Initialized DSL Master Proxy (workerSize={}, regionSize={}, useArbiter={})",
                    dslConfig.workerSize(),
                    dslConfig.regionSize(),
                    dslConfig.useArbiter());
        }
    }

    public DslConfig dslConfig() {
        return dslConfig;
    }

    public Router router() {
        return router;
    }

    public WorkerListenerImpl workerListener() {
        return workerListener;
    }

    @Override
    public void setPlayerList(PlayerList list) {
        if (list instanceof DedicatedPlayerList && !(list instanceof RemotePlayerList) && !(list instanceof LocalPlayerList)) {
            if (dslConfig.isProxy()) {
                ProxyPlayerStore store = new ProxyPlayerStore(this.playerDataStorage.getPlayerDir().toPath());
                this.router = new Router(this, store);
                super.setPlayerList(new RemotePlayerList(this, this.registries(), this.playerDataStorage, this.router));
                return;
            } else {
                LocalPlayerList localList = new LocalPlayerList(this, this.registries(), this.playerDataStorage);
                this.workerListener = new WorkerListenerImpl(this, localList);
                this.borderEventHandler = new BorderEventHandler(this.workerListener);
                NeoForge.EVENT_BUS.register(this.borderEventHandler);
                super.setPlayerList(localList);
                return;
            }
        }
        super.setPlayerList(list);
    }

    @Override
    public boolean initServer() throws IOException {
        GamePacketCodec.bind(this.registryAccess());

        if (!dslConfig.isProxy()) {
            if (dslConfig.useArbiter()) {
                ArbiterClient arbiter = new ArbiterClient(dslConfig.arbiterAddr());
                String host = getLocalIp().isEmpty() ? "127.0.0.1" : getLocalIp();
                int assigned = arbiter.registerWorker(dslConfig.workerId(), host, dslConfig.thisPort());
                this.setPort(assigned);
            } else if (dslConfig.thisPort() > 0) {
                this.setPort(dslConfig.thisPort());
            }
        } else if (dslConfig.thisPort() > 0) {
            this.setPort(dslConfig.thisPort());
        }

        boolean ok = super.initServer();
        if (!ok) {
            return false;
        }

        if (dslConfig.isProxy()) {
            List<WorkerEndpoint> endpoints = dslConfig.useArbiter()
                    ? new ArbiterClient(dslConfig.arbiterAddr())
                            .awaitAllWorkers(dslConfig.workerSize(), Duration.ofSeconds(120))
                    : dslConfig.connections();
            this.router.connectAll(endpoints);
        } else if (dslConfig.logTickTime()) {
            this.metricsLogger = TickMetricsLogger.forWorker(dslConfig.workerId());
        }

        return true;
    }

    @Override
    public void tickServer(BooleanSupplier hasTimeLeft) {
        long startNanos = System.nanoTime();
        super.tickServer(hasTimeLeft);

        if (dslConfig.isProxy()) {
            if (router != null) {
                router.tick();
            }
            return;
        }

        if (workerListener != null) {
            workerListener.tickVirtualConnections();
            workerListener.tickFakePlayers();
        }

        if (metricsLogger != null) {
            double msptMs = (System.nanoTime() - startNanos) / 1_000_000.0;
            int loadedChunks = 0;
            for (ServerLevel level : getAllLevels()) {
                loadedChunks += level.getChunkSource().getLoadedChunksCount();
            }
            int realPlayers = workerListener != null ? workerListener.realPlayerCount() : getPlayerCount();
            int fakePlayers = workerListener != null ? workerListener.fakePlayerCount() : 0;
            metricsLogger.recordTick(getTickCount(), msptMs, loadedChunks, realPlayers, fakePlayers);
        }
    }

    @Override
    public void stopServer() {
        if (router != null) {
            router.shutdown();
        }
        if (metricsLogger != null) {
            metricsLogger.close();
            metricsLogger = null;
        }
        if (borderEventHandler != null) {
            NeoForge.EVENT_BUS.unregister(borderEventHandler);
            borderEventHandler = null;
        }
        super.stopServer();
    }
}
