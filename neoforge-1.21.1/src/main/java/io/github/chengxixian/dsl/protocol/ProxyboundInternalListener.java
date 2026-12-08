package io.github.chengxixian.dsl.protocol;

import io.github.chengxixian.dsl.protocol.proxybound.*;

/**
 * Listener implemented on the Proxy (per WorkerTunnel) to handle messages from a Worker.
 */
public interface ProxyboundInternalListener {
    void handleWrapper(PbWrapperPacket packet);

    void handlePlayerReady(PbPlayerReadyPacket packet);

    void handlePlayerLocationUpdate(PbPlayerLocationUpdatePacket packet);

    void handleFakePlayerLoginFanout(PbFakePlayerLoginFanoutPacket packet);

    void handleFakePlayerMoveFanout(PbFakePlayerMoveFanoutPacket packet);

    void handleFakePlayerDisconnectFanout(PbFakePlayerDisconnectFanoutPacket packet);

    void handlePlayerTransferRequest(PbPlayerTransferRequestPacket packet);

    void handlePlayerTransferAck(PbPlayerTransferAckPacket packet);

    void handleEntityTransfer(PbEntityTransferPacket packet);

    void handleSyncTimeResponse(PbSyncTimeResponsePacket packet);

    void handleDisconnectClient(PbDisconnectClientPacket packet);
}
