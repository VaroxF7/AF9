package me.cortex.voxy.forge.mapsync;

import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.EnumSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds a stand-in {@link LevelChunk} for one chunk column out of the Noviux LOD store, so that map mods (FTB Chunks, JourneyMap) can draw it with
 * their own code exactly like a chunk the player has loaded. The chunk is never added to the level, no light engine and no server is touched
 * (client side, cosmetic only). Each of the 256 columns keeps its top few voxels of the finest LOD level that has data for it: a voxel of level L
 * covers 2^L blocks per axis, so coarse levels give a blocky but correctly coloured and correctly high map.
 */
public final class LodChunkBuilder {
    private LodChunkBuilder() {}

    /** how many non-air voxels below the surface are kept per column (water needs a floor, the map mods look a few blocks down) */
    private static final int KEEP = 6;
    private static final int MAX_LOD = WorldEngine.MAX_LOD_LAYER;

    private static final class Scratch {
        final int[][] topY = new int[256][KEEP];
        final int[][] extent = new int[256][KEEP];
        final BlockState[][] states = new BlockState[256][KEEP];
        final int[] count = new int[256];
        final int[] biomeId = new int[256];
        final boolean[] done = new boolean[256];
        final BlockState[] stateCache = new BlockState[1 << 16];
        Mapper mapper;
        void clear() {
            java.util.Arrays.fill(count, 0);
            java.util.Arrays.fill(done, false);
            for (BlockState[] a : states) java.util.Arrays.fill(a, null);
        }
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    public static final class Result {
        public final LevelChunk chunk;
        /** finest level used by any column (0 = real block resolution) */
        public final int finestLevel;
        /** coarsest level used by any column */
        public final int coarsestLevel;
        Result(LevelChunk chunk, int finest, int coarsest) {
            this.chunk = chunk;
            this.finestLevel = finest;
            this.coarsestLevel = coarsest;
        }
    }

    /** biome id of the LOD mapper -> registry holder (null = unknown biome, the default stays) */
    private static final ConcurrentHashMap<String, Holder<Biome>> BIOMES = new ConcurrentHashMap<>();

    private static Holder<Biome> biome(ClientLevel level, Mapper mapper, int biomeId) {
        String name;
        try {
            name = mapper.getBiomeName(biomeId);
        } catch (Throwable t) {
            return null;
        }
        if (name == null) return null;
        Holder<Biome> cached = BIOMES.get(name);
        if (cached != null) return cached;
        ResourceLocation rl = ResourceLocation.tryParse(name);
        if (rl == null) return null;
        Registry<Biome> reg = level.registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> h = reg.getHolder(ResourceKey.create(Registries.BIOME, rl)).orElse(null);
        if (h != null) BIOMES.put(name, h);
        return h;
    }

    /** BlockState of a LOD mapping id, cached per block id by the caller */
    private static BlockState state(Mapper mapper, long id, BlockState[] cache) {
        int bid = Mapper.getBlockId(id);
        if (bid < 0) return null;
        BlockState s = bid < cache.length ? cache[bid] : null;
        if (s == null) {
            s = mapper.getBlockStateFromBlockId(bid);
            if (s != null && bid < cache.length) cache[bid] = s;
        }
        return s;
    }

