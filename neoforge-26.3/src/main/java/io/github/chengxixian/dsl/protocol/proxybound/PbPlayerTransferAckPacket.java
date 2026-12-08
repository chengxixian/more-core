package io.github.chengxixian.dsl.protocol.proxybound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

public record PbPlayerTransferAckPacket(
        UUID playerUuid,
        int sourceWorkerId,
        int targetWorkerId,
        boolean keepFakeOnSource,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        int viewDistance
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 108;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeVarInt(sourceWorkerId);
        buf.writeVarInt(targetWorkerId);
        buf.writeBoolean(keepFakeOnSource);
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeVarInt(viewDistance);
    }

    public static PbPlayerTransferAckPacket read(FriendlyByteBuf buf) {
        return new PbPlayerTransferAckPacket(
                buf.readUUID(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt()
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handlePlayerTransferAck(this);
    }
}
