package me.cortex.voxy.seedgen.core;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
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
    /** the lowest ground seen from straight above (the bottom of a ravine, a river bed, the surface) */
    final int lowestOpen;
    /** the same of every column (index {@code z * 16 + x}) */
    final short[] open;
    /** the index of the highest section with blocks */
    final int highestSection;
    final Map<Structure, StructureStart> starts;
    final Map<Structure, LongSet> references;

    private SeedGround(int chunkX, int chunkZ, SeedSection[] sections, Holder<Biome>[] biomes, long[][] heights, int lowestOpen, short[] open, Map<Structure, StructureStart> starts,
            Map<Structure, LongSet> references) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.sections = sections;
        this.biomes = biomes;
        this.heights = heights;
        this.lowestOpen = lowestOpen;
        this.open = open;
        int highest = sections.length - 1;
        while (highest > 0 && sections[highest].hasOnlyAir()) highest--;
        this.highestSection = highest;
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
     * The ground before the caves are carved.
     *
     * @param columns the 256 columns (index {@code z * 16 + x}), each bottom to top from {@code minY}
     * @param biomes  the 16 biomes (index {@code z * 4 + x}) of the surface
     */
    static SeedGround of(int chunkX, int chunkZ, int minY, int height, BlockState[][] columns, Holder<Biome>[] biomes, PalettedContainerRO<Holder<Biome>> biomeContainer,
            Map<Structure, StructureStart> starts, Map<Structure, LongSet> references) {
        int highest = 0;
        int rockTo = height;
        for (int i = 0; i < 256; i++) {
            BlockState[] column = columns[i];
            int top = height - 1;
            while (top >= 0 && column[top].isAir()) top--;
            highest = Math.max(highest, top);
            // the floor of the world is bedrock and deepslate in turns
            int open = 5;
            while (open <= top && (column[open] == NovigenColumns.STONE || column[open] == NovigenColumns.DEEPSLATE)) open++;
            rockTo = Math.min(rockTo, open);
        }
        SeedSection[] sections = new SeedSection[height >> 4];
        for (int s = 0; s < sections.length; s++) {
            int bottom = s << 4;
            BlockState first = columns[0][bottom];
            if (bottom > highest) {
                sections[s] = new SeedSection(AIR, biomeContainer, false);
            } else if (bottom >= 5 && bottom + 15 < rockTo && first == columns[0][bottom + 15] && (first == NovigenColumns.STONE || first == NovigenColumns.DEEPSLATE)) {
                sections[s] = new SeedSection(first == NovigenColumns.STONE ? STONE : DEEPSLATE, biomeContainer, true);
            } else {
                sections[s] = section(columns, bottom, biomeContainer);
            }
        }
        return measured(chunkX, chunkZ, minY, height, sections, biomes, starts, references);
    }

    /** the same ground with what the carvers left of it */
    SeedGround carved(SeedChunk chunk, int minY, int height) {
        SeedSection[] sections = new SeedSection[this.sections.length];
        boolean changed = false;
        for (int s = 0; s < sections.length; s++) {
            sections[s] = chunk.look(s);
            if (sections[s].touched() != null) {
                sections[s] = sections[s].view();
                changed = true;
            }
        }
        return changed ? measured(this.chunkX, this.chunkZ, minY, height, sections, this.biomes, this.starts, this.references) : this;
    }

    private static SeedGround measured(int chunkX, int chunkZ, int minY, int height, SeedSection[] sections, Holder<Biome>[] biomes, Map<Structure, StructureStart> starts,
            Map<Structure, LongSet> references) {
        SimpleBitStorage[] heights = new SimpleBitStorage[TYPES];
        int bits = Mth.ceillog2(height + 1);
        for (int t = 0; t < TYPES; t++) heights[t] = new SimpleBitStorage(bits, 256);
        int lowestOpen = height;
        short[] open = new short[256];
        for (int i = 0; i < 256; i++) {
            int highest = measure(heights, i, sections);
            open[i] = (short) (minY + highest);
            lowestOpen = Math.min(lowestOpen, highest);
        }
        long[][] raw = new long[TYPES][];
        for (int t = 0; t < TYPES; t++) raw[t] = heights[t].getRaw();
        return new SeedGround(chunkX, chunkZ, sections, biomes, raw, minY + lowestOpen, open, starts, references);
    }

    private static SeedSection section(BlockState[][] columns, int bottom, PalettedContainerRO<Holder<Biome>> biomes) {
        int[] cells = new int[4096];
        List<BlockState> kinds = new ArrayList<>();
        boolean filled = false;
        BlockState last = null;
        int lastKind = 0;
        for (int i = 0; i < 256; i++) {
            BlockState[] column = columns[i];
            for (int y = 0; y < 16; y++) {
                BlockState state = column[bottom + y];
                if (state != last) {
                    last = state;
                    lastKind = 0;
                    while (lastKind < kinds.size() && kinds.get(lastKind) != state) lastKind++;
                    if (lastKind == kinds.size()) {
                        kinds.add(state);
                        filled |= !state.isAir();
                    }
                }
                cells[y << 8 | i] = lastKind;
            }
        }
        if (kinds.size() == 1) return new SeedSection(uniform(last), biomes, filled);
        if (kinds.size() <= 256) return new SeedSection(SeedSection.of(kinds, new SimpleBitStorage(Math.max(SeedSection.SMALLEST_BITS, Mth.ceillog2(kinds.size())), 4096, cells)), biomes, filled);
        PalettedContainer<BlockState> states = uniform(kinds.get(0)); // more than a palette holds
        for (int at = 0; at < 4096; at++) states.getAndSetUnchecked(at & 15, at >> 8, at >> 4 & 15, kinds.get(cells[at]));
        return new SeedSection(states, biomes, filled);
    }

    /**
     * The six height maps of a column, each the block above the highest one that counts.
     *
     * @return the highest solid block, relative to the lowest one
     */
    private static int measure(SimpleBitStorage[] heights, int index, SeedSection[] sections) {
        int x = index & 15, z = index >> 4;
        boolean surface = false, motion = false, noLeaves = false;
        for (int s = sections.length - 1; s >= 0; s--) {
            if (sections[s].hasOnlyAir()) continue;
            for (int y = 15; y >= 0; y--) {
                BlockState state = sections[s].getBlockState(x, y, z);
                if (state.isAir()) continue;
                int above = (s << 4 | y) + 1;
                if (!surface) {
                    surface = true;
                    heights[Heightmap.Types.WORLD_SURFACE_WG.ordinal()].set(index, above);
                    heights[Heightmap.Types.WORLD_SURFACE.ordinal()].set(index, above);
                }
                boolean blocks = state.blocksMotion();
                if (blocks || !state.getFluidState().isEmpty()) {
                    if (!motion) {
                        motion = true;
                        heights[Heightmap.Types.MOTION_BLOCKING.ordinal()].set(index, above);
                    }
                    if (!noLeaves && !(state.getBlock() instanceof LeavesBlock)) {
                        noLeaves = true;
                        heights[Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.ordinal()].set(index, above);
                    }
                }
                if (blocks) {
                    heights[Heightmap.Types.OCEAN_FLOOR_WG.ordinal()].set(index, above);
                    heights[Heightmap.Types.OCEAN_FLOOR.ordinal()].set(index, above);
                    return above - 1;
                }
            }
        }
        return 0;
    }

    /** a rough size in bytes, to keep the store within its share of the memory */
    static int weight(SeedGround ground) {
        int own = 0;
        for (SeedSection section : ground.sections) {
            PalettedContainer<BlockState> states = section.getStates();
            own += states == STONE || states == DEEPSLATE || states == AIR ? 48 : 2600;
        }
        return own + 3600;
    }
}
