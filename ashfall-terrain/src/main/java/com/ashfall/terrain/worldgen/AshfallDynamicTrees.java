package com.ashfall.terrain.worldgen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * Optional reflection bridge into DynamicTrees so {@link AshfallTrees} spawns real Dynamic Trees
 * (tapered branches, rooty soil, falling physics, regrowth) whenever DynamicTrees is installed.
 */
final class AshfallDynamicTrees {

    private AshfallDynamicTrees() {}

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Method levelContextCreate;
    private static Method levelContextDimName;
    private static Constructor<?> safeBoundsCtor;
    private static Method getDimOrDefaultDb;
    private static Method dbGetEntry;
    private static Method entryGetSpeciesSelector;
    private static Method selectorGetSpecies;
    private static Method selectionIsHandled;
    private static Method selectionGetSpecies;
    private static Object speciesRegistry;
    private static Object nullSpecies;
    private static Method registryGet;
    private static Method isAcceptableSoilForWg;
    private static Constructor<?> genCtxCtor;
    private static Method speciesGenerate;

    static boolean isAvailable() {
        if (!initialized) {
            init();
        }
        return available;
    }

    private static synchronized void init() {
        if (initialized) return;
        try {
            if (!ModList.get().isLoaded("dynamictrees")) {
                initialized = true;
                available = false;
                return;
            }
            Class<?> levelCtxCls = Class.forName("com.ferreusveritas.dynamictrees.util.LevelContext");
            Class<?> safeBoundsCls = Class.forName("com.ferreusveritas.dynamictrees.util.SafeChunkBounds");
            Class<?> biomeDbsCls = Class.forName("com.ferreusveritas.dynamictrees.worldgen.BiomeDatabases");
            Class<?> biomeDbCls = Class.forName("com.ferreusveritas.dynamictrees.worldgen.BiomeDatabase");
            Class<?> entryCls = Class.forName("com.ferreusveritas.dynamictrees.worldgen.BiomeDatabase$Entry");
            Class<?> selectorCls = Class.forName("com.ferreusveritas.dynamictrees.api.worldgen.BiomePropertySelectors$SpeciesSelector");
            Class<?> selectionCls = Class.forName("com.ferreusveritas.dynamictrees.api.worldgen.BiomePropertySelectors$SpeciesSelection");
            Class<?> speciesCls = Class.forName("com.ferreusveritas.dynamictrees.tree.species.Species");
            Class<?> genCtxCls = Class.forName("com.ferreusveritas.dynamictrees.worldgen.GenerationContext");

            levelContextCreate = levelCtxCls.getMethod("create", LevelAccessor.class);
            levelContextDimName = levelCtxCls.getMethod("dimensionName");
            safeBoundsCtor = safeBoundsCls.getConstructor(WorldGenLevel.class, ChunkPos.class);
            getDimOrDefaultDb = biomeDbsCls.getMethod("getDimensionalOrDefault", Identifier.class);
            dbGetEntry = biomeDbCls.getMethod("getEntry", Holder.class);
            entryGetSpeciesSelector = entryCls.getMethod("getSpeciesSelector");
            selectorGetSpecies = selectorCls.getMethod("getSpecies", BlockPos.class, BlockState.class, RandomSource.class);
            selectionIsHandled = selectionCls.getMethod("isHandled");
            selectionGetSpecies = selectionCls.getMethod("getSpecies");

            Field regField = speciesCls.getField("REGISTRY");
            speciesRegistry = regField.get(null);
            nullSpecies = speciesCls.getField("NULL_SPECIES").get(null);
            registryGet = speciesRegistry.getClass().getMethod("get", Identifier.class);
            isAcceptableSoilForWg = speciesCls.getMethod("isAcceptableSoilForWorldgen", LevelAccessor.class, BlockPos.class, BlockState.class);
            genCtxCtor = genCtxCls.getConstructor(
                    levelCtxCls, speciesCls, BlockPos.class, BlockPos.MutableBlockPos.class,
                    Holder.class, Direction.class, int.class, safeBoundsCls
            );
            speciesGenerate = speciesCls.getMethod("generate", genCtxCls);
            available = true;
        } catch (Throwable t) {
            available = false;
        } finally {
            initialized = true;
        }
    }

