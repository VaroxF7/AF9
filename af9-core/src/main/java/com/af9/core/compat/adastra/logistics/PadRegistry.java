package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The landing pads the cargo rockets know: every Ad Astra launch pad that has a Cargo Loader next to it, by the position
 * of its centre block, with a name the loader's screen edits. Kept in the overworld's data storage. The rocket's
 * destination list is made from this, and a pad that is gone (the block is not a launch pad any more) drops out when the
 * list is asked for ({@link #valid(MinecraftServer)}).
 */
public final class PadRegistry extends SavedData {

    private static final String NAME = "af9_landing_pads";

    /** A pad and its name. */
    public record Pad(GlobalPos pos, String name) {}

    private final Map<GlobalPos, String> pads = new LinkedHashMap<>();

    public static PadRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(PadRegistry::load, PadRegistry::new, NAME);
    }

    /** A new pad gets this name: "Pad" and where it is, which is short and unique enough. */
    public static String defaultName(GlobalPos pos) {
        String dimension = pos.dimension().location().getPath();
        BlockPos p = pos.pos();
        return "Pad " + dimension + " " + p.getX() + " " + p.getZ();
    }

    /** Adds the pad if it is new. @return its name */
    public String register(GlobalPos pos) {
        String name = pads.get(pos);
        if (name == null) {
            name = defaultName(pos);
            pads.put(pos, name);
            setDirty();
        }
        return name;
    }

    @Nullable
    public String name(GlobalPos pos) {
        return pads.get(pos);
    }

    public boolean contains(GlobalPos pos) {
        return pads.containsKey(pos);
    }

    /** Renames a pad; an empty name keeps the old one, a name is cut to 32 characters. */
    public void rename(GlobalPos pos, String name) {
        String clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || !pads.containsKey(pos)) return;
        if (clean.length() > 32) clean = clean.substring(0, 32);
        if (!clean.equals(pads.get(pos))) {
            pads.put(pos, clean);
            setDirty();
        }
    }

    public void remove(GlobalPos pos) {
        if (pads.remove(pos) != null) setDirty();
    }

    /** The pads that still are launch pads. A pad in a level that is not loaded is kept (its block cannot be asked). */
    public List<Pad> valid(MinecraftServer server) {
        List<Pad> list = new ArrayList<>();
        List<GlobalPos> gone = new ArrayList<>();
        for (Map.Entry<GlobalPos, String> entry : pads.entrySet()) {
            GlobalPos pos = entry.getKey();
            ServerLevel level = server.getLevel(pos.dimension());
            if (level == null) continue; // the dimension is not there (a removed mod): neither listed nor forgotten
            if (level.isLoaded(pos.pos()) && !LaunchPads.isPad(level, pos.pos())) {
                gone.add(pos);
                continue;
            }
            list.add(new Pad(pos, entry.getValue()));
        }
        gone.forEach(this::remove);
        return list;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<GlobalPos, String> entry : pads.entrySet()) {
            CompoundTag pad = new CompoundTag();
            pad.putString("Dimension", entry.getKey().dimension().location().toString());
            pad.putLong("Pos", entry.getKey().pos().asLong());
            pad.putString("Name", entry.getValue());
            list.add(pad);
        }
        tag.put("Pads", list);
        return tag;
    }

    public static PadRegistry load(CompoundTag tag) {
        PadRegistry registry = new PadRegistry();
        for (Tag entry : tag.getList("Pads", Tag.TAG_COMPOUND)) {
            CompoundTag pad = (CompoundTag) entry;
            ResourceLocation dimension = ResourceLocation.tryParse(pad.getString("Dimension"));
            if (dimension == null) continue;
            GlobalPos pos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(pad.getLong("Pos")));
            registry.pads.put(pos, pad.getString("Name"));
        }
        return registry;
    }

    /** Where a level key is: shortcut for the key of a level. */
    public static GlobalPos at(Level level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos.immutable());
    }
}
