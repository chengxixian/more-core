package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.UUID;

public record SbPlayerDisconnectPacket(
        UUID playerUuid,
        Component reason
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 3;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        DslByteBufHelper.writeComponent(buf, reason);
    }

    public static SbPlayerDisconnectPacket read(FriendlyByteBuf buf) {
        return new SbPlayerDisconnectPacket(buf.readUUID(), DslByteBufHelper.readComponent(buf));
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handlePlayerDisconnect(this);
    }
}
