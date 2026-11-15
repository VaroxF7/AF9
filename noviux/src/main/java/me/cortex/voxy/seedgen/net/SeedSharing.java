package me.cortex.voxy.seedgen.net;

import me.cortex.voxy.seedgen.terrain.WorldBasis;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Server seed sharing is not part of the Noviux port (client side only): the seed comes from the world's level.dat or a typed seed. */
public final class SeedSharing {
    private SeedSharing() {}

    public static WorldBasis sharedBasis(ResourceKey<Level> dimension) {
        return me.cortex.voxy.seedgen.SeedSource.basisFor(dimension);
    }
}
