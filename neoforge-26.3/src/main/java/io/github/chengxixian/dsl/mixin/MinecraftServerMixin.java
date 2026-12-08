package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
    protected abstract void tickConnection();

    @Shadow
    protected abstract void updateEffectiveRespawnData();

    @Shadow
    protected abstract void updateMobSpawningFlags();

    @Inject(method = "prepareLevels", at = @At("HEAD"), cancellable = true)
    private void dsl$skipOutOfDomainSpawnPreparation(CallbackInfo ci) {
        DslConfig cfg = DslConfig.get();
        if (cfg.isProxy()) {
            this.updateEffectiveRespawnData();
            ci.cancel();
            return;
        }
        ServerLevel overworld = this.overworld();
        BlockPos spawn = overworld.getRespawnData().pos();
        int spawnWorker = DomainPartitioner.computeWorkerIdBlock(spawn.getX(), spawn.getZ());
        if (spawnWorker != cfg.workerId()) {
            this.updateMobSpawningFlags();
            this.updateEffectiveRespawnData();
            ci.cancel();
        }
    }

    @Inject(method = "tickChildren", at = @At("HEAD"), cancellable = true)
    private void dsl$proxyMinimalTickChildren(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        if (DslConfig.get().isProxy()) {
            this.tickConnection();
            ci.cancel();
        }
    }
}
