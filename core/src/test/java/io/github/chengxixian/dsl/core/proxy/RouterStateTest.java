package io.github.chengxixian.dsl.core.proxy;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RouterStateTest {

    @Test
    void buffersInboundPacketsDuringMigrationInFifoOrder() {
        RouterState<String> router = new RouterState<>();
        UUID uuid = UUID.randomUUID();
        router.registerPlayer(uuid, 1);

        assertEquals(1, router.resolveDestinationOrBuffer(uuid, "pkt-before"));

        router.beginTransfer(uuid);
        assertTrue(router.isTransferring(uuid));
        assertEquals(-1, router.resolveDestinationOrBuffer(uuid, "pkt-1"));
        assertEquals(-1, router.resolveDestinationOrBuffer(uuid, "pkt-2"));
        assertEquals(-1, router.resolveDestinationOrBuffer(uuid, "pkt-3"));

        List<String> drained = router.completeTransfer(uuid, 2);
        assertFalse(router.isTransferring(uuid));
        assertEquals(List.of("pkt-1", "pkt-2", "pkt-3"), drained);
        assertEquals(2, router.resolveDestinationOrBuffer(uuid, "pkt-after"));
    }
}
