package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import com.ashfall.terrain.util.GameMath;
import java.util.BitSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SmallDripleafBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Curtains of glow berry vines and stands of big and small dripleaf: thick in the lush caves, a few groups of them in the vibrant caverns, there with some azaleas and spore
 * blossoms, which the lush caves have from {@link TerraCaveDecor}. The game's own features for vines and dripleaves only grow in {@code minecraft:air}. Terra's caves are
 * {@code minecraft:cave_air}, so they left next to nothing (Janne 2026-12-25: "im kinda missing these").
 *
 * <p>A function of the position, the seed and the blocks of the own chunk. Every plant stands in one column, so it never reaches into a neighbour chunk.
 */
final class TerraLushLife {
    static final int NONE = 0, LUSH = 1, VIBRANT = 2;
    /** the longest curtain of vines */
    static final int LONGEST = 20;
    /** blocks of air a curtain leaves over the floor */
    static final int GAP = 2;

    /** Which of the two green caves holds a block. */
    interface Where {
        int at(int x, int y, int z);
    }

    private final WorldGenLevel level;
    private final StructureManager structures;
    private final NoiseGenerator n;
    private final long seed;
    private final Where where;
    private final TerraSections air;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private long hash;

    TerraLushLife(WorldGenLevel level, StructureManager structures, NoiseGenerator noise, long seed, Where where) {
        this.level = level;
        this.structures = structures;
        this.n = noise;
        this.seed = seed;
        this.where = where;
        this.air = new TerraSections(level, BlockState::isAir);
    }