    static boolean tryPlaceTree(
            WorldGenLevel level,
            ChunkPos chunkPos,
            Holder<Biome> biome,
            int tx,
            int ty,
            int tz,
            BlockState ground,
            AshfallTrees.TreeKind fallbackKind,
            RandomSource rand
    ) {
        if (!isAvailable()) {
            return false;
        }
        try {
            Object levelCtx = levelContextCreate.invoke(null, level);
            if (levelCtx == null) return false;
            Identifier dimName = (Identifier) levelContextDimName.invoke(levelCtx);
            Object bounds = safeBoundsCtor.newInstance(level, chunkPos);
            BlockPos originPos = new BlockPos(tx, ty, tz);
            BlockPos rootPos = new BlockPos(tx, ty - 1, tz);

            Object species = null;
            Object db = getDimOrDefaultDb.invoke(null, dimName);
            if (db != null) {
                Object entry = dbGetEntry.invoke(db, biome);
                if (entry != null) {
                    Object selector = entryGetSpeciesSelector.invoke(entry);
                    if (selector != null) {
                        Object sel = selectorGetSpecies.invoke(selector, originPos, ground, rand);
                        if (sel != null && (Boolean) selectionIsHandled.invoke(sel)) {
                            Object cand = selectionGetSpecies.invoke(sel);
                            if (cand != null && cand != nullSpecies) {
                                species = cand;
                            }
                        }
                    }
                }
            }

            if (species == null) {
                Identifier fallbackId = fallbackSpeciesId(fallbackKind, rand);
                Object cand = registryGet.invoke(speciesRegistry, fallbackId);
                if (cand != null && cand != nullSpecies) {
                    species = cand;
                }
            }

            if (species == null) {
                return false;
            }
            if (!(Boolean) isAcceptableSoilForWg.invoke(species, level, rootPos, ground)) {
                return false;
            }

            int radius = 3 + rand.nextInt(3);
            Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            Object ctx = genCtxCtor.newInstance(
                    levelCtx, species, originPos, rootPos.mutable(), biome, facing, radius, bounds
            );
            return (Boolean) speciesGenerate.invoke(species, ctx);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final String[] BUSH_COLD = {"dtbop:spruce_twiglet", "dtbop:maple_twiglet", "dtbop:spruce_undergrowth", "dynamictrees:oak_undergrowth"};
    private static final String[] BUSH_TEMPERATE = {"dynamictrees:oak_undergrowth", "dtbop:oak_twiglet", "dtbop:flowering_oak_undergrowth", "dynamictrees:oak_undergrowth"};
    private static final String[] BUSH_DRY = {"dtbop:acacia_undergrowth", "dtbop:acacia_twiglet", "dtbop:oak_twiglet"};
    private static final String[] BUSH_JUNGLE = {"dynamictrees:jungle_undergrowth", "dtbop:jungle_twiglet", "dtbop:flowering_oak_undergrowth"};

    /** Places a Dynamic Trees bush or shrub (undergrowth or twiglet species) picked by climate. False if none is installed or it did not fit. */
    static boolean tryPlaceBush(WorldGenLevel level, ChunkPos chunkPos, Holder<Biome> biome, int tx, int ty, int tz,
            BlockState ground, float temp, float rain, RandomSource rand) {
        if (!isAvailable()) return false;
        try {
            String[] pool = temp < 0.2f ? BUSH_COLD : temp > 0.6f && rain > 0.2f ? BUSH_JUNGLE : (temp > 0.4f && rain < 0.1f ? BUSH_DRY : BUSH_TEMPERATE);
            Object species = registryGet.invoke(speciesRegistry, Identifier.parse(pool[rand.nextInt(pool.length)]));
            if (species == null || species == nullSpecies) return false;
            Object levelCtx = levelContextCreate.invoke(null, level);
            if (levelCtx == null) return false;
            Object bounds = safeBoundsCtor.newInstance(level, chunkPos);
            BlockPos rootPos = new BlockPos(tx, ty - 1, tz);
            if (!(Boolean) isAcceptableSoilForWg.invoke(species, level, rootPos, ground)) return false;
            Object ctx = genCtxCtor.newInstance(levelCtx, species, new BlockPos(tx, ty, tz), rootPos.mutable(), biome,
                    Direction.Plane.HORIZONTAL.getRandomDirection(rand), 2 + rand.nextInt(2), bounds);
            return (Boolean) speciesGenerate.invoke(species, ctx);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Identifier fallbackSpeciesId(AshfallTrees.TreeKind kind, RandomSource rand) {
        return switch (kind) {
            case TALL_SPRUCE -> rand.nextFloat() < 0.30f
                    ? Identifier.fromNamespaceAndPath("dynamictrees", "mega_spruce")
                    : Identifier.fromNamespaceAndPath("dynamictrees", "spruce");
            case ALPINE_PINE -> Identifier.fromNamespaceAndPath("dynamictrees", "spruce");
            case GRAND_OAK -> Identifier.fromNamespaceAndPath("dynamictrees", "oak");
            case DARK_OAK -> Identifier.fromNamespaceAndPath("dynamictrees", "dark_oak");
            case TALL_BIRCH -> Identifier.fromNamespaceAndPath("dynamictrees", "birch");
            case ACACIA -> Identifier.fromNamespaceAndPath("dynamictrees", "acacia");
            case JUNGLE_GIANT -> Identifier.fromNamespaceAndPath("dynamictrees", "jungle");
            case MANGROVE -> Identifier.fromNamespaceAndPath("dynamictrees", "mangrove");
        };
    }
}
