package io.github.chengxixian.dsl.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {
    @Invoker("updatePlayerStatus")
    void dsl$updatePlayerStatus(ServerPlayer player, boolean track);

    @Invoker("updateChunkTracking")
    void dsl$updateChunkTracking(ServerPlayer player);

    @Invoker("getPlayerViewDistance")
    int dsl$getPlayerViewDistance(ServerPlayer player);
}
