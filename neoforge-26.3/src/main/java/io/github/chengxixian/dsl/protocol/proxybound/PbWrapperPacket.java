package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

import java.util.UUID;

/**
 * Worker -&gt; Proxy container packet carrying a serialized vanilla/modded clientbound game packet.
 */
public record PbWrapperPacket(
        UUID playerUuid,
        byte connectionTypeId,
        byte[] payloadBytes
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 101;

    public static PbWrapperPacket wrap(UUID playerUuid, byte connectionTypeId, Packet<? super ClientGamePacketListener> packet) {
        byte[] bytes = GamePacketCodec.encodeClientbound(packet, GamePacketCodec.fromByte(connectionTypeId));
        return new PbWrapperPacket(playerUuid, connectionTypeId, bytes);
    }

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeByte(connectionTypeId);
        GamePacketCodec.writeByteArrayFramed(buf, payloadBytes);
    }

    public static PbWrapperPacket read(FriendlyByteBuf buf) {
        UUID uuid = buf.readUUID();
        byte connType = buf.readByte();
        byte[] bytes = GamePacketCodec.readByteArrayFramed(buf);
        return new PbWrapperPacket(uuid, connType, bytes);
    }

    public Packet<? super ClientGamePacketListener> decodePayload() {
        return GamePacketCodec.decodeClientbound(payloadBytes, GamePacketCodec.fromByte(connectionTypeId));
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleWrapper(this);
    }
}
