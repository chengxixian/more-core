package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.UUID;

public record PbDisconnectClientPacket(
        UUID playerUuid,
        Component reason
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 111;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        DslByteBufHelper.writeComponent(buf, reason);
    }

    public static PbDisconnectClientPacket read(FriendlyByteBuf buf) {
        return new PbDisconnectClientPacket(buf.readUUID(), DslByteBufHelper.readComponent(buf));
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleDisconnectClient(this);
    }
}
