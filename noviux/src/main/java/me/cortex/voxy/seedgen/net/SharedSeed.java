package me.cortex.voxy.seedgen.net;

import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * The world generation settings a server sent this client on joining (see {@link SeedNet}): the {@code WorldGenSettings} compound of the server's
 * level.dat (seed and the generator of every dimension). Plain data with no client classes, so the network code can touch it on either side.
 */
public final class SharedSeed {
    private SharedSeed() {}

    private static volatile CompoundTag worldGen;

    public static void set(@Nullable CompoundTag tag) {
        worldGen = tag;
    }

    public static void clear() {
        worldGen = null;
    }

    /** the server's WorldGenSettings, null when not connected to a server that shares it */
    public static @Nullable CompoundTag worldGen() {
        return worldGen;
    }
}
