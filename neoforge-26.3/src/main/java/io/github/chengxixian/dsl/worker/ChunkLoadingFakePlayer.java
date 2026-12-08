package io.github.chengxixian.dsl.worker;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Lightweight invisible observer entity spawned on adjacent Workers so players standing
 * near a domain border seamlessly receive chunks belonging to neighboring Workers
 * without running entity simulation or appearing to any client (Thesis Section 4.4.7).
 */
public final class ChunkLoadingFakePlayer extends ServerPlayer {

    public ChunkLoadingFakePlayer(
            MinecraftServer server,
            ServerLevel level,
            GameProfile profile,
            ClientInformation clientInfo
    ) {
        super(server, level, profile, clientInfo);
        this.setInvisible(true);
        this.noPhysics = true;
    }

    @Override
    public void tick() {
        // FakePlayer never runs entity simulation ticks.
    }

    @Override
    public void doTick() {
        // FakePlayer never runs player action/hunger/physics ticks.
    }

    @Override
    public void aiStep() {
        // No-op.
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer observer) {
        return false;
    }

    @Override
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean isCreative() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return true;
    }

    @Override
    public boolean save(ValueOutput output) {
        return false;
    }
}
