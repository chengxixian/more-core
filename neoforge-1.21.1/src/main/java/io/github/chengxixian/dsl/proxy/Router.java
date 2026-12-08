package io.github.chengxixian.dsl.proxy;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig.WorkerEndpoint;
import io.github.chengxixian.dsl.core.proxy.RouterState;
import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator;
import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import io.github.chengxixian.dsl.protocol.proxybound.*;
import io.github.chengxixian.dsl.protocol.serverbound.*;
import io.netty.channel.nio.NioEventLoopGroup;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central Proxy router maintaining client connections, Worker tunnels, per-player route mappings,
 * FIFO migration buffers, FakePlayer fanout, global chat broadcast, and max-time consensus
 * (Thesis Sections 4.4.4, 4.4.8-4.4.11).
 */
public final class Router {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TIME_SYNC_INTERVAL_TICKS = 20;

    private final MinecraftServer server;
    private final ProxyPlayerStore playerStore;
    private final NioEventLoopGroup tunnelGroup = new NioEventLoopGroup(
            2,
            new ThreadFactoryBuilder().setNameFormat("DSL-Proxy-Tunnel-%d").setDaemon(true).build()
    );

    private final Map<UUID, Connection> playerConnections = new ConcurrentHashMap<>();
    private final Map<UUID, Byte> playerConnectionTypes = new ConcurrentHashMap<>();
    private final Map<Integer, WorkerTunnel> workerTunnels = new ConcurrentHashMap<>();
    private final Map<UUID, ProxyPlayerStore.SavedLocation> lastKnownLocations = new ConcurrentHashMap<>();
    private final RouterState<Packet<? super ServerGamePacketListener>> routerState = new RouterState<>();
    private final TimeSyncCoordinator timeSyncCoordinator = new TimeSyncCoordinator();

    private int tickCounter = 0;

    public Router(MinecraftServer server, ProxyPlayerStore playerStore) {
        this.server = server;
        this.playerStore = playerStore;
    }

    public ProxyPlayerStore playerStore() {
        return playerStore;
    }

    public void connectAll(List<WorkerEndpoint> endpoints) {
        for (WorkerEndpoint endpoint : endpoints) {
            WorkerTunnel tunnel = new WorkerTunnel(endpoint, this);
            tunnel.connectBlocking(tunnelGroup, 30_000L);
            workerTunnels.put(endpoint.workerId(), tunnel);
        }
        LOGGER.info("Proxy connected all {} worker tunnels", workerTunnels.size());
    }

    public void registerClient(UUID uuid, Connection connection, int initialWorkerId, byte connectionTypeId) {
        playerConnections.put(uuid, connection);
        playerConnectionTypes.put(uuid, connectionTypeId);
        routerState.registerPlayer(uuid, initialWorkerId);
    }

    public void sendToWorker(int workerId, DslPacket<ServerboundInternalListener> packet) {
        WorkerTunnel tunnel = workerTunnels.get(workerId);
        if (tunnel != null) {
            tunnel.send(packet);
        } else {
            LOGGER.warn("No WorkerTunnel registered for worker {}", workerId);
        }
    }

    public void broadcastToAllWorkers(DslPacket<ServerboundInternalListener> packet) {
        for (WorkerTunnel tunnel : workerTunnels.values()) {
            tunnel.send(packet);
        }
    }

    public void forwardToWorker(UUID uuid, Packet<? super ServerGamePacketListener> packet) {
        int workerId = routerState.resolveDestinationOrBuffer(uuid, packet);
        if (workerId == -1) {
            // Buffered in FIFO order during active transfer
            return;
        }
        if (workerId < 1) {
            return;
        }
        byte connType = playerConnectionTypes.getOrDefault(uuid, (byte) 0);
        sendToWorker(workerId, SbWrapperPacket.wrap(uuid, connType, packet));
    }

    public void returnToClient(PbWrapperPacket wrapper) {
        Connection conn = playerConnections.get(wrapper.playerUuid());
        if (conn == null || !conn.isConnected()) {
            return;
        }
        try {
            Packet<? super ClientGamePacketListener> inner = wrapper.decodePayload();
            conn.send(inner);
        } catch (Exception e) {
            LOGGER.error("Failed to decode/forward clientbound packet for {}", wrapper.playerUuid(), e);
        }
    }

    public void onPlayerReady(UUID uuid, int workerId) {
        LOGGER.debug("Player {} ready on Worker {}", uuid, workerId);
    }

    public void updateLocation(UUID uuid, ProxyPlayerStore.SavedLocation location) {
        lastKnownLocations.put(uuid, location);
    }

    public void beginPlayerTransfer(PbPlayerTransferRequestPacket req) {
        UUID uuid = req.playerUuid();
        LOGGER.info("Starting player transfer {} : Worker {} -> Worker {}",
                uuid, req.sourceWorkerId(), req.targetWorkerId());
        routerState.beginTransfer(uuid);
        sendToWorker(req.targetWorkerId(), new SbPlayerTransferPacket(
                req.profile(),
                req.clientInfo(),
                req.connectionTypeId(),
                req.entityId(),
                req.sourceWorkerId(),
                req.dimension(),
                req.playerData(),
                req.activeFakeWorkers()
        ));
    }

