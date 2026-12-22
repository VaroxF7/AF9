// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.worldgen;

import net.minecraft.resources.ResourceLocation;

public class BiomeDatabases {
    public static BiomeDatabase getDefault() { return null; }
    public static BiomeDatabase getDimensionalOrDefault(ResourceLocation dimension) { return null; }
}