    static void populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, StructureManager structures) {
        ChunkAccess access = TerraSections.chunkAt(level, chunk.x(), chunk.z());
        if (access == null) return;
        Holder<Biome> vibrant = biomes.vibrantCaverns().orElse(null);
        LevelChunkSection[] sections = access.getSections();
        BitSet green = new BitSet(sections.length);
        for (int i = 0; i < sections.length; i++) {
            if (!sections[i].hasOnlyAir() && sections[i].getBiomes().maybeHas(b -> kindOf(b, vibrant) != NONE)) green.set(i);
        }
        if (green.isEmpty()) return;
        new TerraLushLife(level, structures, biomes.getTerrainNoise(), biomes.seedValue(), (x, y, z) -> kindOf(biomes.cellBiomeAt(x, y, z), vibrant)).run(chunk, green);
    }

    private static int kindOf(Holder<Biome> biome, Holder<Biome> vibrant) {
        return biome == vibrant ? VIBRANT : biome.is(Biomes.LUSH_CAVES) ? LUSH : NONE;
    }

    /** What this class puts into cave air: a neighbour chunk still sees open space there. */
    static boolean isGrowth(BlockState s) {
        return s.is(Blocks.CAVE_VINES) || s.is(Blocks.CAVE_VINES_PLANT) || s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM) || s.is(Blocks.SMALL_DRIPLEAF)
                || s.is(Blocks.AZALEA) || s.is(Blocks.FLOWERING_AZALEA) || s.is(Blocks.SPORE_BLOSSOM);
    }

    /** @param green the 16 block high sections, counted from the bottom of the world, that can hold a green cave */
    void run(ChunkPos chunk, BitSet green) {
        int bottom = this.level.getMinY() + TerraCaveField.FLOOR_MARGIN, top = (this.level.getMaxY() + 1) - 2, lowest = this.level.getMinY() >> 4;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                for (int y = this.air.up(x, bottom, z); y != TerraSections.NONE_ABOVE && y <= top; y = this.air.up(x, y + 1, z)) {
                    if (!green.get((y >> 4) - lowest)) {
                        y |= 15; // on to the next section
                        continue;
                    }
                    BlockState here = get(x, y, z);
                    // the moss of the lush caves comes with grass and carpets on most of it: the dripleaves stand among them
                    boolean low = here.is(Blocks.SHORT_GRASS) || here.is(Blocks.MOSS_CARPET);
                    if (!here.isAir() && !low) continue;
                    boolean floor = !free(x, y - 1, z), roof = !free(x, y + 1, z);
                    int kind = floor || roof ? this.where.at(x, y, z) : NONE;
                    if (kind == NONE) continue;
                    this.hash = TerraIceSystem.hash(this.seed ^ 0x6103BE2217L, x, y, z);
                    if (floor && onFloor(x, y, z, kind == VIBRANT, low)) continue;
                    if (roof && !low) underRoof(x, y, z, kind == VIBRANT);
                }
            }
        }
    }

    private BlockState get(int x, int y, int z) {
        return this.air.get(this.pos.set(x, y, z));
    }

    private boolean free(int x, int y, int z) {
        return get(x, y, z).isAir();
    }

    /** a value 0..1 of the current cell */
    private float roll(int salt) {
        return TerraIceSystem.unit(this.hash, salt);
    }

    /** Share of the roof that carries vines: groups with bare roof between them, in the lush caves with single vines there too. */
    private float vines(int x, int y, int z, boolean vibrant) {
        float patch = this.n.noise3(x / 9f + 51.3f, y / 16f - 407.7f, z / 9f + 118.6f);
        return vibrant ? GameMath.clamp((patch - 0.24f) * 1.6f, 0f, 0.40f) : GameMath.clamp(0.22f + patch * 0.9f, 0.05f, 0.55f);
    }

    private void underRoof(int x, int y, int z, boolean vibrant) {
        BlockState above = get(x, y + 1, z);
        if (!above.isFaceSturdy(this.level, this.pos.set(x, y + 1, z), Direction.DOWN)) return;
        float share = vines(x, y, z, vibrant);
        if (roll(1) >= share) {
            if (vibrant && above.is(Blocks.MOSS_BLOCK) && roll(2) < 0.012f && free(x, y - 1, z)) put(x, y, z, Blocks.SPORE_BLOSSOM.defaultBlockState());
            return;
        }
        int room = 1;
        while (room < LONGEST + GAP && free(x, y - room, z)) room++;
        // long ones in the thick of a group, short ones at its rim
        float reach = roll(3) * (vibrant ? 0.35f + 1.3f * share : 0.30f + 1.3f * share);
        int length = Math.min(1 + (int) (reach * LONGEST), room - GAP);
        if (length < 1 || structureAt(x, y, z)) return;
        for (int i = 0; i < length; i++) {
            boolean tip = i == length - 1;
            BlockState vine = tip ? Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVinesBlock.AGE, 23 + (int) (3 * roll(4))) : Blocks.CAVE_VINES_PLANT.defaultBlockState();
            this.level.setBlock(this.pos.set(x, y - i, z), vine.setValue(CaveVines.BERRIES, roll(100 + i) < 0.24f), 2);
        }
    }

    /**
     * True when something grows on the floor cell now.
     *
     * @param low grass or a moss carpet lies there, which only a dripleaf replaces
     */
    private boolean onFloor(int x, int y, int z, boolean vibrant, boolean low) {
        BlockState below = get(x, y - 1, z);
        boolean water = below.is(Blocks.WATER) && below.getValue(LiquidBlock.LEVEL) == 0;
        BlockState soil = water ? get(x, y - 2, z) : below;
        boolean soft = soil.is(Blocks.CLAY) || soil.is(Blocks.MOSS_BLOCK);
        // the streams of the vibrant caverns run on rock: a plant in them brings its own clay
        boolean bed = water && vibrant && !soft && (TerraRockCaveBlocks.rockOf(soil) != null || TerraRockCaveBlocks.isMaterial(soil));
        if (!soft && !bed) return false;
        float patch = this.n.noise3(x / 7f - 310.9f, y / 9f + 77.2f, z / 7f + 640.4f);
        float share = vibrant ? GameMath.clamp((patch - (water ? 0.05f : 0.25f)) * 0.7f, 0f, 0.16f) : GameMath.clamp(0.06f + patch * 0.36f, 0.015f, water ? 0.24f : 0.19f);
        float r = roll(5);
        if (r >= share) return vibrant && !water && !low && roll(6) < 0.010f && put(x, y, z, (roll(7) < 0.35f ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA).defaultBlockState());
        boolean small = r < share * 0.45f && (water || free(x, y + 1, z));
        int stem = 1 + (int) (3.4f * roll(9) * roll(10)), room = 1;
        while (room <= stem + 1 && free(x, y + room, z)) room++;
        stem = Math.min(stem, room - 2); // one block of air over the leaf
        if (!small && stem < 0 || structureAt(x, y, z)) return false;
        if (bed) this.level.setBlock(this.pos.set(x, y - 2, z), Blocks.CLAY.defaultBlockState(), 2);
        Direction facing = Direction.from2DDataValue((int) (4 * roll(8)));
        int base = water ? y - 1 : y; // the lowest block of the plant
        if (small) {
            BlockState leaf = Blocks.SMALL_DRIPLEAF.defaultBlockState().setValue(SmallDripleafBlock.FACING, facing);
            this.level.setBlock(this.pos.set(x, base, z), leaf.setValue(SmallDripleafBlock.HALF, DoubleBlockHalf.LOWER).setValue(BlockStateProperties.WATERLOGGED, water), 2);
            this.level.setBlock(this.pos.set(x, base + 1, z), leaf.setValue(SmallDripleafBlock.HALF, DoubleBlockHalf.UPPER).setValue(BlockStateProperties.WATERLOGGED, false), 2);
            return true;
        }
        for (int at = base; at < y + stem; at++) {
            this.level.setBlock(this.pos.set(x, at, z), Blocks.BIG_DRIPLEAF_STEM.defaultBlockState().setValue(BigDripleafStemBlock.FACING, facing)
                    .setValue(BlockStateProperties.WATERLOGGED, at < y), 2);
        }
        this.level.setBlock(this.pos.set(x, y + stem, z), Blocks.BIG_DRIPLEAF.defaultBlockState().setValue(BigDripleafBlock.FACING, facing), 2);
        return true;
    }

    private boolean put(int x, int y, int z, BlockState state) {
        if (structureAt(x, y, z)) return false;
        return this.level.setBlock(this.pos.set(x, y, z), state, 2);
    }

    private boolean structureAt(int x, int y, int z) {
        return this.structures != null && GameStructures.anyAt(this.structures, this.pos.set(x, y, z));
    }
}
