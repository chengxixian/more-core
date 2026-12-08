package io.github.chengxixian.dsl.protocol;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Base contract for internal Proxy &lt;-&gt; Worker tunnel packets.
 */
public interface DslPacket<L> {
    int packetId();

    void write(FriendlyByteBuf buf);

    void handle(L listener);
}
