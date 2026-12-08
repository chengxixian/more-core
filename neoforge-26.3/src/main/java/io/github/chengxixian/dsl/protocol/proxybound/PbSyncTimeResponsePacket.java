package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Map;

public record PbSyncTimeResponsePacket(
        long requestId,
        int workerId,
        Map<String, TimeSnapshot> dimensionTimes
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 110;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(requestId);
        buf.writeVarInt(workerId);
        DslByteBufHelper.writeTimeMap(buf, dimensionTimes);
    }

    public static PbSyncTimeResponsePacket read(FriendlyByteBuf buf) {
        return new PbSyncTimeResponsePacket(
                buf.readVarLong(),
                buf.readVarInt(),
                DslByteBufHelper.readTimeMap(buf)
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleSyncTimeResponse(this);
    }
}
