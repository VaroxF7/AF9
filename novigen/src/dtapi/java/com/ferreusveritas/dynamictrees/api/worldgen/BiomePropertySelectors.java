// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.api.worldgen;

import net.minecraft.util.RandomSource;

public final class BiomePropertySelectors {
    private BiomePropertySelectors() {}

    public interface DensitySelector {
        double getDensity(RandomSource random, double noiseDensity);
    }
}
