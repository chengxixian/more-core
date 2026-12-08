package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.worker.ChunkLoadingFakePlayer;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Shadow
    @Final
    private LongSet pendingChunks;

    @Shadow
    private float desiredChunksPerTick;

    @Shadow
    private float batchQuota;

    @Inject(method = "sendNextChunks", at = @At("HEAD"), cancellable = true)
    private void dsl$skipAckForFakePlayer(ServerPlayer player, CallbackInfo ci) {
        if (!(player instanceof ChunkLoadingFakePlayer)) {
            return;
        }
        ci.cancel();

        float maxBatch = Math.max(1.0F, this.desiredChunksPerTick);
        this.batchQuota = Math.min(this.batchQuota + this.desiredChunksPerTick, maxBatch);
        if (this.batchQuota < 1.0F || this.pendingChunks.isEmpty()) {
            return;
        }
        ServerLevel serverLevel = player.level();
        ChunkMap chunkMap = serverLevel.getChunkSource().chunkMap;
        List<LevelChunk> list = ((PlayerChunkSenderAccessor) this).dsl$collectChunksToSend(chunkMap, player.chunkPosition());
        if (!list.isEmpty()) {
            ServerGamePacketListenerImpl listener = player.connection;
            for (LevelChunk chunk : list) {
                PlayerChunkSenderAccessor.dsl$sendChunk(listener, serverLevel, chunk);
            }
            this.batchQuota -= (float) list.size();
        }
    }
}
