package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Map;

public record SbSetTimePacket(Map<String, TimeSnapshot> dimensionTimes) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 11;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        DslByteBufHelper.writeTimeMap(buf, dimensionTimes);
    }

    public static SbSetTimePacket read(FriendlyByteBuf buf) {
        return new SbSetTimePacket(DslByteBufHelper.readTimeMap(buf));
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleSetTime(this);
    }
}
