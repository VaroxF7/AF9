package me.cortex.voxy.seedgen.sample;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/** Minimal column sampler interface for StructureCover / ModStructures / PaintedChunks. */
public interface ColumnSampler {
    int surfaceHeight(int x, int z, SampleQuality quality, int stride);

    Holder<Biome> biome(int x, int y, int z);

    default int floatingSurfaceHeight(int x, int z) {
        return this.surfaceHeight(x, z, SampleQuality.STANDARD, 1);
    }

    default boolean solidAt(int x, int y, int z) {
        return y <= this.surfaceHeight(x, z, SampleQuality.STANDARD, 1);
    }
}
