package io.github.chengxixian.dsl.worker;

import io.github.chengxixian.dsl.mixin.ConnectionAccessor;
import io.github.chengxixian.dsl.protocol.GamePacketCodec;
import io.github.chengxixian.dsl.protocol.proxybound.PbWrapperPacket;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.*;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.jspecify.annotations.Nullable;

import javax.crypto.Cipher;
import java.net.SocketAddress;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Virtual per-player {@link Connection} on a Worker sharing the single physical TCP tunnel
 * back to the Proxy for MC 26.3 (Thesis Section 4.4.3, Fig. 4.8).
 */
public final class ProxyPlayerConnection extends Connection {
    private final UUID playerUuid;
    private final byte connectionTypeId;
    private final Channel tunnelChannel;
    private final EmbeddedChannel virtualChannel;
    private final boolean fakePlayerMode;

    private volatile PacketListener virtualPacketListener;
    private volatile boolean virtualConnected = true;
    private volatile boolean suppressForgetChunks = false;
    private volatile boolean silentDetachMode = false;

    public ProxyPlayerConnection(
            UUID playerUuid,
            byte connectionTypeId,
            Channel tunnelChannel,
            boolean fakePlayerMode
    ) {
        super(PacketFlow.SERVERBOUND);
        this.playerUuid = playerUuid;
        this.connectionTypeId = connectionTypeId;
        this.tunnelChannel = tunnelChannel;
        this.fakePlayerMode = fakePlayerMode;
        this.virtualChannel = new EmbeddedChannel();
        this.virtualChannel.attr(ChannelAttributes.CONNECTION_TYPE).set(GamePacketCodec.fromByte(connectionTypeId));
        ((ConnectionAccessor) (Object) this).dsl$setChannel(this.virtualChannel);
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public byte connectionTypeId() {
        return connectionTypeId;
    }

    public boolean isFakePlayerMode() {
        return fakePlayerMode;
    }

    public void setSuppressForgetChunks(boolean suppress) {
        this.suppressForgetChunks = suppress;
    }

    public void setSilentDetachMode(boolean silentDetach) {
        this.silentDetachMode = silentDetach;
    }

    @Override
    public boolean isConnected() {
        return virtualConnected && tunnelChannel != null && tunnelChannel.isActive();
    }

    @Override
    public boolean isConnecting() {
        return false;
    }

    @Override
    public boolean isMemoryConnection() {
        return false;
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return tunnelChannel != null ? tunnelChannel.remoteAddress() : null;
    }

    @Override
    public String getLoggableAddress(boolean logIps) {
        return "proxy-virtual:" + playerUuid;
    }

    @Override
    public @Nullable PacketListener getPacketListener() {
        return virtualPacketListener;
    }

    @Override
    public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocolInfo, T packetListener) {
        this.virtualPacketListener = packetListener;
    }

    @Override
    public void setupOutboundProtocol(ProtocolInfo<?> protocolInfo) {
        // Outbound protocol on the shared tunnel is fixed to DSL internal protocol.
    }

    @Override
    public void setListenerForServerboundHandshake(PacketListener packetListener) {
        this.virtualPacketListener = packetListener;
    }

    @Override
    public void send(Packet<?> packet) {
        send(packet, null, true);
    }

    @Override
    public void send(Packet<?> packet, @Nullable ChannelFutureListener listener) {
        send(packet, listener, true);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void send(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush) {
        if (!isConnected() || packet == null) {
            return;
        }
        if (packet instanceof BundlePacket<?> bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                send(sub, null, false);
            }
            if (flush) {
                tunnelChannel.flush();
            }
            notifySuccess(listener);
            return;
        }
        if (silentDetachMode && (packet instanceof ClientboundDisconnectPacket
                || packet instanceof ClientboundForgetLevelChunkPacket)) {
            return;
        }
        if (fakePlayerMode) {
            if (suppressForgetChunks && packet instanceof ClientboundForgetLevelChunkPacket) {
                return;
            }
            if (!isAllowedForFakePlayer(packet)) {
                return;
            }
        }
        PbWrapperPacket wrapper = PbWrapperPacket.wrap(
                playerUuid,
                connectionTypeId,
                (Packet<? super ClientGamePacketListener>) packet
        );
        if (flush) {
            tunnelChannel.writeAndFlush(wrapper);
        } else {
            tunnelChannel.write(wrapper);
        }
        notifySuccess(listener);
    }

    private void notifySuccess(@Nullable ChannelFutureListener listener) {
        if (listener != null) {
            try {
                listener.operationComplete(tunnelChannel.newSucceededFuture());
            } catch (Exception ignored) {
            }
        }
    }

    private static boolean isAllowedForFakePlayer(Packet<?> packet) {
        return packet instanceof ClientboundLevelChunkWithLightPacket
                || packet instanceof ClientboundForgetLevelChunkPacket
                || packet instanceof ClientboundLightUpdatePacket
                || packet instanceof ClientboundBlockUpdatePacket
                || packet instanceof ClientboundSectionBlocksUpdatePacket
                || packet instanceof ClientboundBlockEntityDataPacket
                || packet instanceof ClientboundBlockEventPacket
                || packet instanceof ClientboundBlockDestructionPacket
                || packet instanceof ClientboundLevelEventPacket
                || packet instanceof ClientboundAddEntityPacket
                || packet instanceof ClientboundRemoveEntitiesPacket
                || packet instanceof ClientboundMoveEntityPacket
                || packet instanceof ClientboundTeleportEntityPacket
                || packet instanceof ClientboundSetEntityDataPacket
                || packet instanceof ClientboundSetEntityMotionPacket
                || packet instanceof ClientboundRotateHeadPacket
                || packet instanceof ClientboundAnimatePacket
                || packet instanceof ClientboundSetEquipmentPacket
                || packet instanceof ClientboundEntityEventPacket
                || packet instanceof ClientboundSetPassengersPacket;
    }

    @Override
    public void runOnceConnected(Consumer<Connection> action) {
        if (isConnected()) {
            action.accept(this);
        }
    }

    @Override
    public void flushChannel() {
        if (tunnelChannel != null && tunnelChannel.isActive()) {
            tunnelChannel.flush();
        }
    }

    @Override
    public void tick() {
        if (fakePlayerMode) {
            return;
        }
        if (virtualPacketListener instanceof TickablePacketListener tickable) {
            tickable.tick();
        }
    }

    @Override
    public void disconnect(Component message) {
        disconnect(new DisconnectionDetails(message));
    }

    @Override
    public void disconnect(DisconnectionDetails details) {
        // Never close the shared physical TCP tunnel!
        this.virtualConnected = false;
        this.virtualChannel.close();
    }

    @Override
    public void setReadOnly() {
    }

    @Override
    public void setEncryptionKey(Cipher decryptingCipher, Cipher encryptingCipher) {
    }

    @Override
    public void setupCompression(int threshold, boolean validateDecompressed) {
    }
}
