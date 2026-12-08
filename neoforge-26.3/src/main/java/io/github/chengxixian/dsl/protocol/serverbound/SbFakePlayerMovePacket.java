package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

public record SbFakePlayerMovePacket(
        UUID playerUuid,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 5;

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
    }

    public static SbFakePlayerMovePacket read(FriendlyByteBuf buf) {
        return new SbFakePlayerMovePacket(
                buf.readUUID(),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble()
        );
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleFakePlayerMove(this);
    }
}