    public void completePlayerTransfer(PbPlayerTransferAckPacket ack) {
        UUID uuid = ack.playerUuid();
        byte connType = playerConnectionTypes.getOrDefault(uuid, (byte) 0);
        List<Packet<? super ServerGamePacketListener>> buffered = routerState.completeTransfer(uuid, ack.targetWorkerId());

        lastKnownLocations.put(uuid, new ProxyPlayerStore.SavedLocation(
                ack.targetWorkerId(), ack.dimension(), ack.x(), ack.y(), ack.z()));

        // Tell original Worker to detach real player & convert to FakePlayer for reverse view
        sendToWorker(ack.sourceWorkerId(), new SbCompleteTransferPacket(
                uuid,
                ack.targetWorkerId(),
                ack.keepFakeOnSource(),
                ack.dimension(),
                ack.x(),
                ack.y(),
                ack.z(),
                ack.viewDistance()
        ));

        // Flush any packets buffered while transfer was in flight
        for (Packet<? super ServerGamePacketListener> pkt : buffered) {
            sendToWorker(ack.targetWorkerId(), SbWrapperPacket.wrap(uuid, connType, pkt));
        }
        LOGGER.info("Completed player transfer {} -> Worker {} (replayed {} buffered packets)",
                uuid, ack.targetWorkerId(), buffered.size());
    }

    public void fanoutFakePlayerLogin(PbFakePlayerLoginFanoutPacket packet) {
        for (int targetWorker : packet.targetWorkers()) {
            sendToWorker(targetWorker, new SbFakePlayerLoginPacket(
                    packet.playerUuid(),
                    packet.profile(),
                    packet.dimension(),
                    packet.x(),
                    packet.y(),
                    packet.z(),
                    packet.viewDistance(),
                    packet.connectionTypeId()
            ));
        }
    }

    public void fanoutFakePlayerMove(PbFakePlayerMoveFanoutPacket packet) {
        for (int targetWorker : packet.targetWorkers()) {
            sendToWorker(targetWorker, new SbFakePlayerMovePacket(
                    packet.playerUuid(),
                    packet.dimension(),
                    packet.x(),
                    packet.y(),
                    packet.z()
            ));
        }
    }

    public void fanoutFakePlayerDisconnect(PbFakePlayerDisconnectFanoutPacket packet) {
        for (int targetWorker : packet.targetWorkers()) {
            sendToWorker(targetWorker, new SbFakePlayerDisconnectPacket(
                    packet.playerUuid(),
                    packet.sendForgetChunks()
            ));
        }
    }

    public void routeEntityTransfer(PbEntityTransferPacket packet) {
        sendToWorker(packet.targetWorkerId(), new SbEntityTransferPacket(
                packet.dimension(),
                packet.entityId(),
                packet.entityData(),
                packet.x(),
                packet.y(),
                packet.z(),
                packet.dx(),
                packet.dy(),
                packet.dz(),
                packet.yRot(),
                packet.xRot()
        ));
    }

    public void broadcastGlobalChat(UUID senderUuid, String senderName, String rawMessage) {
        Component formatted = Component.literal("<" + senderName + "> " + rawMessage);
        broadcastToAllWorkers(new SbGlobalChatPacket(senderUuid, senderName, formatted));
    }

    public void handleClientDisconnect(UUID uuid, DisconnectionDetails details) {
        Integer currentWorker = routerState.routeOf(uuid);
        playerConnections.remove(uuid);
        playerConnectionTypes.remove(uuid);
        routerState.removePlayer(uuid);

        ProxyPlayerStore.SavedLocation loc = lastKnownLocations.remove(uuid);
        if (loc != null) {
            playerStore.save(uuid, loc);
        } else if (currentWorker != null) {
            playerStore.save(uuid, new ProxyPlayerStore.SavedLocation(
                    currentWorker, net.minecraft.world.level.Level.OVERWORLD, 0, 64, 0));
        }

        if (currentWorker != null && currentWorker >= 1) {
            sendToWorker(currentWorker, new SbPlayerDisconnectPacket(uuid, details.reason()));
        }
    }

    public void disconnectClientFromWorker(UUID uuid, Component reason) {
        Connection conn = playerConnections.get(uuid);
        if (conn != null && conn.isConnected()) {
            server.execute(() -> {
                conn.send(new ClientboundDisconnectPacket(reason));
                conn.disconnect(reason);
            });
        }
    }

    public void tick() {
        tickCounter++;
        if (tickCounter % TIME_SYNC_INTERVAL_TICKS == 0 && !workerTunnels.isEmpty()) {
            long pending = timeSyncCoordinator.activeRequestId();
            if (pending > 0) {
                Optional<Map<String, TimeSnapshot>> partial = timeSyncCoordinator.flushPartialIfAny(pending);
                partial.ifPresent(times -> broadcastToAllWorkers(new SbSetTimePacket(times)));
            }
            long reqId = timeSyncCoordinator.beginRound(workerTunnels.keySet());
            broadcastToAllWorkers(new SbReqSyncTimePacket(reqId));
        }
    }

    public void onTimeSyncResponse(PbSyncTimeResponsePacket resp) {
        Optional<Map<String, TimeSnapshot>> agreed =
                timeSyncCoordinator.recordResponse(resp.requestId(), resp.workerId(), resp.dimensionTimes());
        agreed.ifPresent(times -> broadcastToAllWorkers(new SbSetTimePacket(times)));
    }

    public void shutdown() {
        for (WorkerTunnel tunnel : workerTunnels.values()) {
            tunnel.close();
        }
        workerTunnels.clear();
        tunnelGroup.shutdownGracefully();
    }
}
