package com.ashfall.lod.seedgen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.core.Holder;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.slf4j.LoggerFactory;

/**
 * A shorter way through a generator that offers one for far terrain: everything that can be seen from outside comes out as in a real chunk, what is closed in
 * rock deep down is left out. Ashfall Terrain has it. A generator opts in with these four public methods, so neither mod needs the other:
 *
 * <pre>
 * Holder&lt;Biome&gt; farBiome(long seed, int blockX, int blockZ)                               // the biome at the ground of a column
 * void farTerrain(long seed, ChunkAccess chunk, StructureManager structures)              // the terrain step
 * void farFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structures)   // the feature step
 * void farFinish(ChunkAccess chunk)                                                       // once all neighbours are decorated
 * </pre>
 */
final class SeedFarTerrain {

    private static final boolean OFF = Boolean.getBoolean("ashfall.seedgen.fullTerrain");

    private final MethodHandle biome;
    private final MethodHandle terrain;
    private final MethodHandle features;
    private final MethodHandle finish;

    private SeedFarTerrain(MethodHandle biome, MethodHandle terrain, MethodHandle features, MethodHandle finish) {
        this.biome = biome;
        this.terrain = terrain;
        this.features = features;
        this.finish = finish;
    }

    /** Returns null if the generator has no such way. */
    static SeedFarTerrain of(ChunkGenerator generator) {
        if (OFF) {
            return null;
        }
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        Class<?> type = generator.getClass();
        try {
            return new SeedFarTerrain(
                    lookup.findVirtual(type, "farBiome", MethodType.methodType(Holder.class, long.class, int.class, int.class)).bindTo(generator),
                    lookup.findVirtual(type, "farTerrain", MethodType.methodType(void.class, long.class, ChunkAccess.class, StructureManager.class))
                            .bindTo(generator),
                    lookup.findVirtual(type, "farFeatures", MethodType.methodType(void.class, WorldGenLevel.class, ChunkAccess.class, StructureManager.class))
                            .bindTo(generator),
                    lookup.findVirtual(type, "farFinish", MethodType.methodType(void.class, ChunkAccess.class)).bindTo(generator));
        } catch (NoSuchMethodException e) {
            return null;
        } catch (IllegalAccessException e) {
            LoggerFactory.getLogger("ashfall_lod/seedgen").warn("The far terrain of {} cannot be used, SeedGen builds whole chunks", type.getName(), e);
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    Holder<Biome> biome(long seed, int blockX, int blockZ) {
        try {
            return (Holder<Biome>) (Holder) biome.invokeExact(seed, blockX, blockZ);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    void terrain(long seed, ChunkAccess chunk, StructureManager structures) {
        try {
            terrain.invokeExact(seed, chunk, structures);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    void features(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        try {
            features.invokeExact(level, chunk, structures);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    void finish(ChunkAccess chunk) {
        try {
            finish.invokeExact(chunk);
        } catch (Throwable t) {
            throw rethrow(t);
        }
    }

    private static RuntimeException rethrow(Throwable t) {
        if (t instanceof Error error) {
            throw error;
        }
        return t instanceof RuntimeException e ? e : new IllegalStateException(t);
    }
}
