package com.gregtechceu.gtceu.api.misc;

import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.function.BiFunction;
import java.util.function.Supplier;

/** Data stored with a level, which is written and read as NBT by the class itself. */
public abstract class GTSavedData extends SavedData {

    public abstract CompoundTag save(CompoundTag tag, HolderLookup.Provider registries);

    /**
     * Returns the data of the given name of a level.
     *
     * @param create called if the level has none yet
     * @param load   called to read what {@link #save} wrote
     */
    public static <T extends GTSavedData> T getOrCreate(ServerLevel level, String name, Supplier<T> create,
                                                        BiFunction<CompoundTag, HolderLookup.Provider, T> load) {
        HolderLookup.Provider registries = level.registryAccess();
        return level.getDataStorage().computeIfAbsent(new SavedDataType<>(GTCEu.id(name), create, CompoundTag.CODEC
                .xmap(tag -> load.apply(tag, registries), data -> data.save(new CompoundTag(), registries))));
    }
}
