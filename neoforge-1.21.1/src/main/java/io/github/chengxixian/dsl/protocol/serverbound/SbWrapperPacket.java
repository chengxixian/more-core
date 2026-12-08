package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerGamePacketListener;

import java.util.UUID;

/**
 * Proxy -&gt; Worker container packet carrying a serialized vanilla/modded serverbound game packet.
 */
public record SbWrapperPacket(
        UUID playerUuid,
        byte connectionTypeId,
        byte[] payloadBytes
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 1;

    public static SbWrapperPacket wrap(UUID playerUuid, byte connectionTypeId, Packet<? super ServerGamePacketListener> packet) {
        byte[] bytes = GamePacketCodec.encodeServerbound(packet, GamePacketCodec.fromByte(connectionTypeId));
        return new SbWrapperPacket(playerUuid, connectionTypeId, bytes);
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

    public static SbWrapperPacket read(FriendlyByteBuf buf) {
        UUID uuid = buf.readUUID();
        byte connType = buf.readByte();
        byte[] bytes = GamePacketCodec.readByteArrayFramed(buf);
        return new SbWrapperPacket(uuid, connType, bytes);
    }

    public Packet<? super ServerGamePacketListener> decodePayload() {
        return GamePacketCodec.decodeServerbound(payloadBytes, GamePacketCodec.fromByte(connectionTypeId));
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleWrapper(this);
    }
}
