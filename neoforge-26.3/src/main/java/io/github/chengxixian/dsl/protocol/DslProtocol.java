package io.github.chengxixian.dsl.protocol;

import io.github.chengxixian.dsl.protocol.proxybound.*;
import io.github.chengxixian.dsl.protocol.serverbound.*;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.handler.flow.FlowControlHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Internal protocol registry and 5-stage Netty tunnel pipeline configurator
 * (Thesis Sections 4.4.1 &amp; 4.4.2):
 * <ol>
 *     <li>splitter ({@link Varint21FrameDecoder})</li>
 *     <li>flow_control ({@link FlowControlHandler})</li>
 *     <li>decoder ({@link DslPacketDecoder})</li>
 *     <li>prepender ({@link Varint21LengthFieldPrepender})</li>
 *     <li>encoder ({@link DslPacketEncoder})</li>
 * </ol>
 */
public final class DslProtocol {
    public enum Direction {
        SERVERBOUND,
        PROXYBOUND
    }

    private static final Map<Integer, Function<FriendlyByteBuf, DslPacket<ServerboundInternalListener>>> SERVERBOUND_DECODERS =
            new HashMap<>();
    private static final Map<Integer, Function<FriendlyByteBuf, DslPacket<ProxyboundInternalListener>>> PROXYBOUND_DECODERS =
            new HashMap<>();

    static {
        // Serverbound (Proxy -> Worker)
        SERVERBOUND_DECODERS.put(SbWrapperPacket.ID, SbWrapperPacket::read);
        SERVERBOUND_DECODERS.put(SbPlayerInitPacket.ID, SbPlayerInitPacket::read);
        SERVERBOUND_DECODERS.put(SbPlayerDisconnectPacket.ID, SbPlayerDisconnectPacket::read);
        SERVERBOUND_DECODERS.put(SbFakePlayerLoginPacket.ID, SbFakePlayerLoginPacket::read);
        SERVERBOUND_DECODERS.put(SbFakePlayerMovePacket.ID, SbFakePlayerMovePacket::read);
        SERVERBOUND_DECODERS.put(SbFakePlayerDisconnectPacket.ID, SbFakePlayerDisconnectPacket::read);
        SERVERBOUND_DECODERS.put(SbPlayerTransferPacket.ID, SbPlayerTransferPacket::read);
        SERVERBOUND_DECODERS.put(SbCompleteTransferPacket.ID, SbCompleteTransferPacket::read);
        SERVERBOUND_DECODERS.put(SbEntityTransferPacket.ID, SbEntityTransferPacket::read);
        SERVERBOUND_DECODERS.put(SbReqSyncTimePacket.ID, SbReqSyncTimePacket::read);
        SERVERBOUND_DECODERS.put(SbSetTimePacket.ID, SbSetTimePacket::read);
        SERVERBOUND_DECODERS.put(SbGlobalChatPacket.ID, SbGlobalChatPacket::read);

        // Proxybound (Worker -> Proxy)
        PROXYBOUND_DECODERS.put(PbWrapperPacket.ID, PbWrapperPacket::read);
        PROXYBOUND_DECODERS.put(PbPlayerReadyPacket.ID, PbPlayerReadyPacket::read);
        PROXYBOUND_DECODERS.put(PbPlayerLocationUpdatePacket.ID, PbPlayerLocationUpdatePacket::read);
        PROXYBOUND_DECODERS.put(PbFakePlayerLoginFanoutPacket.ID, PbFakePlayerLoginFanoutPacket::read);
        PROXYBOUND_DECODERS.put(PbFakePlayerMoveFanoutPacket.ID, PbFakePlayerMoveFanoutPacket::read);
        PROXYBOUND_DECODERS.put(PbFakePlayerDisconnectFanoutPacket.ID, PbFakePlayerDisconnectFanoutPacket::read);
        PROXYBOUND_DECODERS.put(PbPlayerTransferRequestPacket.ID, PbPlayerTransferRequestPacket::read);
        PROXYBOUND_DECODERS.put(PbPlayerTransferAckPacket.ID, PbPlayerTransferAckPacket::read);
        PROXYBOUND_DECODERS.put(PbEntityTransferPacket.ID, PbEntityTransferPacket::read);
        PROXYBOUND_DECODERS.put(PbSyncTimeResponsePacket.ID, PbSyncTimeResponsePacket::read);
        PROXYBOUND_DECODERS.put(PbDisconnectClientPacket.ID, PbDisconnectClientPacket::read);
    }

    private DslProtocol() {
    }

    public static void configureTunnelPipeline(ChannelPipeline pipeline, Direction inboundDirection) {
        pipeline.addLast("splitter", new Varint21FrameDecoder(null))
                .addLast("flow_control", new FlowControlHandler())
                .addLast("decoder", new DslPacketDecoder(inboundDirection))
                .addLast("prepender", new Varint21LengthFieldPrepender())
                .addLast("encoder", new DslPacketEncoder());
    }

    public static final class DslPacketDecoder extends ByteToMessageDecoder {
        private final Direction direction;

        public DslPacketDecoder(Direction direction) {
            this.direction = direction;
        }

        @Override
        protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
            if (!in.isReadable()) {
                return;
            }
            FriendlyByteBuf buf = new FriendlyByteBuf(in);
            int id = buf.readVarInt();
            if (direction == Direction.SERVERBOUND) {
                var decoder = SERVERBOUND_DECODERS.get(id);
                if (decoder == null) {
                    throw new IllegalStateException("Unknown serverbound DSL packet ID: " + id);
                }
                out.add(decoder.apply(buf));
            } else {
                var decoder = PROXYBOUND_DECODERS.get(id);
                if (decoder == null) {
                    throw new IllegalStateException("Unknown proxybound DSL packet ID: " + id);
                }
                out.add(decoder.apply(buf));
            }
        }
    }

    public static final class DslPacketEncoder extends MessageToByteEncoder<DslPacket<?>> {
        @Override
        protected void encode(ChannelHandlerContext ctx, DslPacket<?> msg, ByteBuf out) {
            FriendlyByteBuf buf = new FriendlyByteBuf(out);
            buf.writeVarInt(msg.packetId());
            msg.write(buf);
        }
    }
}
