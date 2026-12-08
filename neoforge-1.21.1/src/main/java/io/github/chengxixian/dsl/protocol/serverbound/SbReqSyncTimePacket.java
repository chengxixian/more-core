package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

public record SbReqSyncTimePacket(long requestId) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 10;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(requestId);
    }

    public static SbReqSyncTimePacket read(FriendlyByteBuf buf) {
        return new SbReqSyncTimePacket(buf.readVarLong());
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleReqSyncTime(this);
    }
}
