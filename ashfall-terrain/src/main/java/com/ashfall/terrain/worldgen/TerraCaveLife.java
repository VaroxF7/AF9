package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.TerraRockCaveBlocks.Rock;
import com.ashfall.terrain.TerraRocks;
import com.ashfall.terrain.block.FrostPlumeBlock;
import com.ashfall.terrain.block.HangingIceBlock;
import com.ashfall.terrain.block.LooseRockBlock;
import com.ashfall.terrain.block.MossFringeBlock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * What grows and lies in the ordinary caves and the vibrant caverns, on the materials of {@link TerraRockCaves}: ferns and glowing mushrooms on wet floors, moss on wet walls
 * (Immersive Weathering's), shelf fungus, glowworm threads under flowstone and carbonate rock, roots and beard moss near the ground, loose stones on gravel and at the
 * feet of walls, yellow crystals on the calcite of the deep. All of it in patches with empty rock between them, and at most one light for every few blocks.
 *
 * <p>A function of the position, the seed and the blocks of the own chunk, so it does not matter which chunk comes first.
 */
final class TerraCaveLife {
    /** noise of the patches above this is a patch of glowing mushrooms or glowworms */
    private static final float GLOW_PATCH = 0.34f;

    private final WorldGenLevel level;
    /** the chunks near the pass, for its reads */
    private final TerraSections chunks;
    private final StructureManager structures;
    private final NoiseGenerator n;
    private final TerraRockCaves rock;
    private final long seed;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private long hash;

    private TerraCaveLife(WorldGenLevel level, StructureManager structures, TerraBiomeSource biomes, TerraRockCaves rock, TerraSections chunks) {
        this.level = level;
        this.chunks = chunks;
        this.structures = structures;
        this.n = biomes.getTerrainNoise();
        this.rock = rock;
        this.seed = biomes.seedValue();
    }

    /** Immersive Weathering's moss, air when the mod is not there. Looked up at the first use, when the registries are filled. */
    private static final class Weathering {
        static final BlockState MOSS = TerraColumns.iw("moss", Blocks.AIR.defaultBlockState());
    }

    /** What this class puts into cave air beside Terra's own growths: a neighbour chunk still sees open space there. */
    static boolean isGrowth(BlockState s) {
        return !s.isAir() && s.is(Weathering.MOSS.getBlock()) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.HANGING_ROOTS);
    }

    static void populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, StructureManager structures) {
        if (!TerraRockCaveBlocks.GLOWCAP.isPresent()) return; // no registry (unit tests)
        TerraRockCaves rock = new TerraRockCaves(biomes, chunk.getMinBlockX(), chunk.getMinBlockZ());
        TerraCaveBiomes.Kinds kinds = TerraCaveBiomes.kindsOf(level, chunk, biomes, rock);
        if (kinds == null) return;
        TerraSections air = new TerraSections(level, s -> s.is(Blocks.CAVE_AIR));
        TerraCaveLife life = new TerraCaveLife(level, structures, biomes, rock, air);
        int bottom = level.getMinY() + TerraCaveField.FLOOR_MARGIN;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                int limit = rock.limit(x, z);
                for (int y = air.down(x, limit, z); y >= bottom; y = air.down(x, y - 1, z)) {
                    if (!air.get(life.pos.set(x, y, z)).is(Blocks.CAVE_AIR)) continue;
                    int kind = kinds.at(x, y, z);
                    if (kind == TerraCaveBiomes.ROCK || kind == TerraCaveBiomes.VIBRANT) life.grow(x, y, z, kind == TerraCaveBiomes.VIBRANT);
                }
            }
        }
    }

    private BlockState get(int x, int y, int z) {
        return this.chunks.get(this.pos.set(x, y, z));
    }

    private boolean free(int x, int y, int z) {
        return get(x, y, z).is(Blocks.CAVE_AIR);
    }

    /** a value 0..1 of the current cell */
    private float roll(int salt) {
        return TerraIceSystem.unit(this.hash, salt);
    }

    /** natural rock or what the dressing made of it, a whole block */
    private static boolean isWall(BlockState s) {
        return TerraRockCaveBlocks.rockOf(s) != null || TerraRockCaveBlocks.isMaterial(s);
    }

    /** One cell of cave air: the first of floor, roof and wall that wants it takes it. */
    private void grow(int x, int y, int z, boolean vibrant) {
        BlockState below = get(x, y - 1, z), above = get(x, y + 1, z);
        boolean floor = isWall(below), roof = isWall(above);
        if (!floor && !roof && !besideWall(x, y, z)) return;
        this.hash = TerraIceSystem.hash(this.seed ^ 0x6C1FE0CA7E5L, x, y, z);
        float life = this.rock.life(x, y, z, vibrant);
        if (floor && onFloor(x, y, z, below, life) || roof && underRoof(x, y, z, above, life, vibrant)) return;
        onWall(x, y, z, life);
    }

    private boolean besideWall(int x, int y, int z) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (isWall(get(x + d.getStepX(), y, z + d.getStepZ()))) return true;
        return false;
    }

    private boolean onFloor(int x, int y, int z, BlockState below, float life) {
        float r = roll(1);
        boolean moss = below.is(Blocks.MOSS_BLOCK);
        if (below.is(Blocks.CALCITE)) return y < 0 && r < 0.16f && crystal(x, y, z, Direction.UP);
        if (moss || life > TerraRockCaves.WET && TerraRockCaveBlocks.rockOf(below) == null) {
            float glow = glowPatch(x, y, z), green = this.n.noise3(x / 7f + 12.4f, y / 7f + 660.1f, z / 7f - 301.8f);
            if (glow > GLOW_PATCH) {
                if (r < 0.05f && free(x, y + 1, z)) return put(x, y, z, TerraRockCaveBlocks.GLOWCAP.get().defaultBlockState().setValue(FrostPlumeBlock.TALL, true));
                if (r < 0.10f) return put(x, y, z, TerraRockCaveBlocks.GLOWCAP.get().defaultBlockState());
                if (r < 0.19f) return put(x, y, z, TerraRockCaveBlocks.GLOWCAP_BUTTONS.get().defaultBlockState());
            }
            if (green > 0f && r > 0.80f - 0.12f * green && free(x, y + 1, z)) return put(x, y, z, TerraRockCaveBlocks.CAVE_FERN.get().defaultBlockState());
            if (moss && green < 0.10f && r > 0.60f && r < 0.72f) return put(x, y, z, Blocks.MOSS_CARPET.defaultBlockState());
            if (moss) return false;
        }
        // stones that fell from the roof: at the feet of walls, on rubble and on gravel
        RegistryObject<Block> loose = TerraRockCaveBlocks.LOOSE.get(rockName(below));
        if (loose == null) return false;
        boolean bare = TerraRockCaveBlocks.rockOf(below) != null;
        float share = bare ? besideWall(x, y, z) ? 0.09f : 0.015f : 0.08f;
        if (roll(2) >= share) return false;
        float size = roll(3);
        return put(x, y, z, loose.get().defaultBlockState().setValue(LooseRockBlock.COUNT, size < 0.45f ? 1 : size < 0.8f ? 2 : 3));
    }

    private float glowPatch(int x, int y, int z) {
        return this.n.noise3(x / 12f - 730.2f, y / 9f + 81.7f, z / 12f + 208.8f);
    }

    /** The rock a floor block is made of, also for its gravel and cobble; "" when it is none. */
    private static String rockName(BlockState s) {
        Rock rock = TerraRockCaveBlocks.rockOf(s);
        if (rock != null) return rock.name();
        if (s.is(Blocks.GRAVEL) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE)) return "stone";
        if (s.is(Blocks.COBBLED_DEEPSLATE)) return "deepslate";
        String path = s.getBlock().builtInRegistryHolder().key().identifier().getPath();
        for (String end : new String[] {"_gravel", "_mossy_cobble", "_cobble"}) {
            if (path.endsWith(end)) {
                String name = path.substring(0, path.length() - end.length());
                return TerraRocks.BLOCKS.containsKey(name) ? name : "";
            }
        }
        return "";
    }

    private boolean underRoof(int x, int y, int z, BlockState above, float life, boolean vibrant) {
        float r = roll(4);
        if (above.is(Blocks.CALCITE)) return y < 0 && r < 0.12f && crystal(x, y, z, Direction.DOWN);
        Rock rock = TerraRockCaveBlocks.rockOf(above);
        if (TerraRockCaveBlocks.isFlowstone(above) || rock != null && rock.carbonate()) {
            if (r < 0.20f && this.rock.wetness(x, y, z, vibrant) > TerraRockCaves.WET - 0.10f && glowPatch(x, y, z) > (vibrant ? GLOW_PATCH - 0.12f : GLOW_PATCH)) {
                return hang(x, y, z, TerraRockCaveBlocks.GLOWWORM_THREADS, 1 + (int) (3 * roll(5)));
            }
        }
        if (life < TerraRockCaves.WET || TerraRockCaveBlocks.isFlowstone(above)) return false;
        float patch = this.n.noise3(x / 8f + 402.6f, y / 8f - 9.9f, z / 8f + 55.1f);
        if (patch > 0.25f && r < 0.22f) return hang(x, y, z, TerraRockCaveBlocks.BEARD_MOSS, 1 + (int) (2.6f * roll(5)));
        if (patch < -0.30f && r < 0.20f && this.rock.depth(x, y, z) < 48) return put(x, y, z, Blocks.HANGING_ROOTS.defaultBlockState());
        return false;
    }

    private void onWall(int x, int y, int z, float life) {
        Direction first = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState wall = get(x + d.getStepX(), y, z + d.getStepZ());
            if (wall.is(Blocks.CALCITE)) {
                if (y < 0 && roll(6) < 0.10f) crystal(x, y, z, d.getOpposite());
                return;
            }
            if (first == null && isWall(wall) && !wall.is(Blocks.MOSS_BLOCK) && !TerraRockCaves.falls(wall)) first = d;
        }
        if (first == null || life < TerraRockCaves.WET) return;
        // the neighbour chunk may not have its materials yet: whether flowstone comes there is asked of the noise
        if (TerraRockCaves.flowCover(this.n, x + first.getStepX(), y, z + first.getStepZ()) > TerraRockCaves.FLOW) return;
        float patch = this.n.noise3(x / 6f - 18.8f, y / 5f + 240.5f, z / 6f + 933.3f);
        if (patch < -0.42f && roll(7) < 0.16f) {
            put(x, y, z, TerraRockCaveBlocks.SHELF_FUNGUS.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, first.getOpposite()));
        } else if (patch > 0.05f && !Weathering.MOSS.isAir() && roll(8) < 0.15f + 6f * (patch - 0.05f)) {
            BlockState moss = Weathering.MOSS;
            for (Direction d : Direction.values()) {
                BlockState wall = get(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                if (isWall(wall) && !wall.is(Blocks.MOSS_BLOCK) && !TerraRockCaveBlocks.isFlowstone(wall)) moss = moss.setValue(MultifaceBlock.getFaceProperty(d), true);
            }
            put(x, y, z, moss);
        }
    }

    /** One of the three sizes, in patches: the big ones are rare. */
    private boolean crystal(int x, int y, int z, Direction facing) {
        float size = roll(9);
        RegistryObject<Block> block = size > 0.80f ? TerraRockCaveBlocks.CITRINE : size > 0.45f ? TerraRockCaveBlocks.SMALL_CITRINE : TerraRockCaveBlocks.CITRINE_SHARDS;
        return put(x, y, z, block.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, facing));
    }

    /** A curtain down from a roof that leaves three blocks of air over the floor. */
    private boolean hang(int x, int y, int z, RegistryObject<Block> block, int length) {
        int room = 0;
        while (room < length + 3 && free(x, y - room, z)) room++;
        length = Math.min(length, room - 3);
        if (length < 1 || structureAt(x, y, z)) return false;
        for (int i = 0; i < length; i++) {
            this.level.setBlock(this.pos.set(x, y - i, z), block.get().defaultBlockState().setValue(HangingIceBlock.PART, HangingIceBlock.Part.of(i, length)), 2);
        }
        return true;
    }

    private boolean put(int x, int y, int z, BlockState state) {
        if (!structureAt(x, y, z)) this.level.setBlock(this.pos.set(x, y, z), state, 2);
        return true;
    }

    private boolean structureAt(int x, int y, int z) {
        return this.structures != null && GameStructures.anyAt(this.structures, this.pos.set(x, y, z));
    }

    /**
     * The torn edges of the moss floors on the rock beside them, once the slabs lie. Also one block over the rim, in the chunks that have their floors already: those looked at
     * this chunk's floors before they were moss.
     */
    static void fringes(WorldGenLevel level, ChunkPos chunk) {
        if (TerraRockCaveBlocks.MOSS_FRINGE.isPresent()) fringes(level, chunk, s -> s.is(Blocks.MOSS_BLOCK), (MossFringeBlock) TerraRockCaveBlocks.MOSS_FRINGE.get());
    }

    /** As above for the moss {@code moss} finds, whose edge is {@code fringe}. */
    static void fringes(WorldGenLevel level, ChunkPos chunk, java.util.function.Predicate<BlockState> moss, MossFringeBlock fringe) {
        TerraSections mossy = new TerraSections(level, moss);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bottom = level.getMinY() + TerraCaveField.FLOOR_MARGIN;
        for (int x = chunk.getMinBlockX() - 1; x <= chunk.getMaxBlockX() + 1; x++) {
            for (int z = chunk.getMinBlockZ() - 1; z <= chunk.getMaxBlockZ() + 1; z++) {
                for (int y = mossy.up(x, bottom, z); y != TerraSections.NONE_ABOVE && y < level.getMaxY(); y = mossy.up(x, y + 1, z)) {
                    if (!moss.test(mossy.get(pos.set(x, y, z)))) continue;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        int fx = x + d.getStepX(), fz = z + d.getStepZ();
                        boolean mine = fx >> 4 == chunk.x() && fz >> 4 == chunk.z();
                        if (!mine && (x >> 4 != chunk.x() || z >> 4 != chunk.z() || !hasFloors(level, fx >> 4, fz >> 4))) continue;
                        BlockState there = level.getBlockState(pos.set(fx, y + 1, fz));
                        if (!there.is(Blocks.CAVE_AIR) && !there.is(fringe) || !isWall(level.getBlockState(pos.set(fx, y, fz)))) continue;
                        BlockPos cell = new BlockPos(fx, y + 1, fz);
                        BlockState edge = fringe.fringeAt(level, cell);
                        if (edge != null && !edge.equals(there) && fringe.canSurvive(edge, level, cell)) level.setBlock(cell, edge, 2);
                    }
                }
            }
        }
    }

    private static boolean hasFloors(WorldGenLevel level, int chunkX, int chunkZ) {
        ChunkAccess access = TerraSections.chunkAt(level, chunkX, chunkZ);
        return access != null && access.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES);
    }
}
