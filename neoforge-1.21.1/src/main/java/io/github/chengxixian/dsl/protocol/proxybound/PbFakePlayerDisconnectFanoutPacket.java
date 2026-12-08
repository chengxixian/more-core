package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.UUID;

public record PbFakePlayerDisconnectFanoutPacket(
        UUID playerUuid,
        boolean sendForgetChunks,
        List<Integer> targetWorkers
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 106;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeBoolean(sendForgetChunks);
        DslByteBufHelper.writeIntList(buf, targetWorkers);
    }

    public static PbFakePlayerDisconnectFanoutPacket read(FriendlyByteBuf buf) {
        return new PbFakePlayerDisconnectFanoutPacket(
                buf.readUUID(),
                buf.readBoolean(),
                DslByteBufHelper.readIntList(buf)
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleFakePlayerDisconnectFanout(this);
    }
}
