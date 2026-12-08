package io.github.chengxixian.dsl.worker;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import io.github.chengxixian.dsl.mixin.ChunkMapAccessor;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import io.github.chengxixian.dsl.protocol.proxybound.*;
import io.github.chengxixian.dsl.protocol.serverbound.*;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Single top-level Netty handler on a Worker accepting the Proxy tunnel connection for MC 26.3.
 * Demultiplexes {@link SbWrapperPacket} frames to per-player virtual {@link ProxyPlayerConnection}s,
 * manages {@link ChunkLoadingFakePlayer}s, entity transfers, time sync, and global chat
 * (Thesis Sections 4.4.3, 4.4.7-4.4.11).
 */
public final class WorkerListenerImpl extends SimpleChannelInboundHandler<DslPacket<ServerboundInternalListener>>
        implements ServerboundInternalListener {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final MinecraftServer server;
    private final LocalPlayerList localPlayerList;

    private final Map<UUID, ProxyPlayerConnection> virtualConnections = new ConcurrentHashMap<>();
    private final Map<UUID, Queue<Packet<? super ServerGamePacketListener>>> earlyPacketBuffer = new ConcurrentHashMap<>();
    private final Map<UUID, ChunkLoadingFakePlayer> localFakePlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Set<Integer>> trackedFakeWorkersByRealPlayer = new ConcurrentHashMap<>();
    private final Set<UUID> migratingOutPlayers = ConcurrentHashMap.newKeySet();

    private volatile Channel tunnelChannel;

    public WorkerListenerImpl(MinecraftServer server, LocalPlayerList localPlayerList) {
        this.server = server;
        this.localPlayerList = localPlayerList;
        localPlayerList.setWorkerListener(this);
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        super.channelActive(ctx);
        this.tunnelChannel = ctx.channel();
        LOGGER.info("Worker {} accepted Proxy tunnel from {}", DslConfig.get().workerId(), ctx.channel().remoteAddress());
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        LOGGER.warn("Worker {} lost Proxy tunnel", DslConfig.get().workerId());
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        LOGGER.error("Exception on Worker {} tunnel", DslConfig.get().workerId(), cause);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DslPacket<ServerboundInternalListener> msg) {
        msg.handle(this);
    }

    public Channel tunnelChannel() {
        return tunnelChannel;
    }

    public void registerVirtualConnection(UUID uuid, ProxyPlayerConnection conn) {
        virtualConnections.put(uuid, conn);
    }

    public void unregisterVirtualConnection(UUID uuid) {
        virtualConnections.remove(uuid);
        earlyPacketBuffer.remove(uuid);
    }

    public boolean isMigrating(UUID uuid) {
        return migratingOutPlayers.contains(uuid);
    }

    public boolean markMigratingIfAbsent(UUID uuid) {
        return migratingOutPlayers.add(uuid);
    }

    public void clearMigrating(UUID uuid) {
        migratingOutPlayers.remove(uuid);
    }

    public List<Integer> activeFakeWorkersList(UUID realPlayerUuid) {
        Set<Integer> set = trackedFakeWorkersByRealPlayer.get(realPlayerUuid);
        return set == null ? List.of() : new ArrayList<>(set);
    }

    public void seedTrackedFakeWorkers(UUID realPlayerUuid, List<Integer> fakeWorkers) {
        Set<Integer> set = ConcurrentHashMap.newKeySet();
        for (int w : fakeWorkers) {
            if (w != DslConfig.get().workerId()) {
                set.add(w);
            }
        }
        trackedFakeWorkersByRealPlayer.put(realPlayerUuid, set);
    }

    public void clearTrackedFakeWorkers(UUID realPlayerUuid) {
        trackedFakeWorkersByRealPlayer.remove(realPlayerUuid);
    }

    public int realPlayerCount() {
        return localPlayerList.getPlayerCount();
    }

    public int fakePlayerCount() {
        return localFakePlayers.size();
    }

    public void tickVirtualConnections() {
        for (ProxyPlayerConnection conn : virtualConnections.values()) {
            conn.tick();
        }
    }

    public void tickFakePlayers() {
        for (ChunkLoadingFakePlayer fake : localFakePlayers.values()) {
            if (fake.connection != null) {
                fake.connection.chunkSender.sendNextChunks(fake);
            }
        }
    }

    public void flushEarlyPackets(UUID uuid, ProxyPlayerConnection conn) {
        Queue<Packet<? super ServerGamePacketListener>> queue = earlyPacketBuffer.remove(uuid);
        if (queue == null) {
            return;
        }
        Packet<? super ServerGamePacketListener> pkt;
        while ((pkt = queue.poll()) != null) {
            dispatchToVirtualListener(conn, pkt);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void dispatchToVirtualListener(ProxyPlayerConnection conn, Packet<? super ServerGamePacketListener> pkt) {
        if (conn.getPacketListener() instanceof ServerGamePacketListener listener && listener.shouldHandleMessage(pkt)) {
            try {
                ((Packet) pkt).handle(listener);
            } catch (net.minecraft.server.RunningOnDifferentThreadException ignored) {
                // PacketUtils.ensureRunningOnSameThread rescheduled it onto server thread if invoked off-thread.
            }
        }
    }

    public void reconcileExternalFakePlayers(ServerPlayer player) {
        if (tunnelChannel == null || !tunnelChannel.isActive()) {
            return;
        }
        UUID uuid = player.getUUID();
        int viewDist = ((ChunkMapAccessor) player.level().getChunkSource().chunkMap)
                .dsl$getPlayerViewDistance(player);
        Set<Integer> needed = DomainPartitioner.getVisibleExternalWorkers(
                player.chunkPosition().x(), player.chunkPosition().z(), viewDist);
        Set<Integer> current = trackedFakeWorkersByRealPlayer.computeIfAbsent(uuid, ignored -> ConcurrentHashMap.newKeySet());

        List<Integer> toAdd = new ArrayList<>();
        for (int w : needed) {
            if (!current.contains(w)) {
                toAdd.add(w);
                current.add(w);
            }
        }

        List<Integer> toRemove = new ArrayList<>();
        for (int w : current) {
            if (!needed.contains(w)) {
                toRemove.add(w);
            }
        }
        toRemove.forEach(current::remove);

        List<Integer> toMove = new ArrayList<>();
        for (int w : current) {
            if (!toAdd.contains(w)) {
                toMove.add(w);
            }
        }

        byte connType = player.connection.getConnection() instanceof ProxyPlayerConnection pc
                ? pc.connectionTypeId() : (byte) 0;

        if (!toAdd.isEmpty()) {
            tunnelChannel.writeAndFlush(new PbFakePlayerLoginFanoutPacket(
                    uuid,
                    player.getGameProfile(),
                    player.level().dimension(),
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    viewDist,
                    connType,
                    toAdd
            ));
        }
        if (!toMove.isEmpty()) {
            tunnelChannel.writeAndFlush(new PbFakePlayerMoveFanoutPacket(
                    uuid,
                    player.level().dimension(),
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    toMove
            ));
        }
        if (!toRemove.isEmpty()) {
            tunnelChannel.writeAndFlush(new PbFakePlayerDisconnectFanoutPacket(uuid, true, toRemove));
        }
    }

    public void sendFakePlayerDisconnectAllForRealPlayer(UUID uuid) {
        Set<Integer> active = trackedFakeWorkersByRealPlayer.remove(uuid);
        if (active != null && !active.isEmpty() && tunnelChannel != null && tunnelChannel.isActive()) {
            tunnelChannel.writeAndFlush(new PbFakePlayerDisconnectFanoutPacket(
                    uuid, true, new ArrayList<>(active)));
        }
    }

    public void spawnFakePlayer(
            UUID uuid,
            GameProfile profile,
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            int viewDistance,
            byte connectionTypeId,
            Channel ch
    ) {
        if (localFakePlayers.containsKey(uuid)) {
            moveFakePlayer(uuid, dimension, x, y, z);
            return;
        }
        ServerLevel level = Optional.ofNullable(server.getLevel(dimension)).orElse(server.overworld());
        ConnectionType connType = GamePacketCodec.fromByte(connectionTypeId);
        ProxyPlayerConnection fakeConn = new ProxyPlayerConnection(uuid, connectionTypeId, ch, true);
        ClientInformation fakeInfo = new ClientInformation(
                "en_us",
                Math.max(2, viewDistance),
                ChatVisiblity.FULL,
                true,
                0,
                HumanoidArm.RIGHT,
                false,
                false,
                ParticleStatus.ALL
        );
        ChunkLoadingFakePlayer fake = new ChunkLoadingFakePlayer(server, level, profile, fakeInfo);
        fake.setPosRaw(x, y, z);
        CommonListenerCookie cookie = new CommonListenerCookie(
                profile, 0, fakeInfo, false, connType);
        fake.connection = new ServerGamePacketListenerImpl(server, fakeConn, fake, cookie);
        localFakePlayers.put(uuid, fake);
        ((ChunkMapAccessor) level.getChunkSource().chunkMap).dsl$updatePlayerStatus(fake, true);
        LOGGER.debug("Spawned ChunkLoadingFakePlayer {} on Worker {} at ({}, {}, {})",
                uuid, DslConfig.get().workerId(), x, y, z);
    }

    public void moveFakePlayer(UUID uuid, ResourceKey<Level> dimension, double x, double y, double z) {
        ChunkLoadingFakePlayer fake = localFakePlayers.get(uuid);
        if (fake == null) {
            return;
        }
        ServerLevel targetLevel = Optional.ofNullable(server.getLevel(dimension)).orElse(server.overworld());
        if (fake.level() != targetLevel) {
            ((ChunkMapAccessor) fake.level().getChunkSource().chunkMap).dsl$updatePlayerStatus(fake, false);
            fake.setServerLevel(targetLevel);
            fake.setPosRaw(x, y, z);
            ((ChunkMapAccessor) targetLevel.getChunkSource().chunkMap).dsl$updatePlayerStatus(fake, true);
        } else {
            fake.setPosRaw(x, y, z);
            targetLevel.getChunkSource().chunkMap.move(fake);
        }
    }

    public void destroyFakePlayer(UUID uuid, boolean suppressForgetChunks) {
        ChunkLoadingFakePlayer fake = localFakePlayers.remove(uuid);
        if (fake == null) {
            return;
        }
        if (fake.connection != null && fake.connection.getConnection() instanceof ProxyPlayerConnection pc) {
            pc.setSuppressForgetChunks(suppressForgetChunks);
        }
        ((ChunkMapAccessor) fake.level().getChunkSource().chunkMap).dsl$updatePlayerStatus(fake, false);
        LOGGER.debug("Destroyed ChunkLoadingFakePlayer {} on Worker {} (suppressForget={})",
                uuid, DslConfig.get().workerId(), suppressForgetChunks);
    }

    // ---- ServerboundInternalListener callbacks (dispatched to server main thread) ----

    @Override
    public void handleWrapper(SbWrapperPacket packet) {
        Packet<? super ServerGamePacketListener> inner = packet.decodePayload();
        server.execute(() -> {
            ProxyPlayerConnection conn = virtualConnections.get(packet.playerUuid());
            if (conn == null || !conn.isConnected()) {
                earlyPacketBuffer
                        .computeIfAbsent(packet.playerUuid(), ignored -> new ArrayDeque<>())
                        .add(inner);
                return;
            }
            dispatchToVirtualListener(conn, inner);
        });
    }

    @Override
    public void handlePlayerInit(SbPlayerInitPacket packet) {
        Channel ch = this.tunnelChannel;
        server.execute(() -> localPlayerList.handlePlayerInit(packet, ch));
    }

    @Override
    public void handlePlayerDisconnect(SbPlayerDisconnectPacket packet) {
        server.execute(() -> localPlayerList.handlePlayerDisconnect(packet.playerUuid()));
    }

    @Override
    public void handleFakePlayerLogin(SbFakePlayerLoginPacket packet) {
        Channel ch = this.tunnelChannel;
        server.execute(() -> spawnFakePlayer(
                packet.playerUuid(),
                packet.profile(),
                packet.dimension(),
                packet.x(),
                packet.y(),
                packet.z(),
                packet.viewDistance(),
                packet.connectionTypeId(),
                ch
        ));
    }

    @Override
    public void handleFakePlayerMove(SbFakePlayerMovePacket packet) {
        server.execute(() -> moveFakePlayer(
                packet.playerUuid(), packet.dimension(), packet.x(), packet.y(), packet.z()));
    }

    @Override
    public void handleFakePlayerDisconnect(SbFakePlayerDisconnectPacket packet) {
        server.execute(() -> destroyFakePlayer(packet.playerUuid(), !packet.sendForgetChunks()));
    }

    @Override
    public void handlePlayerTransfer(SbPlayerTransferPacket packet) {
        Channel ch = this.tunnelChannel;
        server.execute(() -> localPlayerList.placeTransferredPlayer(packet, ch));
    }

    @Override
    public void handleCompleteTransfer(SbCompleteTransferPacket packet) {
        Channel ch = this.tunnelChannel;
        server.execute(() -> localPlayerList.completeOutgoingTransfer(packet, ch));
    }

    @Override
    public void handleEntityTransfer(SbEntityTransferPacket packet) {
        server.execute(() -> {
            ServerLevel level = Optional.ofNullable(server.getLevel(packet.dimension()))
                    .orElse(server.overworld());
            CompoundTag nbt = packet.entityData();
            Entity restored;
            try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(() -> "dsl:entity_transfer", LOGGER)) {
                restored = EntityType.loadEntityRecursive(
                        TagValueInput.create(reporter, level.registryAccess(), nbt),
                        level,
                        EntitySpawnReason.LOAD,
                        entity -> {
                            entity.setId(packet.entityId());
                            entity.setPos(packet.x(), packet.y(), packet.z());
                            entity.setDeltaMovement(packet.dx(), packet.dy(), packet.dz());
                            entity.setYRot(packet.yRot());
                            entity.setXRot(packet.xRot());
                            return level.addWithUUID(entity) ? entity : null;
                        }
                );
            }
            if (restored != null) {
                LOGGER.debug("Worker {} received transferred entity {} (id={})",
                        DslConfig.get().workerId(), restored.getType().getDescriptionId(), restored.getId());
            }
        });
    }

    @Override
    public void handleReqSyncTime(SbReqSyncTimePacket packet) {
        server.execute(() -> {
            var overworldClock = server.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
            long clockTicks = server.clockManager().getInstance(overworldClock).totalTicks();
            Map<String, TimeSnapshot> times = new HashMap<>();
            for (ServerLevel level : server.getAllLevels()) {
                times.put(
                        level.dimension().identifier().toString(),
                        new TimeSnapshot(level.getGameTime(), clockTicks)
                );
            }
            Channel ch = this.tunnelChannel;
            if (ch != null && ch.isActive()) {
                ch.writeAndFlush(new PbSyncTimeResponsePacket(
                        packet.requestId(), DslConfig.get().workerId(), times));
            }
        });
    }

    @Override
    public void handleSetTime(SbSetTimePacket packet) {
        server.execute(() -> {
            TimeSnapshot overworldSnap = packet.dimensionTimes().get(Level.OVERWORLD.identifier().toString());
            if (overworldSnap != null) {
                var overworldClock = server.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
                server.clockManager().setTotalTicks(overworldClock, overworldSnap.dayTime());
            }
            ClientboundSetTimePacket fullSync = server.clockManager().createFullSyncPacket();
            for (ServerLevel level : server.getAllLevels()) {
                TimeSnapshot snap = packet.dimensionTimes().get(level.dimension().identifier().toString());
                if (snap != null && level.getLevelData() instanceof ServerLevelData levelData) {
                    levelData.setGameTime(snap.gameTime());
                }
                for (ServerPlayer player : level.players()) {
                    if (!(player instanceof ChunkLoadingFakePlayer)) {
                        player.connection.send(fullSync);
                    }
                }
            }
        });
    }

    @Override
    public void handleGlobalChat(SbGlobalChatPacket packet) {
        server.execute(() -> {
            ClientboundSystemChatPacket sysChat = new ClientboundSystemChatPacket(packet.formattedMessage(), false);
            for (ServerPlayer player : localPlayerList.getPlayers()) {
                if (!(player instanceof ChunkLoadingFakePlayer)) {
                    player.connection.send(sysChat);
                }
            }
        });
    }
}
