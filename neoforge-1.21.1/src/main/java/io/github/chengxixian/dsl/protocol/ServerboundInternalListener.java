package io.github.chengxixian.dsl.protocol;

import io.github.chengxixian.dsl.protocol.serverbound.*;

/**
 * Listener implemented on each Worker to handle internal messages arriving from the Proxy.
 */
public interface ServerboundInternalListener {
    void handleWrapper(SbWrapperPacket packet);

    void handlePlayerInit(SbPlayerInitPacket packet);

    void handlePlayerDisconnect(SbPlayerDisconnectPacket packet);

    void handleFakePlayerLogin(SbFakePlayerLoginPacket packet);

    void handleFakePlayerMove(SbFakePlayerMovePacket packet);

    void handleFakePlayerDisconnect(SbFakePlayerDisconnectPacket packet);

    void handlePlayerTransfer(SbPlayerTransferPacket packet);

    void handleCompleteTransfer(SbCompleteTransferPacket packet);

    void handleEntityTransfer(SbEntityTransferPacket packet);

    void handleReqSyncTime(SbReqSyncTimePacket packet);

    void handleSetTime(SbSetTimePacket packet);

    void handleGlobalChat(SbGlobalChatPacket packet);
}
