package com.ashfall.terrain.worldgen;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/** Switches {@link TerraTreeSpacing} on when Dynamic Trees is installed (that class names classes of the mod and must not be loaded without it). */
public final class TerraTreeSeeding {
    private static volatile boolean installed;

    private TerraTreeSeeding() {}

    public static void install() {
        if (installed || ModList.get() == null || !ModList.get().isLoaded("dynamictrees")) return;
        installed = true;
        try {
            TerraTreeSpacing.install();
        } catch (LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Terra: this version of Dynamic Trees cannot be tied to the world seed ({})", e.toString());
        }
    }

    /** see {@link TerraTreeSpacing#warmUp}; to be called before several threads generate a world at once */
    public static void warmUp(TerraBiomeSource biomes, ResourceLocation dimension) {
        if (!installed) return;
        try {
            TerraTreeSpacing.warmUp(biomes, dimension);
        } catch (LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().debug("Terra: no Dynamic Trees data to look up yet ({})", e.toString());
        }
    }
}
