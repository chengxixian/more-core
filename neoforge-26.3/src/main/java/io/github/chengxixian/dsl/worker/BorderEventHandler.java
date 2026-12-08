package io.github.chengxixian.dsl.worker;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import io.github.chengxixian.dsl.protocol.proxybound.PbEntityTransferPacket;
import io.github.chengxixian.dsl.protocol.proxybound.PbPlayerLocationUpdatePacket;
import io.github.chengxixian.dsl.protocol.proxybound.PbPlayerTransferRequestPacket;
import io.netty.channel.Channel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import org.slf4j.Logger;

/**
 * Listens to NeoForge {@link EntityEvent.EnteringSection} events on Workers to drive:
 * <ul>
 *     <li>Seamless real-player migration across Worker boundaries (Thesis Section 4.4.9)</li>
 *     <li>Cross-border {@link ChunkLoadingFakePlayer} login/move/disconnect (Thesis Section 4.4.7)</li>
 *     <li>Non-player entity migration across Worker boundaries (Thesis Section 4.4.9)</li>
 * </ul>
 */
public final class BorderEventHandler {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final WorkerListenerImpl workerListener;

    public BorderEventHandler(WorkerListenerImpl workerListener) {
        this.workerListener = workerListener;
    }

    @SubscribeEvent
    public void onEnteringSection(EntityEvent.EnteringSection event) {
        if (!event.didChunkChange()) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity.level().isClientSide() || entity instanceof ChunkLoadingFakePlayer) {
            return;
        }
        DslConfig cfg = DslConfig.get();
        if (cfg.isProxy()) {
            return;
        }

        int newChunkX = event.getNewPos().x();
        int newChunkZ = event.getNewPos().z();
        int currentWorkerId = cfg.workerId();
        int targetWorkerId = DomainPartitioner.computeWorkerIdChunk(newChunkX, newChunkZ);
        Channel ch = workerListener.tunnelChannel();
        if (ch == null || !ch.isActive()) {
            return;
        }

        if (entity instanceof ServerPlayer player) {
            if (workerListener.isMigrating(player.getUUID())) {
                return;
            }
            if (targetWorkerId != currentWorkerId) {
                if (!workerListener.markMigratingIfAbsent(player.getUUID())) {
                    return;
                }
                CompoundTag tag;
                try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(player.problemPath(), LOGGER)) {
                    TagValueOutput output = TagValueOutput.createWithContext(reporter, player.registryAccess());
                    player.saveWithoutId(output);
                    tag = output.buildResult();
                }
                byte connType = player.connection.getConnection() instanceof ProxyPlayerConnection pc
                        ? pc.connectionTypeId() : (byte) 0;
                LOGGER.info("Player {} crossed boundary into chunk ({}, {}): Worker {} -> Worker {}",
                        player.getPlainTextName(), newChunkX, newChunkZ, currentWorkerId, targetWorkerId);
                ch.writeAndFlush(new PbPlayerTransferRequestPacket(
                        player.getUUID(),
                        player.getGameProfile(),
                        player.clientInformation(),
                        connType,
                        player.getId(),
                        currentWorkerId,
                        targetWorkerId,
                        player.level().dimension(),
                        tag,
                        workerListener.activeFakeWorkersList(player.getUUID())
                ));
            } else {
                workerListener.reconcileExternalFakePlayers(player);
                ch.writeAndFlush(new PbPlayerLocationUpdatePacket(
                        player.getUUID(),
                        currentWorkerId,
                        player.level().dimension(),
                        player.getX(),
                        player.getY(),
                        player.getZ()
                ));
            }
            return;
        }

        // Non-player entities crossing into another Worker's domain
        if (targetWorkerId != currentWorkerId && !entity.isPassenger() && !entity.isRemoved()
                && entity.level() instanceof ServerLevel level) {
            CompoundTag tag = null;
            try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(entity.problemPath(), LOGGER)) {
                TagValueOutput output = TagValueOutput.createWithContext(reporter, entity.registryAccess());
                if (entity.save(output)) {
                    tag = output.buildResult();
                }
            }
            if (tag != null) {
                Vec3 vel = entity.getDeltaMovement();
                int entityId = entity.getId();
                double x = entity.getX();
                double y = entity.getY();
                double z = entity.getZ();
                float yRot = entity.getYRot();
                float xRot = entity.getXRot();
                entity.discard();
                ch.writeAndFlush(new PbEntityTransferPacket(
                        targetWorkerId,
                        level.dimension(),
                        entityId,
                        tag,
                        x, y, z,
                        vel.x, vel.y, vel.z,
                        yRot, xRot
                ));
            }
        }
    }
}
