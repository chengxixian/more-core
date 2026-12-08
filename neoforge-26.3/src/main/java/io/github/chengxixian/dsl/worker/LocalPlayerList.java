package io.github.chengxixian.dsl.worker;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.mixin.ChunkMapAccessor;
import io.github.chengxixian.dsl.mixin.PlayerListAccessor;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.proxybound.PbPlayerReadyPacket;
import io.github.chengxixian.dsl.protocol.proxybound.PbPlayerTransferAckPacket;
import io.github.chengxixian.dsl.protocol.serverbound.SbCompleteTransferPacket;
import io.github.chengxixian.dsl.protocol.serverbound.SbPlayerInitPacket;
import io.github.chengxixian.dsl.protocol.serverbound.SbPlayerTransferPacket;
import io.netty.channel.Channel;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.PlayerDataStorage;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.UUID;

/**
 * Worker-side {@link DedicatedPlayerList} handling local logins and silent
 * cross-Worker player handoffs for MC 26.3 (Thesis Sections 4.4.6 and 4.4.9).
 */
public final class LocalPlayerList extends DedicatedPlayerList {
    private static final Logger LOGGER = LogUtils.getLogger();

    private WorkerListenerImpl workerListener;

    public LocalPlayerList(
            DedicatedServer server,
            LayeredRegistryAccess<RegistryLayer> registries,
            PlayerDataStorage playerIo
    ) {
        super(server, registries, playerIo);
    }

    public void setWorkerListener(WorkerListenerImpl workerListener) {
        this.workerListener = workerListener;
    }

    public void handlePlayerInit(SbPlayerInitPacket pkt, Channel tunnelChannel) {
        GameProfile profile = pkt.profile();
        UUID uuid = profile.id();
        ConnectionType connType = GamePacketCodec.fromByte(pkt.connectionTypeId());

        if (workerListener != null) {
            workerListener.destroyFakePlayer(uuid, true);
        }

        ProxyPlayerConnection virtualConn = new ProxyPlayerConnection(
                uuid, pkt.connectionTypeId(), tunnelChannel, false);

        ServerLevel overworld = getServer().overworld();
        ServerPlayer player = new ServerPlayer(getServer(), overworld, profile, pkt.clientInfo());
        Optional<CompoundTag> loaded = this.loadPlayerData(player.nameAndId());
        if (loaded.isPresent()) {
            try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(player.problemPath(), LOGGER)) {
                player.load(TagValueInput.create(reporter, getServer().registryAccess(), loaded.get()));
            }
        }

        if (pkt.hasOverridePos()) {
            int bx = (int) Math.floor(pkt.overrideX());
            int bz = (int) Math.floor(pkt.overrideZ());
            int surfaceY = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            double spawnY = Math.max(overworld.getMinY() + 2, Math.max(surfaceY + 1, pkt.overrideY()));
            player.setPos(pkt.overrideX(), spawnY, pkt.overrideZ());
        } else if (loaded.isEmpty()) {
            var spawn = overworld.getRespawnData().pos();
            int surfaceY = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
            double spawnY = Math.max(overworld.getMinY() + 2, Math.max(surfaceY + 1, spawn.getY()));
            player.setPos(spawn.getX() + 0.5, spawnY, spawn.getZ() + 0.5);
        }

        CommonListenerCookie cookie = new CommonListenerCookie(
                profile, pkt.latency(), pkt.clientInfo(), pkt.transferred(), connType);

        if (workerListener != null) {
            workerListener.registerVirtualConnection(uuid, virtualConn);
        }

        placeNewPlayer(virtualConn, player, cookie);

        if (pkt.hasOverridePos()) {
            player.teleportTo(pkt.overrideX(), player.getY(), pkt.overrideZ());
        }

