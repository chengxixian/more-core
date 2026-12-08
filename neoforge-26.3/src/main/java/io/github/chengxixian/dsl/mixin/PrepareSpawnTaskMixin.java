package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.core.config.DslConfig;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.config.PrepareSpawnTask;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Prevents MC 26.3's {@link PrepareSpawnTask} from preparing spawn chunks or hanging on
 * {@code tick()} on the Master Proxy node where {@code tickChildren()} is intentionally bypassed.
 */
@Mixin(PrepareSpawnTask.class)
public abstract class PrepareSpawnTaskMixin {
    @Shadow
    @Final
    private MinecraftServer server;

    @Inject(method = "start", at = @At("HEAD"), cancellable = true)
    private void dsl$skipStartOnProxy(Consumer<Packet<?>> connection, CallbackInfo ci) {
        if (DslConfig.get().isProxy()) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void dsl$instantReadyOnProxy(CallbackInfoReturnable<Boolean> cir) {
        if (DslConfig.get().isProxy()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keepAlive", at = @At("HEAD"), cancellable = true)
    private void dsl$skipKeepAliveOnProxy(CallbackInfo ci) {
        if (DslConfig.get().isProxy()) {
            ci.cancel();
        }
    }

    @Inject(method = "spawnPlayer", at = @At("HEAD"), cancellable = true)
    private void dsl$routePlayerOnProxy(
            Connection connection,
            CommonListenerCookie cookie,
            CallbackInfoReturnable<ServerPlayer> cir
    ) {
        if (DslConfig.get().isProxy()) {
            this.server.getPlayerList().placeNewPlayer(connection, null, cookie);
            cir.setReturnValue(null);
        }
    }
}
