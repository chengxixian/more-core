package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public record PbFakePlayerMoveFanoutPacket(
        UUID playerUuid,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        List<Integer> targetWorkers
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 105;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        DslByteBufHelper.writeIntList(buf, targetWorkers);
    }

    public static PbFakePlayerMoveFanoutPacket read(FriendlyByteBuf buf) {
        return new PbFakePlayerMoveFanoutPacket(
                buf.readUUID(),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                DslByteBufHelper.readIntList(buf)
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleFakePlayerMoveFanout(this);
    }
}
