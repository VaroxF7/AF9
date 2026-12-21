// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.worldgen;

import com.ferreusveritas.dynamictrees.api.worldgen.BiomePropertySelectors;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public class BiomeDatabase {
    public Entry getEntry(Holder<Biome> biome) { return null; }
    public BiomePropertySelectors.DensitySelector getDensitySelector(Holder<Biome> biome) { return null; }
    public Function<Integer, Integer> getMultipass(Holder<Biome> biome) { return null; }

    public static class Entry {
    }
}
