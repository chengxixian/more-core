package io.github.chengxixian.dsl.mixin;

import io.github.chengxixian.dsl.proxy.ProxyServerGameListener;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionMixin {
    @Inject(method = "genericsFtw", at = @At("HEAD"), cancellable = true)
    private static <T extends PacketListener> void dsl$forwardProxyGamePackets(
            Packet<T> packet,
            PacketListener listener,
            CallbackInfo ci
    ) {
        if (listener instanceof ProxyServerGameListener proxyListener) {
            proxyListener.handleInboundGamePacket(packet);
            ci.cancel();
        }
    }
}
