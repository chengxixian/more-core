package io.github.chengxixian.dsl.protocol.serverbound;

import io.github.chengxixian.dsl.protocol.DslByteBufHelper;
import io.github.chengxixian.dsl.protocol.DslPacket;
import io.github.chengxixian.dsl.protocol.ServerboundInternalListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.UUID;

public record SbGlobalChatPacket(
        UUID senderUuid,
        String senderName,
        Component formattedMessage
) implements DslPacket<ServerboundInternalListener> {
    public static final int ID = 12;

    @Override
    public int packetId() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(senderUuid);
        buf.writeUtf(senderName);
        DslByteBufHelper.writeComponent(buf, formattedMessage);
    }

    public static SbGlobalChatPacket read(FriendlyByteBuf buf) {
        return new SbGlobalChatPacket(buf.readUUID(), buf.readUtf(), DslByteBufHelper.readComponent(buf));
    }

    @Override
    public void handle(ServerboundInternalListener listener) {
        listener.handleGlobalChat(this);
    }
}
