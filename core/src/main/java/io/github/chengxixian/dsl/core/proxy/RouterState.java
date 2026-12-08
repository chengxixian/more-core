package io.github.chengxixian.dsl.core.proxy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure thread-safe routing table and per-player FIFO migration buffer
 * backing the Proxy {@code Router} (Thesis Sections 4.4.4 and 4.4.9).
 *
 * @param <P> opaque packet type buffered during player migration
 */
public final class RouterState<P> {
    private final Map<UUID, Integer> playerRoutes = new ConcurrentHashMap<>();
    private final Map<UUID, Queue<P>> transferBuffers = new ConcurrentHashMap<>();
    private final Object transferLock = new Object();

    public void registerPlayer(UUID playerUuid, int workerId) {
        synchronized (transferLock) {
            playerRoutes.put(playerUuid, workerId);
            transferBuffers.remove(playerUuid);
        }
    }

    public Integer routeOf(UUID playerUuid) {
        return playerRoutes.get(playerUuid);
    }

    public boolean isTransferring(UUID playerUuid) {
        return transferBuffers.containsKey(playerUuid);
    }

    /**
     * Marks {@code playerUuid} as actively migrating so inbound packets are buffered in FIFO order.
     */
    public void beginTransfer(UUID playerUuid) {
        synchronized (transferLock) {
            transferBuffers.computeIfAbsent(playerUuid, ignored -> new ArrayDeque<>());
        }
    }

    /**
     * Either appends {@code packet} to the player's migration buffer (returning {@code -1})
     * or returns the current destination worker ID for immediate forwarding.
     *
     * @return destination worker ID, or {@code -1} if buffered (or {@code -2} if player unregistered)
     */
    public int resolveDestinationOrBuffer(UUID playerUuid, P packet) {
        synchronized (transferLock) {
            Queue<P> buffer = transferBuffers.get(playerUuid);
            if (buffer != null) {
                buffer.add(packet);
                return -1;
            }
            Integer workerId = playerRoutes.get(playerUuid);
            return workerId != null ? workerId : -2;
        }
    }

    /**
     * Atomically updates the player's route to {@code newWorkerId} and drains all buffered packets
     * in FIFO order for replay on the destination worker.
     */
    public List<P> completeTransfer(UUID playerUuid, int newWorkerId) {
        synchronized (transferLock) {
            playerRoutes.put(playerUuid, newWorkerId);
            Queue<P> buffer = transferBuffers.remove(playerUuid);
            if (buffer == null || buffer.isEmpty()) {
                return List.of();
            }
            return new ArrayList<>(buffer);
        }
    }

    public void removePlayer(UUID playerUuid) {
        synchronized (transferLock) {
            playerRoutes.remove(playerUuid);
            transferBuffers.remove(playerUuid);
        }
    }

    public int activePlayerCount() {
        return playerRoutes.size();
    }
}
