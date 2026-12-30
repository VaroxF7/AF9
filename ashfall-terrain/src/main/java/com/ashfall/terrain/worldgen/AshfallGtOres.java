package com.ashfall.terrain.worldgen;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.logging.LogUtils;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import org.slf4j.Logger;

/**
 * Safety net for GregTechCEu ore veins.
 *
 * <p>
 * GTCEu places its ore veins from a mixin at the tail of {@code ChunkGenerator.applyBiomeDecoration}. Its ore
 * <em>indicators</em> (surface hints) read the terrain height of positions several chunks away, which a
 * {@code WorldGenRegion} refuses with "We are asking a region for a chunk out of bound". The exception comes out of the
 * mixin before it placed a single vein, so every chunk it hit lost its ores (and Novigen used to swallow the error
 * silently).
 *
 * <p>
 * When that happens, this class places the veins of the chunk itself, through GTCEu's own {@code OrePlacer} (same
 * cache, same random, same vein data, so the result is exactly what GTCEu would have placed) and skips only the
 * indicators. Everything is done by reflection so Novigen keeps no hard dependency on GTCEu; without GTCEu it does
 * nothing.
 */
final class AshfallGtOres {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean LOGGED_FALLBACK = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FAILURE = new AtomicBoolean();

    private static boolean resolved;
    private static boolean available;
    private static Field placerField;
    private static Method getOreGenCache;
    private static Method consumeChunkVeins;
    private static Method placeVein;
    private static Class<?> placerClass;

    private AshfallGtOres() {}

    /** Places the veins around/in {@code chunk} when GTCEu's own decoration tail was aborted. */
    static void placeVeinsFallback(ChunkGenerator generator, WorldGenLevel level, ChunkAccess chunk, RuntimeException cause) {
        if (LOGGED_FALLBACK.compareAndSet(false, true)) {
            LOGGER.warn("Novigen: GregTech ore placement hit an out-of-region lookup in chunk {} and was aborted; placing "
                    + "the ore veins directly (ore indicators are skipped for such chunks). Cause: {}",
                    chunk.getPos(), String.valueOf(cause));
        }
        try {
            resolve();
            if (!available) return;
            Object placer = placerField.get(generator);
            if (placer == null) return;
            Object cache = getOreGenCache.invoke(placer);
            List<?> veins = (List<?>) consumeChunkVeins.invoke(cache, level, generator, chunk);
            ChunkPos pos = chunk.getPos();
            XoroshiroRandomSource random = new XoroshiroRandomSource(level.getSeed() ^ pos.pack());
            try (BulkSectionAccess access = new BulkSectionAccess(level)) {
                for (Object vein : veins) {
                    placeVein.invoke(placer, pos, random, access, vein, null);
                }
            }
        } catch (InvocationTargetException e) {
            logFailure(e.getCause() != null ? e.getCause() : e);
        } catch (Throwable t) {
            logFailure(t);
        }
    }

    private static void logFailure(Throwable t) {
        if (LOGGED_FAILURE.compareAndSet(false, true)) {
            LOGGER.error("Novigen: could not place GregTech ore veins directly", t);
        }
    }

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            placerClass = Class.forName("com.gregtechceu.gtceu.api.data.worldgen.ores.OrePlacer");
            for (Field f : ChunkGenerator.class.getDeclaredFields()) {
                if (f.getType() == placerClass) {
                    f.setAccessible(true);
                    placerField = f;
                    break;
                }
            }
            if (placerField == null) return; // GTCEu mixin not applied
            getOreGenCache = placerClass.getMethod("getOreGenCache");
            Class<?> cacheClass = getOreGenCache.getReturnType();
            consumeChunkVeins = cacheClass.getMethod("consumeChunkVeins", WorldGenLevel.class, ChunkGenerator.class,
                    ChunkAccess.class);
            for (Method m : placerClass.getMethods()) {
                if (m.getName().equals("placeVein") && m.getParameterCount() == 5) {
                    placeVein = m;
                    break;
                }
            }
            available = placeVein != null;
        } catch (ClassNotFoundException e) {
            // no GregTechCEu: nothing to do
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Novigen: GregTech ore placer not usable for the fallback", e);
        }
    }
}
