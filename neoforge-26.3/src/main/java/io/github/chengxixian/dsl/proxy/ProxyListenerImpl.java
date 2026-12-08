package io.github.chengxixian.dsl.proxy;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import io.github.chengxixian.dsl.protocol.proxybound.*;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import org.slf4j.Logger;

/**
 * Proxy-side handler on each {@link WorkerTunnel} receiving {@code Proxybound} internal packets.
 */
public final class ProxyListenerImpl extends SimpleChannelInboundHandler<DslPacket<ProxyboundInternalListener>>
        implements ProxyboundInternalListener {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final int workerId;
    private final Router router;

    public ProxyListenerImpl(int workerId, Router router) {
        this.workerId = workerId;
        this.router = router;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DslPacket<ProxyboundInternalListener> msg) {
        msg.handle(this);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        LOGGER.warn("Tunnel connection to Worker {} closed", workerId);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        LOGGER.error("Exception on Proxy tunnel to Worker {}", workerId, cause);
        ctx.close();
    }

    @Override
    public void handleWrapper(PbWrapperPacket packet) {
        router.returnToClient(packet);
    }

    @Override
    public void handlePlayerReady(PbPlayerReadyPacket packet) {
        router.onPlayerReady(packet.playerUuid(), packet.workerId());
    }

    @Override
    public void handlePlayerLocationUpdate(PbPlayerLocationUpdatePacket packet) {
        router.updateLocation(
                packet.playerUuid(),
                new ProxyPlayerStore.SavedLocation(packet.workerId(), packet.dimension(), packet.x(), packet.y(), packet.z())
        );
    }

    @Override
    public void handleFakePlayerLoginFanout(PbFakePlayerLoginFanoutPacket packet) {
        router.fanoutFakePlayerLogin(packet);
    }

    @Override
    public void handleFakePlayerMoveFanout(PbFakePlayerMoveFanoutPacket packet) {
        router.fanoutFakePlayerMove(packet);
    }

    @Override
    public void handleFakePlayerDisconnectFanout(PbFakePlayerDisconnectFanoutPacket packet) {
        router.fanoutFakePlayerDisconnect(packet);
    }

    @Override
    public void handlePlayerTransferRequest(PbPlayerTransferRequestPacket packet) {
        router.beginPlayerTransfer(packet);
    }

    @Override
    public void handlePlayerTransferAck(PbPlayerTransferAckPacket packet) {
        router.completePlayerTransfer(packet);
    }

    @Override
    public void handleEntityTransfer(PbEntityTransferPacket packet) {
        router.routeEntityTransfer(packet);
    }

    @Override
    public void handleSyncTimeResponse(PbSyncTimeResponsePacket packet) {
        router.onTimeSyncResponse(packet);
    }

    @Override
    public void handleDisconnectClient(PbDisconnectClientPacket packet) {
        router.disconnectClientFromWorker(packet.playerUuid(), packet.reason());
    }
}
