package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
    @Inject(method = "getChunkNow", at = @At("HEAD"), cancellable = true)
    private void dsl$blockOutOfDomainChunkNow(int chunkX, int chunkZ, CallbackInfoReturnable<LevelChunk> cir) {
        if (!DomainPartitioner.isOwnedByCurrentNode(chunkX, chunkZ)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "getChunk", at = @At("HEAD"), cancellable = true)
    private void dsl$blockOutOfDomainChunk(
            int x,
            int z,
            ChunkStatus chunkStatus,
            boolean requireChunk,
            CallbackInfoReturnable<ChunkAccess> cir
    ) {
        if (!requireChunk && !DomainPartitioner.isOwnedByCurrentNode(x, z)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "tickSpawningChunk", at = @At("HEAD"), cancellable = true)
    private void dsl$skipOutOfDomainSpawningChunk(
            LevelChunk chunk,
            List<MobCategory> spawningCategories,
            NaturalSpawner.SpawnState spawnCookie,
            CallbackInfo ci
    ) {
        if (!DomainPartitioner.isOwnedByCurrentNode(chunk.getPos().x(), chunk.getPos().z())) {
            ci.cancel();
        }
    }
}
