package io.github.chengxixian.dsl.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(PlayerChunkSender.class)
public interface PlayerChunkSenderAccessor {
    @Accessor("desiredChunksPerTick")
    float dsl$getDesiredChunksPerTick();

    @Invoker("collectChunksToSend")
    List<LevelChunk> dsl$collectChunksToSend(ChunkMap chunkMap, ChunkPos chunkPos);

    @Invoker("sendChunk")
    static void dsl$sendChunk(ServerGamePacketListenerImpl packetListener, ServerLevel level, LevelChunk chunk) {
        throw new AssertionError();
    }
}
