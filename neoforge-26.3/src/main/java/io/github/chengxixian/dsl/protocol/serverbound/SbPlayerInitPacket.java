package io.github.chengxixian.dsl.protocol.serverbound;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ClientInformation;

/**
 * Triggers initial local login on the destination Worker after the Proxy completes Handshake/Login/Configuration.
 */
public record SbPlayerInitPacket(
        GameProfile profile,
        ClientInformation clientInfo,
        int latency,
        boolean transferred,
        byte connectionTypeId,
        boolean hasOverridePos,
        double overrideX,
        double overrideY,
        double overrideZ
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 2;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        DslByteBufHelper.writeGameProfile(buf, profile);
        DslByteBufHelper.writeClientInfo(buf, clientInfo);
        buf.writeVarInt(latency);
        buf.writeBoolean(transferred);
        buf.writeByte(connectionTypeId);
        buf.writeBoolean(hasOverridePos);
        if (hasOverridePos) {
            buf.writeDouble(overrideX);
            buf.writeDouble(overrideY);
            buf.writeDouble(overrideZ);
        }
    }

    public static SbPlayerInitPacket read(FriendlyByteBuf buf) {
        GameProfile profile = DslByteBufHelper.readGameProfile(buf);
        ClientInformation info = DslByteBufHelper.readClientInfo(buf);
        int latency = buf.readVarInt();
        boolean transferred = buf.readBoolean();
        byte connType = buf.readByte();
        boolean hasOverride = buf.readBoolean();
        double x = 0, y = 0, z = 0;
        if (hasOverride) {
            x = buf.readDouble();
            y = buf.readDouble();
            z = buf.readDouble();
        }
        return new SbPlayerInitPacket(profile, info, latency, transferred, connType, hasOverride, x, y, z);
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handlePlayerInit(this);
    }
}