    /**
     * @return the stand-in chunk, or null when the LOD store has nothing for this column of chunks. Blocking disk reads: call on a worker thread.
     */
    public static Result build(WorldEngine engine, ClientLevel level, int cx, int cz) {
        Mapper mapper = engine.getMapper();
        final int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight();
        //per column: voxels found (top first), as absolute block y of the voxel bottom, its extent and its state
        //scratch arrays are reused by the (single) worker thread: no per-chunk garbage except the stand-in chunk itself
        final Scratch sc = SCRATCH.get();
        sc.clear();
        if (sc.mapper != mapper) {
            sc.mapper = mapper;
            java.util.Arrays.fill(sc.stateCache, null);
        }
        final int[][] topY = sc.topY;
        final int[][] extent = sc.extent;
        final BlockState[][] states = sc.states;
        final int[] count = sc.count;
        final int[] biomeId = sc.biomeId;
        final boolean[] done = sc.done;
        final BlockState[] stateCache = sc.stateCache;
        int filled = 0;
        int finest = MAX_LOD + 1, coarsest = -1;

        for (int lvl = 0; lvl <= MAX_LOD && filled < 256; lvl++) {
            final int sx = (cx << 4) >> (5 + lvl), sz = (cz << 4) >> (5 + lvl);
            final int topSy = (maxY - 1) >> (5 + lvl), botSy = minY >> (5 + lvl);
            WorldSection[] secs = new WorldSection[topSy - botSy + 1];
            boolean any = false;
            try {
                for (int sy = topSy; sy >= botSy; sy--) {
                    WorldSection s = engine.acquireIfExists(lvl, sx, sy, sz);
                    secs[topSy - sy] = s;
                    any |= s != null;
                }
                if (!any) continue;
                boolean usedHere = false;
                for (int bz = 0; bz < 16; bz++) {
                    for (int bx = 0; bx < 16; bx++) {
                        int col = bz << 4 | bx;
                        if (done[col]) continue;
                        int vx = (((cx << 4) + bx) >> lvl) & 31, vz = (((cz << 4) + bz) >> lvl) & 31;
                        int n = 0;
                        boolean sawWaterOnly = true;
                        scan:
                        for (int sy = topSy; sy >= botSy; sy--) {
                            WorldSection s = secs[topSy - sy];
                            if (s == null) {
                                //a hole in the stack ends the column only when something was found already
                                if (n > 0) break;
                                continue;
                            }
                            long[] data = s._unsafeGetRawDataArray();
                            for (int vy = 31; vy >= 0; vy--) {
                                long id = data[WorldSection.getIndex(vx, vy, vz)];
                                if (Mapper.isAir(id)) {
                                    if (n > 0) break scan;//the first air below the surface voxels: caves are not drawn
                                    continue;
                                }
                                BlockState st = state(mapper, id, stateCache);
                                if (st == null || st.isAir()) continue;
                                if (n == 0) biomeId[col] = Mapper.getBiomeId(id);
                                int absVy = (sy << 5) + vy;
                                topY[col][n] = absVy << lvl;
                                extent[col][n] = 1 << lvl;
                                states[col][n] = st;
                                n++;
                                if (!st.getFluidState().isEmpty()) {
                                    //keep going until the floor under the water, plus one more voxel
                                } else {
                                    sawWaterOnly = false;
                                }
                                if (n >= KEEP) break scan;
                                if (!sawWaterOnly && n >= 3) break scan;
                            }
                        }
                        if (n > 0) {
                            count[col] = n;
                            done[col] = true;
                            filled++;
                            usedHere = true;
                        }
                    }
                }
                if (usedHere) {
                    finest = Math.min(finest, lvl);
                    coarsest = Math.max(coarsest, lvl);
                }
            } finally {
                for (WorldSection s : secs) if (s != null) s.release();
            }
        }
        if (filled == 0) return null;

        LevelChunk chunk = new LevelChunk(level, new ChunkPos(cx, cz));
        final int bx0 = cx << 4, bz0 = cz << 4;
        boolean[] touched = new boolean[chunk.getSectionsCount()];
        for (int col = 0; col < 256; col++) {
            if (!done[col]) continue;
            int lx = col & 15, lz = col >> 4;
            for (int i = 0; i < count[col]; i++) {
                BlockState st = states[col][i];
                int y0 = Math.max(minY, topY[col][i]), y1 = Math.min(maxY, topY[col][i] + extent[col][i]);
                //never more than 16 blocks of one coarse voxel, the heightmap sits at its top
                for (int y = y1 - 1; y >= y0; y--) {
                    int si = chunk.getSectionIndex(y);
                    chunk.getSection(si).setBlockState(lx, y & 15, lz, st, false);
                    touched[si] = true;
                }
            }
        }
        //biomes: one per 4x4 column cell (taken from the column in the middle of the cell), all heights of the touched sections
        for (int si = 0; si < touched.length; si++) {
            if (!touched[si]) continue;
            LevelChunkSection sec = chunk.getSection(si);
            if (!(sec.getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes)) continue;
            for (int qz = 0; qz < 4; qz++) {
                for (int qx = 0; qx < 4; qx++) {
                    int col = (qz * 4 + 1) << 4 | (qx * 4 + 1);
                    if (!done[col]) continue;
                    Holder<Biome> h = biome(level, mapper, biomeId[col]);
                    if (h == null) continue;
                    for (int qy = 0; qy < 4; qy++) biomes.set(qx, qy, qz, h);
                }
            }
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR));
        return new Result(chunk, finest, coarsest);
    }
}
