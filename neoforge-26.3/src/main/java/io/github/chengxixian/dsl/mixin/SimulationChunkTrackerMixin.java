package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import net.minecraft.server.level.SimulationChunkTracker;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SimulationChunkTracker.class)
public abstract class SimulationChunkTrackerMixin {
    @Shadow
    @Final
    protected Long2ByteMap chunks;

    @Inject(method = "getLevel(J)I", at = @At("HEAD"), cancellable = true)
    private void dsl$blockOutOfDomainLevel(long chunkPos, CallbackInfoReturnable<Integer> cir) {
        if (!DslConfig.get().isProxy()) {
            int cx = ChunkPos.getX(chunkPos);
            int cz = ChunkPos.getZ(chunkPos);
            if (!DomainPartitioner.isOwnedByCurrentNode(cx, cz)) {
                cir.setReturnValue(SimulationChunkTracker.MAX_LEVEL);
            }
        }
    }

    @Inject(method = "getLevelFromSource", at = @At("HEAD"), cancellable = true)
    private void dsl$blockOutOfDomainSource(long chunkPos, CallbackInfoReturnable<Integer> cir) {
        if (!DslConfig.get().isProxy()) {
            int cx = ChunkPos.getX(chunkPos);
            int cz = ChunkPos.getZ(chunkPos);
            if (!DomainPartitioner.isOwnedByCurrentNode(cx, cz)) {
                cir.setReturnValue(SimulationChunkTracker.MAX_LEVEL);
            }
        }
    }

    @Inject(method = "setLevel", at = @At("HEAD"), cancellable = true)
    private void dsl$ignoreOutOfDomainSetLevel(long chunkPos, int level, CallbackInfo ci) {
        if (!DslConfig.get().isProxy()) {
            int cx = ChunkPos.getX(chunkPos);
            int cz = ChunkPos.getZ(chunkPos);
            if (!DomainPartitioner.isOwnedByCurrentNode(cx, cz)) {
                this.chunks.remove(chunkPos);
                ci.cancel();
            }
        }
    }
}
