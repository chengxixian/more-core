package io.github.chengxixian.dsl.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerGamePacketListenerImpl.class)
public interface ServerGamePacketListenerAccessor {
    @Accessor("chunkSender")
    net.minecraft.server.network.PlayerChunkSender dsl$getChunkSender();
}
