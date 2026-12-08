package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

public record PbPlayerReadyPacket(
        UUID playerUuid,
        int workerId,
        int entityId
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 102;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeVarInt(workerId);
        buf.writeVarInt(entityId);
    }

    public static PbPlayerReadyPacket read(FriendlyByteBuf buf) {
        return new PbPlayerReadyPacket(buf.readUUID(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handlePlayerReady(this);
    }
}
