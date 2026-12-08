package io.github.chengxixian.dsl.protocol.serverbound;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.UUID;

public record SbFakePlayerLoginPacket(
        UUID playerUuid,
        GameProfile profile,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        int viewDistance,
        byte connectionTypeId
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 4;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        DslByteBufHelper.writeGameProfile(buf, profile);
        DslByteBufHelper.writeDimension(buf, dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeVarInt(viewDistance);
        buf.writeByte(connectionTypeId);
    }

    public static SbFakePlayerLoginPacket read(FriendlyByteBuf buf) {
        return new SbFakePlayerLoginPacket(
                buf.readUUID(),
                DslByteBufHelper.readGameProfile(buf),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readByte()
        );
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleFakePlayerLogin(this);
    }
}
