package io.github.chengxixian.dsl.proxy;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import io.github.chengxixian.dsl.core.domain.DomainPartitioner;
import io.github.chengxixian.dsl.core.domain.TruncatedNormalTeleport;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.serverbound.SbPlayerInitPacket;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.dedicated.DedicatedPlayerList;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Proxy-side {@link DedicatedPlayerList} implementation (Thesis Section 4.4.6).
 * Completes handshake/login/configuration on the Proxy, switches the client's
 * {@link Connection} to {@link ProxyServerGameListener}, and dispatches {@link SbPlayerInitPacket}
 * to the appropriate Worker without spawning any player entity on the Proxy.
 */
public final class RemotePlayerList extends DedicatedPlayerList {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Router router;

    public RemotePlayerList(
            DedicatedServer server,
            LayeredRegistryAccess<RegistryLayer> registries,
            PlayerDataStorage playerIo,
            Router router
    ) {
        super(server, registries, playerIo);
        this.router = router;
    }

    @Override
    public ServerPlayer getPlayerForLogin(GameProfile profile, ClientInformation clientInfo) {
        // Lightweight placeholder solely to satisfy ServerConfigurationPacketListenerImpl.handleConfigurationFinished
        // before placeNewPlayer intercepts and routes the connection to the Worker.
        return new ServerPlayer(getServer(), getServer().overworld(), profile, clientInfo);
    }

    @Override
    public void placeNewPlayer(Connection connection, ServerPlayer placeholder, CommonListenerCookie cookie) {
        GameProfile profile = cookie.gameProfile();
        DslConfig cfg = DslConfig.get();

        int targetWorkerId;
        boolean hasOverridePos = false;
        double overrideX = 0;
        double overrideY = 0;
        double overrideZ = 0;

        Optional<ProxyPlayerStore.SavedLocation> saved = router.playerStore().load(profile.getId());
        if (saved.isPresent() && saved.get().workerId() >= 1 && saved.get().workerId() <= cfg.workerSize()) {
            targetWorkerId = saved.get().workerId();
        } else if (cfg.autoTp()) {
            double[] xz = TruncatedNormalTeleport.sampleXZ(cfg.tpRange(), ThreadLocalRandom.current());
            overrideX = xz[0];
            overrideY = 80.0;
            overrideZ = xz[1];
            hasOverridePos = true;
            targetWorkerId = DomainPartitioner.computeWorkerIdBlock(overrideX, overrideZ);
        } else {
            var spawn = getServer().overworld().getSharedSpawnPos();
            targetWorkerId = DomainPartitioner.computeWorkerIdBlock(spawn.getX(), spawn.getZ());
        }

        byte connTypeByte = GamePacketCodec.toByte(cookie.connectionType());
        ProxyServerGameListener proxyListener = new ProxyServerGameListener(
                getServer(), connection, profile, cookie.connectionType(), router);
        connection.setupInboundProtocol(
                GameProtocols.SERVERBOUND_TEMPLATE.bind(
                        RegistryFriendlyByteBuf.decorator(getServer().registryAccess(), cookie.connectionType())),
                proxyListener
        );

        router.registerClient(profile.getId(), connection, targetWorkerId, connTypeByte);
        router.sendToWorker(targetWorkerId, new SbPlayerInitPacket(
                profile,
                cookie.clientInformation(),
                cookie.latency(),
                cookie.transferred(),
                connTypeByte,
                hasOverridePos,
                overrideX,
                overrideY,
                overrideZ
        ));

        LOGGER.info("Routed client {} ({}) to Worker {} (hasOverridePos={})",
                profile.getName(), profile.getId(), targetWorkerId, hasOverridePos);
    }

    @Override
    public void saveAll() {
        // Player inventories/world data are persisted locally by each Worker.
    }
}
