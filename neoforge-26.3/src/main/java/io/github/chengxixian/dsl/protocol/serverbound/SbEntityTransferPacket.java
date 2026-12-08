package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public record SbEntityTransferPacket(
        ResourceKey<Level> dimension,
        int entityId,
        CompoundTag entityData,
        double x,
        double y,
        double z,
        double dx,
        double dy,
        double dz,
        float yRot,
        float xRot
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 9;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeVarInt(entityId);
        DslByteBufHelper.writeNbt(buf, entityData);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeDouble(dx);
        buf.writeDouble(dy);
        buf.writeDouble(dz);
        buf.writeFloat(yRot);
        buf.writeFloat(xRot);
    }

    public static SbEntityTransferPacket read(FriendlyByteBuf buf) {
        return new SbEntityTransferPacket(
                DslByteBufHelper.readDimension(buf),
                buf.readVarInt(),
                DslByteBufHelper.readNbt(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readFloat()
        );
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleEntityTransfer(this);
    }
}
