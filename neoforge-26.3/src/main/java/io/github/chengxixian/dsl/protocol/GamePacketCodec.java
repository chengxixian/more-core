package io.github.chengxixian.dsl.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.neoforged.neoforge.network.connection.ConnectionType;

import java.util.EnumMap;
import java.util.Map;

/**
 * Dynamically binds vanilla/NeoForge {@link GameProtocols} codecs for serializing and deserializing
 * arbitrary native Minecraft 26.3 packets inside {@code WrapperPacket} frames (Thesis Section 4.4.1).
 */
public final class GamePacketCodec {
    private static final GameProtocols.Context DEFAULT_GAME_CONTEXT = new GameProtocols.Context() {
        @Override
        public boolean hasInfiniteMaterials() {
            return false;
        }

        @Override
        public boolean canUseCommandBlocks() {
            return false;
        }
    };

    private static final Map<ConnectionType, StreamCodec<ByteBuf, Packet<? super ServerGamePacketListener>>> SERVERBOUND_CODECS =
            new EnumMap<>(ConnectionType.class);
    private static final Map<ConnectionType, StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>>> CLIENTBOUND_CODECS =
            new EnumMap<>(ConnectionType.class);

    private static volatile RegistryAccess boundRegistryAccess;

    private GamePacketCodec() {
    }

    public static synchronized void bind(RegistryAccess registryAccess) {
        if (boundRegistryAccess == registryAccess && !SERVERBOUND_CODECS.isEmpty()) {
            return;
        }
        boundRegistryAccess = registryAccess;
        SERVERBOUND_CODECS.clear();
        CLIENTBOUND_CODECS.clear();
        for (ConnectionType type : ConnectionType.values()) {
            ProtocolInfo<ServerGamePacketListener> sbInfo = GameProtocols.SERVERBOUND_TEMPLATE.bind(
                    RegistryFriendlyByteBuf.decorator(registryAccess, type),
                    DEFAULT_GAME_CONTEXT
            );
            SERVERBOUND_CODECS.put(type, sbInfo.codec());

            ProtocolInfo<ClientGamePacketListener> cbInfo = GameProtocols.CLIENTBOUND_TEMPLATE.bind(
                    RegistryFriendlyByteBuf.decorator(registryAccess, type)
            );
            CLIENTBOUND_CODECS.put(type, cbInfo.codec());
        }
    }

    public static byte toByte(ConnectionType type) {
        return type == ConnectionType.NEOFORGE ? (byte) 1 : (byte) 0;
    }

    public static ConnectionType fromByte(byte b) {
        return b == 1 ? ConnectionType.NEOFORGE : ConnectionType.OTHER;
    }

    public static byte[] encodeServerbound(Packet<? super ServerGamePacketListener> packet, ConnectionType type) {
        StreamCodec<ByteBuf, Packet<? super ServerGamePacketListener>> codec = SERVERBOUND_CODECS.get(type);
        if (codec == null) {
            throw new IllegalStateException("GamePacketCodec not bound yet for " + type);
        }
        ByteBuf tmp = Unpooled.buffer();
        try {
            codec.encode(tmp, packet);
            byte[] bytes = new byte[tmp.readableBytes()];
            tmp.readBytes(bytes);
            return bytes;
        } finally {
            tmp.release();
        }
    }

    public static Packet<? super ServerGamePacketListener> decodeServerbound(byte[] payload, ConnectionType type) {
        StreamCodec<ByteBuf, Packet<? super ServerGamePacketListener>> codec = SERVERBOUND_CODECS.get(type);
        if (codec == null) {
            throw new IllegalStateException("GamePacketCodec not bound yet for " + type);
        }
        ByteBuf tmp = Unpooled.wrappedBuffer(payload);
        try {
            return codec.decode(tmp);
        } finally {
            tmp.release();
        }
    }

    public static byte[] encodeClientbound(Packet<? super ClientGamePacketListener> packet, ConnectionType type) {
        StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec = CLIENTBOUND_CODECS.get(type);
        if (codec == null) {
            throw new IllegalStateException("GamePacketCodec not bound yet for " + type);
        }
        ByteBuf tmp = Unpooled.buffer();
        try {
            codec.encode(tmp, packet);
            byte[] bytes = new byte[tmp.readableBytes()];
            tmp.readBytes(bytes);
            return bytes;
        } finally {
            tmp.release();
        }
    }

    public static Packet<? super ClientGamePacketListener> decodeClientbound(byte[] payload, ConnectionType type) {
        StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec = CLIENTBOUND_CODECS.get(type);
        if (codec == null) {
            throw new IllegalStateException("GamePacketCodec not bound yet for " + type);
        }
        ByteBuf tmp = Unpooled.wrappedBuffer(payload);
        try {
            return codec.decode(tmp);
        } finally {
            tmp.release();
        }
    }

    public static void writeByteArrayFramed(net.minecraft.network.FriendlyByteBuf buf, byte[] data) {
        buf.writeVarInt(data.length);
        buf.writeBytes(data);
    }

    public static byte[] readByteArrayFramed(net.minecraft.network.FriendlyByteBuf buf) {
        int len = buf.readVarInt();
        byte[] data = new byte[len];
        buf.readBytes(data);
        return data;
    }
}
