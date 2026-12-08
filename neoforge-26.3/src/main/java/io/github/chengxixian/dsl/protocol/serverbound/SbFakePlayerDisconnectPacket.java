package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

public record SbFakePlayerDisconnectPacket(
        UUID playerUuid,
        boolean sendForgetChunks
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 6;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeBoolean(sendForgetChunks);
    }

    public static SbFakePlayerDisconnectPacket read(FriendlyByteBuf buf) {
        return new SbFakePlayerDisconnectPacket(buf.readUUID(), buf.readBoolean());
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleFakePlayerDisconnect(this);
    }
}
