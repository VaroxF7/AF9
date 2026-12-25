package novigen.worldgen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;

/**
 * Optional reflection bridge into DynamicTrees so {@link NovigenTrees} spawns real Dynamic Trees
 * (tapered branches, rooty soil, falling physics, regrowth) whenever DynamicTrees is installed.
 */
final class NovigenDynamicTrees {

    private NovigenDynamicTrees() {}

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Method levelContextCreate;
    private static Method levelContextDimName;
    private static Constructor<?> safeBoundsCtor;
    /** SafeChunkBounds.ANY_WG: no clipping and no light based leaf removal, what Dynamic Trees' own world generation passes; null if the mod lacks it */
    private static Object anyWorldGenBounds;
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
            try {
                anyWorldGenBounds = safeBoundsCls.getField("ANY_WG").get(null);
            } catch (ReflectiveOperationException e) {
                anyWorldGenBounds = null; // an older Dynamic Trees: keep the chunk bounds
            }
            getDimOrDefaultDb = biomeDbsCls.getMethod("getDimensionalOrDefault", ResourceLocation.class);
            dbGetEntry = biomeDbCls.getMethod("getEntry", Holder.class);
            entryGetSpeciesSelector = entryCls.getMethod("getSpeciesSelector");
            selectorGetSpecies = selectorCls.getMethod("getSpecies", BlockPos.class, BlockState.class, RandomSource.class);
            selectionIsHandled = selectionCls.getMethod("isHandled");
            selectionGetSpecies = selectionCls.getMethod("getSpecies");

            Field regField = speciesCls.getField("REGISTRY");
            speciesRegistry = regField.get(null);
            nullSpecies = speciesCls.getField("NULL_SPECIES").get(null);
            registryGet = speciesRegistry.getClass().getMethod("get", ResourceLocation.class);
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
            NovigenTrees.TreeKind fallbackKind,
            RandomSource rand
    ) {
        if (!isAvailable()) {
            return false;
        }
        try {
            Object levelCtx = levelContextCreate.invoke(null, level);
            if (levelCtx == null) return false;
            ResourceLocation dimName = (ResourceLocation) levelContextDimName.invoke(levelCtx);
            Object bounds = worldGenBounds(level, chunkPos);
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
                ResourceLocation fallbackId = fallbackSpeciesId(fallbackKind, rand);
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
            // the tree takes its shape from the level's random: tie it to the place, so it does not depend on what was generated before
            NovigenWorldgenContext.seedRandomAt(level, level.getSeed(), tx, tz);
            Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            Object ctx = genCtxCtor.newInstance(
                    levelCtx, species, originPos, rootPos.mutable(), biome, facing, radius, bounds
            );
            return (Boolean) speciesGenerate.invoke(species, ctx);
        } catch (Throwable t) {
            logOnce(t);
            return false;
        }
    }

    /**
     * The bounds a tree is generated with. Dynamic Trees' own world generation passes SafeChunkBounds.ANY_WG: with it the leaves are not aged
     * as in a growing world, where a leaf that cannot see the sky (and there is no sky light yet in a chunk that is being generated) is
     * removed again at once, and no leaf is clipped at the border of a chunk the tree reaches into. A tree grown with the real bounds
     * lost leaves for both reasons. Trees only stand in the middle of the chunk, so the region this generator may write to is enough.
     */
    private static Object worldGenBounds(WorldGenLevel level, ChunkPos chunkPos) throws ReflectiveOperationException {
        return anyWorldGenBounds != null ? anyWorldGenBounds : safeBoundsCtor.newInstance(level, chunkPos);
    }

    private static volatile boolean failureLogged;

    /** A tree that fails is left out; the first reason goes to the log, because a silent failure here means a world (or far terrain) without trees. */
    private static void logOnce(Throwable t) {
        if (failureLogged) return;
        failureLogged = true;
        Throwable cause = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
        com.mojang.logging.LogUtils.getLogger().warn("Novigen: a Dynamic Trees tree could not be grown, it is left out (told once)", cause);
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
            Object species = registryGet.invoke(speciesRegistry, new ResourceLocation(pool[rand.nextInt(pool.length)]));
            if (species == null || species == nullSpecies) return false;
            Object levelCtx = levelContextCreate.invoke(null, level);
            if (levelCtx == null) return false;
            Object bounds = worldGenBounds(level, chunkPos);
            BlockPos rootPos = new BlockPos(tx, ty - 1, tz);
            if (!(Boolean) isAcceptableSoilForWg.invoke(species, level, rootPos, ground)) return false;
            NovigenWorldgenContext.seedRandomAt(level, level.getSeed(), tx, tz);
            Object ctx = genCtxCtor.newInstance(levelCtx, species, new BlockPos(tx, ty, tz), rootPos.mutable(), biome,
                    Direction.Plane.HORIZONTAL.getRandomDirection(rand), 2 + rand.nextInt(2), bounds);
            return (Boolean) speciesGenerate.invoke(species, ctx);
        } catch (Throwable t) {
            logOnce(t);
            return false;
        }
    }

    /**
     * Grows a tree of a species that Novigen brings along (trees/novigen in the resources) or names itself. The caller rolls the place, the side the tree is turned to
     * and its reach (one of those the species has shapes for) from the seed; which of the shapes it gets follows the place too.
     */
    static boolean tryPlaceSpecies(WorldGenLevel level, ChunkPos chunkPos, ResourceLocation id, BlockPos origin, BlockState ground, Direction facing, int reach) {
        if (!isAvailable()) return false;
        try {
            Object species = registryGet.invoke(speciesRegistry, id);
            if (species == null || species == nullSpecies) return false;
            Object levelCtx = levelContextCreate.invoke(null, level);
            if (levelCtx == null) return false;
            BlockPos rootPos = origin.below();
            if (!(Boolean) isAcceptableSoilForWg.invoke(species, level, rootPos, ground)) return false;
            NovigenWorldgenContext.seedRandomAt(level, level.getSeed(), origin.getX(), origin.getZ());
            Object ctx = genCtxCtor.newInstance(levelCtx, species, origin, rootPos.mutable(), level.getBiome(origin), facing, reach, worldGenBounds(level, chunkPos));
            return (Boolean) speciesGenerate.invoke(species, ctx);
        } catch (Throwable t) {
            logOnce(t);
            return false;
        }
    }

    private static ResourceLocation fallbackSpeciesId(NovigenTrees.TreeKind kind, RandomSource rand) {
        return switch (kind) {
            case TALL_SPRUCE -> rand.nextFloat() < 0.30f
                    ? new ResourceLocation("dynamictrees", "mega_spruce")
                    : new ResourceLocation("dynamictrees", "spruce");
            case ALPINE_PINE -> new ResourceLocation("dynamictrees", "spruce");
            case GRAND_OAK -> new ResourceLocation("dynamictrees", "oak");
            case DARK_OAK -> new ResourceLocation("dynamictrees", "dark_oak");
            case TALL_BIRCH -> new ResourceLocation("dynamictrees", "birch");
            case ACACIA -> new ResourceLocation("dynamictrees", "acacia");
            case JUNGLE_GIANT -> new ResourceLocation("dynamictrees", "jungle");
            case MANGROVE -> new ResourceLocation("dynamictrees", "mangrove");
        };
    }
}
