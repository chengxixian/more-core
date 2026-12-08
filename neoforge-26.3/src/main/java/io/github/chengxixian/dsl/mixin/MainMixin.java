package io.github.chengxixian.dsl.mixin;

import com.mojang.datafixers.DataFixer;
import io.github.chengxixian.dsl.server.CustomDedicatedServer;
import net.minecraft.server.Main;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import net.minecraft.server.jsonrpc.ManagementServer;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Optional;

@Mixin(Main.class)
public abstract class MainMixin {
    @Redirect(
            method = "lambda$main$3",
            at = @At(
                    value = "NEW",
                    target = "net/minecraft/server/dedicated/DedicatedServer"
            )
    )
    private static DedicatedServer dsl$createCustomServer(
            Thread serverThread,
            LevelStorageSource.LevelStorageAccess storageSource,
            PackRepository packRepository,
            WorldStem worldStem,
            Optional<GameRules> gameRules,
            DedicatedServerSettings settings,
            DataFixer fixerUpper,
            Services services,
            ManagementServer jsonRpcServer,
            NotificationManager notificationManager
    ) {
        return new CustomDedicatedServer(
                serverThread,
                storageSource,
                packRepository,
                worldStem,
                gameRules,
                settings,
                fixerUpper,
                services,
                jsonRpcServer,
                notificationManager
        );
    }
}
