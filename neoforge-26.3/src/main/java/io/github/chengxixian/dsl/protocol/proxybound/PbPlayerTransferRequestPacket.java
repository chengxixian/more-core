package io.github.chengxixian.dsl.protocol.proxybound;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ProxyboundInternalListener;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public record PbPlayerTransferRequestPacket(
        UUID playerUuid,
        GameProfile profile,
        ClientInformation clientInfo,
        byte connectionTypeId,
        int entityId,
        int sourceWorkerId,
        int targetWorkerId,
        ResourceKey<Level> dimension,
        CompoundTag playerData,
        List<Integer> activeFakeWorkers
) implements DslPacket<ProxyboundInternalListener> {
    public static final int ID = 107;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerUuid);
        DslByteBufHelper.writeGameProfile(buf, profile);
        DslByteBufHelper.writeClientInfo(buf, clientInfo);
        buf.writeByte(connectionTypeId);
        buf.writeVarInt(entityId);
        buf.writeVarInt(sourceWorkerId);
        buf.writeVarInt(targetWorkerId);
        DslByteBufHelper.writeDimension(buf, dimension);
        DslByteBufHelper.writeNbt(buf, playerData);
        DslByteBufHelper.writeIntList(buf, activeFakeWorkers);
    }

    public static PbPlayerTransferRequestPacket read(FriendlyByteBuf buf) {
        return new PbPlayerTransferRequestPacket(
                buf.readUUID(),
                DslByteBufHelper.readGameProfile(buf),
                DslByteBufHelper.readClientInfo(buf),
                buf.readByte(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                DslByteBufHelper.readDimension(buf),
                DslByteBufHelper.readNbt(buf),
                DslByteBufHelper.readIntList(buf)
        );
    }

    @Override
    public void handle(ProxyboundInternalListener listener) {
        listener.handlePlayerTransferRequest(this);
    }
}
