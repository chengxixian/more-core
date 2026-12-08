package io.github.chengxixian.dsl.proxy;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists each player's last known Worker ID and spatial coordinates in
 * {@code <playerDir>/<uuid>.dat} on the Proxy so reconnecting players are
 * routed back to the Worker holding their latest save (Thesis Sections 4.4.8 &amp; 4.4.12).
 */
public final class ProxyPlayerStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG_WORKER_ID = "dsl_last_worker_id";
    private static final String TAG_DIM = "dsl_last_dim";
    private static final String TAG_X = "dsl_last_x";
    private static final String TAG_Y = "dsl_last_y";
    private static final String TAG_Z = "dsl_last_z";

    private final Path playerDir;

    public ProxyPlayerStore(Path playerDir) {
        this.playerDir = playerDir;
    }

    public record SavedLocation(int workerId, ResourceKey<Level> dimension, double x, double y, double z) {
    }

    public Optional<SavedLocation> load(UUID uuid) {
        Path file = playerDir.resolve(uuid + ".dat");
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (!tag.contains(TAG_WORKER_ID)) {
                return Optional.empty();
            }
            int workerId = tag.getIntOr(TAG_WORKER_ID, 0);
            String rawDim = tag.getStringOr(TAG_DIM, "");
            Identifier dimLoc = !rawDim.isEmpty() ? Identifier.tryParse(rawDim) : Level.OVERWORLD.identifier();
            ResourceKey<Level> dim = dimLoc != null
                    ? ResourceKey.create(Registries.DIMENSION, dimLoc)
                    : Level.OVERWORLD;
            double x = tag.getDoubleOr(TAG_X, 0.0);
            double y = tag.getDoubleOr(TAG_Y, 64.0);
            double z = tag.getDoubleOr(TAG_Z, 0.0);
            return Optional.of(new SavedLocation(workerId, dim, x, y, z));
        } catch (IOException e) {
            LOGGER.warn("Failed to read Proxy player location for {}", uuid, e);
            return Optional.empty();
        }
    }

    public void save(UUID uuid, SavedLocation loc) {
        try {
            Files.createDirectories(playerDir);
            Path file = playerDir.resolve(uuid + ".dat");
            CompoundTag tag = Files.exists(file)
                    ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())
                    : new CompoundTag();
            tag.putInt(TAG_WORKER_ID, loc.workerId());
            tag.putString(TAG_DIM, loc.dimension().identifier().toString());
            tag.putDouble(TAG_X, loc.x());
            tag.putDouble(TAG_Y, loc.y());
            tag.putDouble(TAG_Z, loc.z());
            NbtIo.writeCompressed(tag, file);
        } catch (IOException e) {
            LOGGER.warn("Failed to save Proxy player location for {}", uuid, e);
        }
    }
}
