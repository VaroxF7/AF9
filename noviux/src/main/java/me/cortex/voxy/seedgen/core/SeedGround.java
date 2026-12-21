package me.cortex.voxy.seedgen.core;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import novigen.worldgen.NovigenColumns;

/**
 * The ground of one chunk as it is when the decoration of a real chunk starts: terrain, water, surface, cave mouths, the plateaus of structures, the height maps,
 * the biomes and the structure starts. It is made once, never changed again and shared by the up to nine decorations that look at it.
 */
final class SeedGround {
    private static final int TYPES = Heightmap.Types.values().length;
    /** nothing but stone, or nothing but deepslate or air: most sections of a chunk, all chunks share these */
    private static final PalettedContainer<BlockState> STONE = uniform(NovigenColumns.STONE);
    private static final PalettedContainer<BlockState> DEEPSLATE = uniform(NovigenColumns.DEEPSLATE);
    private static final PalettedContainer<BlockState> AIR = uniform(NovigenColumns.AIR);

    final int chunkX;
    final int chunkZ;
    final SeedSection[] sections;
    final Holder<Biome>[] biomes;
    /** the packed heights per {@link Heightmap.Types}, relative to the lowest block, as the game stores them */
    final long[][] heights;
    /** the lowest block that is no plain rock (cave mouths, river beds, the surface): below it nothing of this chunk can be seen */
    final int lowestOpen;
    final Map<Structure, StructureStart> starts;
    final Map<Structure, LongSet> references;

    private SeedGround(int chunkX, int chunkZ, SeedSection[] sections, Holder<Biome>[] biomes, long[][] heights, int lowestOpen, Map<Structure, StructureStart> starts,
            Map<Structure, LongSet> references) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.sections = sections;
        this.biomes = biomes;
        this.heights = heights;
        this.lowestOpen = lowestOpen;
        this.starts = starts;
        this.references = references;
    }

    private static PalettedContainer<BlockState> uniform(BlockState state) {
        return new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, state, PalettedContainer.Strategy.SECTION_STATES);
    }

    /** the sections of a chunk that is only asked for its biomes and structure starts */
    static SeedSection[] emptySections(int count, PalettedContainerRO<Holder<Biome>> biomes) {
        SeedSection[] sections = new SeedSection[count];
        java.util.Arrays.fill(sections, new SeedSection(AIR, biomes, false));
        return sections;
    }

    /**
     * @param columns the 256 columns (index {@code z * 16 + x}), each bottom to top from {@code minY}
     * @param biomes  the 16 biomes (index {@code z * 4 + x}) of the surface
     */
    static SeedGround of(int chunkX, int chunkZ, int minY, int height, BlockState[][] columns, Holder<Biome>[] biomes, PalettedContainerRO<Holder<Biome>> biomeContainer,
            Map<Structure, StructureStart> starts, Map<Structure, LongSet> references) {
        SimpleBitStorage[] heights = new SimpleBitStorage[TYPES];
        int bits = Mth.ceillog2(height + 1);
        for (int t = 0; t < TYPES; t++) heights[t] = new SimpleBitStorage(bits, 256);
        int highest = 0;
        int lowestOpen = height;
        for (int i = 0; i < 256; i++) {
            BlockState[] column = columns[i];
            int top = height - 1;
            while (top >= 0 && column[top].isAir()) top--;
            highest = Math.max(highest, top);
            measure(heights, i, column, top);
            // the floor of the world is bedrock and deepslate in turns: rock like the rest
            int open = 5;
            while (open <= top && (column[open] == NovigenColumns.STONE || column[open] == NovigenColumns.DEEPSLATE)) open++;
            lowestOpen = Math.min(lowestOpen, open);
        }
        SeedSection[] sections = new SeedSection[height >> 4];
        for (int s = 0; s < sections.length; s++) {
            int bottom = s << 4;
            BlockState first = columns[0][bottom];
            if (bottom > highest) {
                sections[s] = new SeedSection(AIR, biomeContainer, false);
            } else if (bottom >= 5 && bottom + 15 < lowestOpen && first == columns[0][bottom + 15] && (first == NovigenColumns.STONE || first == NovigenColumns.DEEPSLATE)) {
                sections[s] = new SeedSection(first == NovigenColumns.STONE ? STONE : DEEPSLATE, biomeContainer, true);
            } else {
                sections[s] = section(columns, bottom, biomeContainer);
            }
        }
        long[][] raw = new long[TYPES][];
        for (int t = 0; t < TYPES; t++) raw[t] = heights[t].getRaw();
        return new SeedGround(chunkX, chunkZ, sections, biomes, raw, minY + lowestOpen, starts, references);
    }

    private static SeedSection section(BlockState[][] columns, int bottom, PalettedContainerRO<Holder<Biome>> biomes) {
        PalettedContainer<BlockState> states = uniform(columns[0][bottom]);
        BlockState first = columns[0][bottom];
        boolean filled = false;
        for (int y = 0; y < 16; y++) {
            for (int i = 0; i < 256; i++) {
                BlockState state = columns[i][bottom + y];
                if (state != first) states.getAndSetUnchecked(i & 15, y, i >> 4, state);
                filled |= !state.isAir();
            }
        }
        return new SeedSection(states, biomes, filled);
    }

    /** the six height maps of a column, each the block above the highest one that counts */
    private static void measure(SimpleBitStorage[] heights, int index, BlockState[] column, int top) {
        heights[Heightmap.Types.WORLD_SURFACE_WG.ordinal()].set(index, top + 1);
        heights[Heightmap.Types.WORLD_SURFACE.ordinal()].set(index, top + 1);
        boolean floor = false, motion = false, noLeaves = false;
        for (int y = top; y >= 0 && !(floor && motion && noLeaves); y--) {
            BlockState state = column[y];
            boolean blocks = state.blocksMotion();
            if (blocks && !floor) {
                floor = true;
                heights[Heightmap.Types.OCEAN_FLOOR_WG.ordinal()].set(index, y + 1);
                heights[Heightmap.Types.OCEAN_FLOOR.ordinal()].set(index, y + 1);
            }
            if (blocks || !state.getFluidState().isEmpty()) {
                if (!motion) {
                    motion = true;
                    heights[Heightmap.Types.MOTION_BLOCKING.ordinal()].set(index, y + 1);
                }
                if (!noLeaves && !(state.getBlock() instanceof LeavesBlock)) {
                    noLeaves = true;
                    heights[Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.ordinal()].set(index, y + 1);
                }
            }
        }
    }

    /** a rough size in bytes, to keep the store within its share of the memory */
    static int weight(SeedGround ground) {
        int own = 0;
        for (SeedSection section : ground.sections) {
            PalettedContainer<BlockState> states = section.getStates();
            own += states == STONE || states == DEEPSLATE || states == AIR ? 48 : 2600;
        }
        return own + 3000;
    }

    static List<Heightmap.Types> types() {
        return List.of(Heightmap.Types.values());
    }
}
