package io.github.chengxixian.dsl.protocol.serverbound;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.level.Level;

import java.util.List;

public record SbPlayerTransferPacket(
        GameProfile profile,
        ClientInformation clientInfo,
        byte connectionTypeId,
        int entityId,
        int sourceWorkerId,
        ResourceKey<Level> dimension,
        CompoundTag playerData,
        List<Integer> activeFakeWorkers
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 7;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        DslByteBufHelper.writeGameProfile(buf, profile);
        DslByteBufHelper.writeClientInfo(buf, clientInfo);
        buf.writeByte(connectionTypeId);
        buf.writeVarInt(entityId);
        buf.writeVarInt(sourceWorkerId);
        DslByteBufHelper.writeDimension(buf, dimension);
        DslByteBufHelper.writeNbt(buf, playerData);
        DslByteBufHelper.writeIntList(buf, activeFakeWorkers);
    }

    public static SbPlayerTransferPacket read(FriendlyByteBuf buf) {
        return new SbPlayerTransferPacket(
                DslByteBufHelper.readGameProfile(buf),
                DslByteBufHelper.readClientInfo(buf),
                buf.readByte(),
                buf.readVarInt(),
                buf.readVarInt(),
                DslByteBufHelper.readDimension(buf),
                DslByteBufHelper.readNbt(buf),
                DslByteBufHelper.readIntList(buf)
        );
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handlePlayerTransfer(this);
    }
}
