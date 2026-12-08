package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

public record SbCompleteTransferPacket(
        UUID playerUuid,
        int targetWorkerId,
        boolean keepFakeOnSource,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        int viewDistance
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 8;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        buf.writeVarInt(targetWorkerId);
        buf.writeBoolean(keepFakeOnSource);
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeVarInt(viewDistance);
    }

    public static SbCompleteTransferPacket read(FriendlyByteBuf buf) {
        return new SbCompleteTransferPacket(
                buf.readUUID(),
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
    public void handle(ServerboundInternalListener listener) {
        listener.handleCompleteTransfer(this);
    }
}
