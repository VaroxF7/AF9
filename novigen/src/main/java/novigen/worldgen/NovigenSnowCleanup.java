package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Snow layers left floating where a tree was. The game's freeze pass (part of the biome decoration) covers canopies with snow layers; the
 * last Novigen passes ({@link NovigenTreeGuard}: trees on snowy peaks, {@link NovigenLeafSweep}: orphaned crowns) remove trees and leaves after
 * that, and the snow lying on them stayed in the air in the shape of the crown. Removing a leaf or log now also removes the snow layer on top
 * of it ({@link #clearAbove}), and a final pass over the chunk and its ring drops every snow layer with nothing solid under it (air, plants,
 * water), whatever left it there ({@link #dropUnsupported}).
 */
final class NovigenSnowCleanup {
    private NovigenSnowCleanup() {}

    /**
     * The smooth snow the surface rules lay on the ground of one chunk (a snow layer of two to seven eighths at the ground + 1, or a whole
     * block with a layer on top of it), taken before the biome features run and put back after them.
     *
     * <p>The game's own {@code freeze_top_layer} feature runs in every cold biome and replaces any snow layer under the sky with a one-layer snow,
     * so after the decoration pass every snowy column of the world was the same one eighth over a whole block and the smooth ramps the surface rules
     * had built were gone. The feature itself stays (it freezes water and snows the canopies and plain ground); only its overwrite of Novigen's
     * layers is undone, and only where the freeze left exactly its own one-layer snow on the same block as before, so a tree, a house, a plant or
     * a changed ground block keeps what the feature put there.
     */
    static final class Layers {
        private static final int NONE = Integer.MIN_VALUE;
        private final int minX;
        private final int minZ;
        private final int[] ground = new int[256];
        private final BlockState[] under = new BlockState[256];
        private final BlockState[] first = new BlockState[256];
        private final BlockState[] second = new BlockState[256];
        /** bare rock columns (stone under open air): the freeze feature's one-layer snow on them is removed again, rock stays clean rock */
        private final BlockState[] bareRock = new BlockState[256];
        private boolean any;

        private Layers(int minX, int minZ) {
            this.minX = minX;
            this.minZ = minZ;
            java.util.Arrays.fill(this.ground, NONE);
        }

        /** whether a layer of two or more eighths was found (a one-layer snow is what the freeze makes anyway) */
        boolean isEmpty() {
            return !this.any;
        }
    }

    /** @param groundAt the ground height of a column of the chunk by its index {@code lx * 16 + lz}, as the surface rules had it */
    static Layers remember(ChunkAccess chunk, java.util.function.IntUnaryOperator groundAt) {
        ChunkPos pos = chunk.getPos();
        Layers layers = new Layers(pos.getMinBlockX(), pos.getMinBlockZ());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int minY = chunk.getMinBuildHeight();
        int maxY = chunk.getMaxBuildHeight() - 1;
        // a layer of two or more eighths, or a snow block with one on top, needs snow in the chunk: when the palettes hold none, the ground of the 256 columns is not even asked for
        boolean snowy = false;
        for (LevelChunkSection section : chunk.getSections()) {
            if (!section.hasOnlyAir() && section.maybeHas(state -> state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK))) {
                snowy = true;
                break;
            }
        }
        if (!snowy) return layers;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int i = lx * 16 + lz;
                int g = groundAt.applyAsInt(i);
                if (g < minY || g + 2 > maxY) continue;
                BlockState a = chunk.getBlockState(at.set(layers.minX + lx, g + 1, layers.minZ + lz));
                BlockState b = chunk.getBlockState(at.set(layers.minX + lx, g + 2, layers.minZ + lz));
                if (a.isAir() && isRock(chunk.getBlockState(at.set(layers.minX + lx, g, layers.minZ + lz)))) {
                    layers.ground[i] = g;
                    layers.bareRock[i] = chunk.getBlockState(at);
                    layers.any = true;
                    continue;
                }
                boolean thick = a.is(Blocks.SNOW) && a.getValue(SnowLayerBlock.LAYERS) > 1;
                boolean thickTop = a.is(Blocks.SNOW_BLOCK) && b.is(Blocks.SNOW) && b.getValue(SnowLayerBlock.LAYERS) > 1;
                if (!thick && !thickTop) continue;
                layers.ground[i] = g;
                layers.under[i] = chunk.getBlockState(at.set(layers.minX + lx, g, layers.minZ + lz));
                layers.first[i] = a;
                layers.second[i] = b;
                layers.any = true;
            }
        }
        return layers;
    }

    /** puts back the layers {@link #remember} found where the freeze feature replaced them with its one-layer snow */
    static void restore(ChunkAccess chunk, Layers layers) {
        if (layers == null || layers.isEmpty()) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int i = lx * 16 + lz;
                int g = layers.ground[i];
                if (g == Layers.NONE) continue;
                int x = layers.minX + lx;
                int z = layers.minZ + lz;
                if (layers.bareRock[i] != null) {
                    BlockState now = chunk.getBlockState(at.set(x, g + 1, z));
                    if (now.is(Blocks.SNOW) && now.getValue(SnowLayerBlock.LAYERS) == 1 && chunk.getBlockState(at.set(x, g, z)) == layers.bareRock[i]) {
                        chunk.setBlockState(at.set(x, g + 1, z), Blocks.AIR.defaultBlockState(), false);
                    }
                    continue;
                }
                // from the bottom up, so a layer on a whole block is judged by the block that is under it now
                if (layers.first[i].is(Blocks.SNOW)) {
                    putBack(chunk, at.set(x, g + 1, z), layers.first[i], layers.under[i]);
                }
                if (layers.second[i].is(Blocks.SNOW)) {
                    putBack(chunk, at.set(x, g + 2, z), layers.second[i], layers.first[i]);
                }
            }
        }
    }

    /** The highest block of a rock prefab in a column ({@link NovigenRockHills}), as it was set. */
    record RockTop(int x, int y, int z, BlockState state) {}

    /**
     * The freeze feature again: over a rock it makes a one-layer snow of every layer of the rock's own snow, and dusts the ledges that were left bare. Both are put back.
     */
    static void restoreRocks(ChunkAccess chunk, java.util.List<RockTop> tops) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (RockTop top : tops) {
            boolean layer = top.state.is(Blocks.SNOW);
            BlockState now = chunk.getBlockState(at.set(top.x, layer ? top.y : top.y + 1, top.z));
            if (!now.is(Blocks.SNOW) || now.getValue(SnowLayerBlock.LAYERS) != 1) continue;
            if (layer) chunk.setBlockState(at, top.state, false);
            else if (chunk.getBlockState(at.below()) == top.state && isRock(top.state)) chunk.setBlockState(at, Blocks.AIR.defaultBlockState(), false);
        }
    }

    /** The first open block over every column of a chunk, by {@code lx * 16 + lz}. */
    static int[] tops(ChunkAccess chunk) {
        int[] tops = new int[256];
        for (int i = 0; i < 256; i++) tops[i] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, i >> 4, i & 15) + 1;
        return tops;
    }

    /**
     * Takes away the one-layer snow the freeze feature laid on ground that was open before ({@link #tops}). Whether that feature runs in a chunk depends on the
     * cave biomes under it, so in the Arctic, whose own biomes do without it, it whitened single chunks of bare rock.
     */
    static void dropNewSnow(ChunkAccess chunk, int[] tops) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < 256; i++) {
            BlockState now = chunk.getBlockState(at.set(minX + (i >> 4), tops[i], minZ + (i & 15)));
            if (!now.is(Blocks.SNOW) || now.getValue(SnowLayerBlock.LAYERS) != 1) continue;
            chunk.setBlockState(at, Blocks.AIR.defaultBlockState(), false);
            BlockState under = chunk.getBlockState(at.setY(tops[i] - 1));
            if (under.hasProperty(BlockStateProperties.SNOWY)) chunk.setBlockState(at, under.setValue(BlockStateProperties.SNOWY, false), false);
        }
    }

    /**
     * Takes away the snow the game's freeze pass laid on columns that {@link NovigenColumns#snowWeather} says are not snowed: the one-layer snow on
     * the ground and on the crowns of the trees, in every column of the chunk. Snow on a snow block, and the thicker layers of the surface rules,
     * stay.
     */
    static void stripOffSeasonSnow(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int maxY = level.getMaxBuildHeight() - 1;
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (NovigenColumns.snowWeather(biomes, x, z, ground, seaLevel)) continue;
                int top = Math.min(maxY, ground + 45);
                for (int y = top; y >= ground; y--) {
                    BlockState s = level.getBlockState(pos.set(x, y, z));
                    if (!s.is(Blocks.SNOW) || s.getValue(SnowLayerBlock.LAYERS) != 1) continue;
                    BlockState under = level.getBlockState(pos.below());
                    if (under.is(Blocks.SNOW_BLOCK) || under.is(Blocks.SNOW)) continue;
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    BlockState below = level.getBlockState(pos.below());
                    if (below.hasProperty(BlockStateProperties.SNOWY)) level.setBlock(pos.below(), below.setValue(BlockStateProperties.SNOWY, false), 2);
                }
            }
        }
    }

    /** Hard rock: pickaxe stone (not ice, not soil, sand, gravel or snow, which take the shovel). */
    private static boolean isRock(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE) && !s.is(BlockTags.ICE) && !s.is(BlockTags.LEAVES) && !s.isAir();
    }

    private static void putBack(ChunkAccess chunk, BlockPos.MutableBlockPos pos, BlockState wanted, BlockState support) {
        BlockState now = chunk.getBlockState(pos);
        if (now == wanted || !now.is(Blocks.SNOW) || now.getValue(SnowLayerBlock.LAYERS) != 1) return;
        if (chunk.getBlockState(pos.below()) != support) return;
        chunk.setBlockState(pos, wanted, false);
    }

    /** removes a snow layer resting directly on {@code pos} (call after removing the block at pos) */
    static void clearAbove(WorldGenLevel level, BlockPos pos) {
        BlockPos up = pos.above();
        if (level.getBlockState(up).is(Blocks.SNOW)) {
            level.setBlock(up, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /**
     * Snow on the crowns of the trees in and around this chunk. The game's freeze pass runs once per chunk, when that chunk is decorated, and a
     * tree that grows over a chunk border afterwards (from the neighbour's decoration) never gets its snow: a crown was white in one chunk and bare
     * leaves in the next, cut off along the chunk line. Every chunk's last pass now lays a one-layer snow on the top leaf of each cold column
     * of its own chunk and the ring of chunks around it (the region it may write to), so whichever chunk finishes last covers the whole crown.
     */
    static void coverCanopies(WorldGenLevel level, ChunkPos chunkPos, int minY, int maxY, NovigenBiomeSource biomes, int seaLevel) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        // the sections that hold leaves, from their palettes: a column whose 40 blocks above the ground lie in sections without any is skipped without reading it
        NovigenSections leaves = new NovigenSections(level, state -> state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock);
        for (int x = chunkPos.getMinBlockX() - 16; x <= chunkPos.getMaxBlockX() + 16; x++) {
            for (int z = chunkPos.getMinBlockZ() - 16; z <= chunkPos.getMaxBlockZ() + 16; z++) {
                int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                int top = Math.min(maxY - 1, ground + 40);
                if (top <= ground) continue;
                if (leaves.down(x, top, z) <= ground) continue;
                for (int y = top; y > ground; y--) {
                    pos.set(x, y, z);
                    BlockState s = leaves.get(pos);
                    if (s.isAir()) continue;
                    if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) {
                        above.set(x, y + 1, z);
                        if (level.getBlockState(above).isAir() && level.getBiome(above).value().shouldSnow(level, above)
                                && NovigenColumns.snowWeather(biomes, x, z, ground, seaLevel)) {
                            level.setBlock(above, Blocks.SNOW.defaultBlockState(), 2);
                        }
                    }
                    break; // only the topmost solid block of the column
                }
            }
        }
    }

    /**
     * Drops the snow layers of this chunk and the ring of chunks around it that have nothing to stand on (no collision under them).
     *
     * <p>The whole height of each column is looked at (sections without snow are skipped from their palette). Snow
     * on a crown lies above the generation heightmap, which only knows the terrain as the surface rules built it (the heightmaps the
     * decoration pass updates are the other ones), so a pass that started at that heightmap never saw the snow of a tree. And the ring:
     * the snow on a crown is laid by the freeze pass of the chunk the crown is in, or by {@link #coverCanopies} of a neighbour, but the
     * crown can lose its leaves later, in the decoration of any other neighbour that may write there. Dynamic Trees does that when a new
     * tree grows into an old crown (it takes over or ages away the old leaves, or blows away both trees when their branches fuse) and none
     * of it clears the snow, because a world generation region sends no block updates. Each chunk's last pass now looks at all nine chunks
     * it may have changed, so whichever of them is decorated last leaves no snow in the air. Bottom up, so snow lying on snow that floats
     * goes with it. A chunk the level cannot hand out is outside the region and skipped.
     */
    static void dropUnsupported(WorldGenLevel level, ChunkPos chunkPos) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight();
        for (int cx = chunkPos.x - 1; cx <= chunkPos.x + 1; cx++) {
            for (int cz = chunkPos.z - 1; cz <= chunkPos.z + 1; cz++) {
                ChunkAccess chunk = NovigenSections.chunkAt(level, cx, cz);
                if (chunk == null) continue; // not in the region: nothing this pass may change
                int minX = cx << 4;
                int minZ = cz << 4;
                // read straight from the sections (a ring of snowy forest is a few hundred thousand reads), written through the level
                LevelChunkSection[] sections = chunk.getSections();
                int minSection = chunk.getMinSection();
                for (int si = 0; si < sections.length; si++) {
                    LevelChunkSection section = sections[si];
                    if (section.hasOnlyAir() || !section.maybeHas(NovigenSnowCleanup::isSnowLayer)) continue;
                    int baseY = (minSection + si) << 4;
                    for (int ly = 0; ly < 16; ly++) {
                        int y = baseY + ly;
                        if (y <= minY) continue;
                        for (int lx = 0; lx < 16; lx++) {
                            for (int lz = 0; lz < 16; lz++) {
                                if (!isSnowLayer(section.getBlockState(lx, ly, lz))) continue;
                                BlockState under = ly > 0 ? section.getBlockState(lx, ly - 1, lz)
                                        : si > 0 ? sections[si - 1].getBlockState(lx, 15, lz) : Blocks.AIR.defaultBlockState();
                                below.set(minX + lx, y - 1, minZ + lz);
                                if (!holdsSnow(level, below, under)) {
                                    level.setBlock(pos.set(minX + lx, y, minZ + lz), Blocks.AIR.defaultBlockState(), 2);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean isSnowLayer(BlockState state) {
        return state.is(Blocks.SNOW);
    }

    /**
     * Whether a snow layer can lie on this block: anything with a collision shape, snow and powder snow (a one-layer snow and powder
     * snow have no collision shape but are snow to rest on) and leaves of any kind (Dynamic Trees leaves can be set to let entities
     * through and then have no collision shape, and the canopies are snowed on purpose). Not vanilla's survival rule: that also rejects
     * snow on ice, which Novigen's sea ice and icebergs carry on purpose.
     */
    static boolean holdsSnow(WorldGenLevel level, BlockPos pos, BlockState s) {
        if (s.isAir()) return false;
        if (s.is(Blocks.SNOW) || s.is(Blocks.POWDER_SNOW) || s.is(BlockTags.LEAVES)) return true;
        return !s.getCollisionShape(level, pos).isEmpty();
    }
}
