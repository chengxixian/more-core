package io.github.chengxixian.dsl.protocol;

import com.mojang.authlib.GameProfile;
import io.github.chengxixian.dsl.core.sync.TimeSyncCoordinator.TimeSnapshot;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DslByteBufHelper {
    private DslByteBufHelper() {
    }

    public static void writeGameProfile(FriendlyByteBuf buf, GameProfile profile) {
        ByteBufCodecs.GAME_PROFILE.encode(buf, profile);
    }

    public static GameProfile readGameProfile(FriendlyByteBuf buf) {
        return ByteBufCodecs.GAME_PROFILE.decode(buf);
    }

    public static void writeComponent(FriendlyByteBuf buf, Component component) {
        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.encode(buf, component);
    }

    public static Component readComponent(FriendlyByteBuf buf) {
        return ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.decode(buf);
    }

    public static void writeNbt(FriendlyByteBuf buf, CompoundTag tag) {
        ByteBufCodecs.TRUSTED_COMPOUND_TAG.encode(buf, tag);
    }

    public static CompoundTag readNbt(FriendlyByteBuf buf) {
        return ByteBufCodecs.TRUSTED_COMPOUND_TAG.decode(buf);
    }

    public static void writeClientInfo(FriendlyByteBuf buf, ClientInformation info) {
        info.write(buf);
    }

    public static ClientInformation readClientInfo(FriendlyByteBuf buf) {
        return new ClientInformation(buf);
    }

    public static void writeDimension(FriendlyByteBuf buf, ResourceKey<Level> dimension) {
        Identifier.STREAM_CODEC.encode(buf, dimension.identifier());
    }

    public static ResourceKey<Level> readDimension(FriendlyByteBuf buf) {
        Identifier id = Identifier.STREAM_CODEC.decode(buf);
        return ResourceKey.create(Registries.DIMENSION, id);
    }

    public static void writeIntList(FriendlyByteBuf buf, List<Integer> list) {
        buf.writeVarInt(list.size());
        for (int v : list) {
            buf.writeVarInt(v);
        }
    }

    public static List<Integer> readIntList(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<Integer> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(buf.readVarInt());
        }
        return list;
    }

    public static void writeTimeMap(FriendlyByteBuf buf, Map<String, TimeSnapshot> map) {
        buf.writeVarInt(map.size());
        for (Map.Entry<String, TimeSnapshot> entry : map.entrySet()) {
            buf.writeUtf(entry.getKey());
            buf.writeVarLong(entry.getValue().gameTime());
            buf.writeLong(entry.getValue().dayTime());
        }
    }

    public static Map<String, TimeSnapshot> readTimeMap(FriendlyByteBuf buf) {
        int size = buf.readVarInt();
        Map<String, TimeSnapshot> map = new HashMap<>(size);
        for (int i = 0; i < size; i++) {
            String key = buf.readUtf();
            long gameTime = buf.readVarLong();
            long dayTime = buf.readLong();
            map.put(key, new TimeSnapshot(gameTime, dayTime));
        }
        return map;
    }
}
