package io.github.chengxixian.dsl.mixin;

import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mixin(PlayerList.class)
public interface PlayerListAccessor {
    @Accessor("players")
    List<ServerPlayer> dsl$getMutablePlayers();

    @Accessor("playersByUUID")
    Map<UUID, ServerPlayer> dsl$getPlayersByUUID();

    @Accessor("playerIo")
    PlayerDataStorage dsl$getPlayerIo();

    @Invoker("updateEntireScoreboard")
    void dsl$updateEntireScoreboard(ServerScoreboard scoreboard, ServerPlayer player);
}
