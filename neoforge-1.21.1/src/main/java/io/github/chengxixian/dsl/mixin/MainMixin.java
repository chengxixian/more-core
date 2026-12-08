package io.github.chengxixian.dsl.mixin;

import com.mojang.datafixers.DataFixer;
import io.github.chengxixian.dsl.server.CustomDedicatedServer;
import net.minecraft.server.Main;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import net.minecraft.server.level.progress.ChunkProgressListenerFactory;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Main.class)
public abstract class MainMixin {
    @Redirect(
            method = "lambda$main$5",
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
            DedicatedServerSettings settings,
            DataFixer fixerUpper,
            Services services,
            ChunkProgressListenerFactory progressListenerFactory
    ) {
        return new CustomDedicatedServer(
                serverThread,
                storageSource,
                packRepository,
                worldStem,
                settings,
                fixerUpper,
                services,
                progressListenerFactory
        );
    }
}
