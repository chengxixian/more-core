package io.github.chengxixian.dsl.protocol.proxybound;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public record PbFakePlayerLoginFanoutPacket(
        UUID playerUuid,
        GameProfile profile,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        int viewDistance,
        byte connectionTypeId,
        List<Integer> targetWorkers
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 104;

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
        DslByteBufHelper.writeIntList(buf, targetWorkers);
    }

    public static PbFakePlayerLoginFanoutPacket read(FriendlyByteBuf buf) {
        return new PbFakePlayerLoginFanoutPacket(
                buf.readUUID(),
                DslByteBufHelper.readGameProfile(buf),
                DslByteBufHelper.readDimension(buf),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readByte(),
                DslByteBufHelper.readIntList(buf)
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handleFakePlayerLoginFanout(this);
    }
}
