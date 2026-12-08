package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

public record PbPlayerLocationUpdatePacket(
        UUID playerUuid,
        int workerId,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 103;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeVarInt(workerId);
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
    }

    public static PbPlayerLocationUpdatePacket read(FriendlyByteBuf buf) {
        return new PbPlayerLocationUpdatePacket(
                buf.readUUID(),
                buf.readVarInt(),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble()
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handlePlayerLocationUpdate(this);
    }
}