        if (workerListener != null) {
            workerListener.reconcileExternalFakePlayers(player);
            workerListener.flushEarlyPackets(uuid, virtualConn);
            tunnelChannel.writeAndFlush(new PbPlayerReadyPacket(uuid, DslConfig.get().workerId(), player.getId()));
        }
        LOGGER.info("Worker {} initialized real player {} ({}) with entityId {}",
                DslConfig.get().workerId(), profile.name(), uuid, player.getId());
    }

    public void placeTransferredPlayer(SbPlayerTransferPacket pkt, Channel tunnelChannel) {
        GameProfile profile = pkt.profile();
        UUID uuid = profile.id();
        ConnectionType connType = GamePacketCodec.fromByte(pkt.connectionTypeId());

        if (workerListener != null) {
            workerListener.destroyFakePlayer(uuid, true);
        }

        ServerLevel targetLevel = Optional.ofNullable(getServer().getLevel(pkt.dimension()))
                .orElse(getServer().overworld());

        ProxyPlayerConnection virtualConn = new ProxyPlayerConnection(
                uuid, pkt.connectionTypeId(), tunnelChannel, false);
        ServerPlayer player = new ServerPlayer(getServer(), targetLevel, profile, pkt.clientInfo());
        player.setServerLevel(targetLevel);
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(player.problemPath(), LOGGER)) {
            player.load(TagValueInput.create(reporter, getServer().registryAccess(), pkt.playerData()));
        }
        player.setId(pkt.entityId());

        CommonListenerCookie cookie = new CommonListenerCookie(
                profile, 0, pkt.clientInfo(), false, connType);
        ServerGamePacketListenerImpl gameListener = new ServerGamePacketListenerImpl(
                getServer(), virtualConn, player, cookie);
        virtualConn.setupInboundProtocol(
                GameProtocols.SERVERBOUND_TEMPLATE.bind(
                        RegistryFriendlyByteBuf.decorator(getServer().registryAccess(), connType),
                        gameListener),
                gameListener
        );
        gameListener.resetPosition();
        gameListener.markClientLoaded();

        PlayerListAccessor accessor = (PlayerListAccessor) (Object) this;
        accessor.dsl$getMutablePlayers().add(player);
        accessor.dsl$getPlayersByUUID().put(uuid, player);

        if (workerListener != null) {
            workerListener.registerVirtualConnection(uuid, virtualConn);
        }

        targetLevel.addNewPlayer(player);
        this.save(player);

        virtualConn.send(new ClientboundSetChunkCacheCenterPacket(
                player.chunkPosition().x(), player.chunkPosition().z()));
        ((ChunkMapAccessor) targetLevel.getChunkSource().chunkMap).dsl$updateChunkTracking(player);

        if (workerListener != null) {
            workerListener.seedTrackedFakeWorkers(uuid, pkt.activeFakeWorkers());
            workerListener.reconcileExternalFakePlayers(player);
            workerListener.flushEarlyPackets(uuid, virtualConn);
        }

        int viewDist = ((ChunkMapAccessor) targetLevel.getChunkSource().chunkMap).dsl$getPlayerViewDistance(player);
        tunnelChannel.writeAndFlush(new PbPlayerTransferAckPacket(
                uuid,
                pkt.sourceWorkerId(),
                DslConfig.get().workerId(),
                true,
                targetLevel.dimension(),
                player.getX(),
                player.getY(),
                player.getZ(),
                viewDist
        ));
        LOGGER.info("Worker {} accepted transferred player {} ({}) from Worker {} at ({}, {}, {})",
                DslConfig.get().workerId(), profile.name(), uuid, pkt.sourceWorkerId(),
                player.getX(), player.getY(), player.getZ());
    }

    public void completeOutgoingTransfer(SbCompleteTransferPacket pkt, Channel tunnelChannel) {
        UUID uuid = pkt.playerUuid();
        ServerPlayer player = getPlayer(uuid);
        if (player == null) {
            return;
        }

        this.save(player);
        if (player.connection.getConnection() instanceof ProxyPlayerConnection proxyConn) {
            proxyConn.setSilentDetachMode(true);
        }

        ServerLevel level = player.level();
        player.stopRiding();
        level.removePlayerImmediately(player, Entity.RemovalReason.CHANGED_DIMENSION);
        player.getAdvancements().clearTriggers();

        PlayerListAccessor accessor = (PlayerListAccessor) (Object) this;
        accessor.dsl$getMutablePlayers().remove(player);
        if (accessor.dsl$getPlayersByUUID().get(uuid) == player) {
            accessor.dsl$getPlayersByUUID().remove(uuid);
        }

        if (workerListener != null) {
            workerListener.unregisterVirtualConnection(uuid);
            workerListener.clearMigrating(uuid);
            workerListener.clearTrackedFakeWorkers(uuid);
            if (pkt.keepFakeOnSource()) {
                workerListener.spawnFakePlayer(
                        uuid,
                        player.getGameProfile(),
                        pkt.dimension(),
                        pkt.x(),
                        pkt.y(),
                        pkt.z(),
                        pkt.viewDistance(),
                        player.connection.getConnection() instanceof ProxyPlayerConnection pc
                                ? pc.connectionTypeId() : (byte) 0,
                        tunnelChannel
                );
            }
        }
        LOGGER.info("Worker {} detached migrated player {} -> Worker {} (keepFake={})",
                DslConfig.get().workerId(), uuid, pkt.targetWorkerId(), pkt.keepFakeOnSource());
    }

    public void handlePlayerDisconnect(UUID uuid) {
        ServerPlayer player = getPlayer(uuid);
        if (player != null) {
            remove(player);
        }
        if (workerListener != null) {
            workerListener.unregisterVirtualConnection(uuid);
            workerListener.clearMigrating(uuid);
            workerListener.sendFakePlayerDisconnectAllForRealPlayer(uuid);
        }
    }
}
