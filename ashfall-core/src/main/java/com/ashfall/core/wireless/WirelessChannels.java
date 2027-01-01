package com.ashfall.core.wireless;

import com.ashfall.core.AshfallCore;
import net.minecraft.world.level.saveddata.SavedDataType;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The wireless energy channels, saved with the world (overworld data, "ashfall:wireless"). Every Wireless Energy
 * Transmitter owns one channel: it pushes the energy its multiblock gives it into the channel's buffer, and every
 * Wireless Energy Receiver linked to the channel draws from that buffer. The channel lives in the world's saved data,
 * so the two ends only need their own chunks loaded: any distance, any dimension.
 */
public final class WirelessChannels extends SavedData {

    private static final Codec<WirelessChannels> CODEC = CompoundTag.CODEC.xmap(WirelessChannels::load, WirelessChannels::save);
    private static final SavedDataType<WirelessChannels> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "wireless"), WirelessChannels::new, CODEC);

    private final Map<UUID, Channel> channels = new HashMap<>();

    /** One transmitter's channel: its buffer, voltage and amperage, and where the transmitter is. */
    public static final class Channel {

        public final UUID id;
        public long stored;
        public long capacity;
        public long voltage;
        public long amperage;
        public Identifier dimension;
        public BlockPos pos = BlockPos.ZERO;

        Channel(UUID id) {
            this.id = id;
        }

        /** Takes up to the amount out of the buffer; returns what it took. */
        public long take(long amount) {
            long taken = Math.max(0, Math.min(amount, stored));
            stored -= taken;
            return taken;
        }

        /** Puts up to the amount into the buffer; returns what fitted. */
        public long put(long amount) {
            long room = Math.max(0, capacity - stored);
            long put = Math.max(0, Math.min(amount, room));
            stored += put;
            return put;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.store("id", UUIDUtil.CODEC, id);
            tag.putLong("stored", stored);
            tag.putLong("capacity", capacity);
            tag.putLong("voltage", voltage);
            tag.putLong("amperage", amperage);
            if (dimension != null) tag.putString("dimension", dimension.toString());
            tag.putLong("pos", pos.asLong());
            return tag;
        }

        static Channel load(CompoundTag tag) {
            Channel channel = new Channel(tag.read("id", UUIDUtil.CODEC).orElseThrow());
            channel.stored = tag.getLongOr("stored", 0L);
            channel.capacity = tag.getLongOr("capacity", 0L);
            channel.voltage = tag.getLongOr("voltage", 0L);
            channel.amperage = tag.getLongOr("amperage", 0L);
            if (tag.contains("dimension")) channel.dimension = Identifier.tryParse(tag.getStringOr("dimension", ""));
            channel.pos = BlockPos.of(tag.getLongOr("pos", 0L));
            return channel;
        }
    }

    public static WirelessChannels get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Channel get(UUID id) {
        return id == null ? null : channels.get(id);
    }

    public Channel getOrCreate(UUID id) {
        return channels.computeIfAbsent(id, key -> {
            setDirty();
            return new Channel(key);
        });
    }

    public void remove(UUID id) {
        if (id != null && channels.remove(id) != null) setDirty();
    }

    private CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Channel channel : channels.values()) list.add(channel.save());
        tag.put("channels", list);
        return tag;
    }

    static WirelessChannels load(CompoundTag tag) {
        WirelessChannels data = new WirelessChannels();
        for (Tag entry : tag.getListOrEmpty("channels")) {
            Channel channel = Channel.load((CompoundTag) entry);
            data.channels.put(channel.id, channel);
        }
        return data;
    }
}
