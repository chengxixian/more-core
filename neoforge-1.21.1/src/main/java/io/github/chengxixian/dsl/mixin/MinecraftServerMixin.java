package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.network.ServerConnectionListener;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Shadow
    public abstract ServerLevel overworld();

    @Shadow
    public abstract ServerConnectionListener getConnection();

    @Inject(method = "prepareLevels", at = @At("HEAD"), cancellable = true)
    private void dsl$skipOutOfDomainSpawnPreparation(ChunkProgressListener listener, CallbackInfo ci) {
        DslConfig cfg = DslConfig.get();
        if (cfg.isProxy()) {
            listener.stop();
            ci.cancel();
            return;
        }
        ServerLevel overworld = this.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        int spawnWorker = DomainPartitioner.computeWorkerIdBlock(spawn.getX(), spawn.getZ());
        if (spawnWorker != cfg.workerId()) {
            listener.updateSpawnPos(new ChunkPos(spawn));
            listener.stop();
            ci.cancel();
        }
    }

    @Inject(method = "tickChildren", at = @At("HEAD"), cancellable = true)
    private void dsl$proxyMinimalTickChildren(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        if (DslConfig.get().isProxy()) {
            this.getConnection().tick();
            ci.cancel();
        }
    }
}
