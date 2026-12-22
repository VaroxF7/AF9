package me.cortex.voxy.seedgen.core;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.Arrays;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.world.other.Mapper;
import net.minecraft.core.Holder;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.GlobalPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;

/**
 * Eight by eight finished chunks turned into the voxels Voxy stores, lit as the game lights them: what comes out of a section here is what comes out of the same section
 * when the real chunk arrives. Only the part of the ground is made that can be seen from outside: from under the lowest open ground up to the first empty section.
 *
 * <p>One per thread, used again for tile after tile.
 */
public final class SeedTile {
    public static final int CHUNKS = 8;
    /** the tile's chunks and one more on each side, whose blocks take part in the light */
    private static final int SIDE = CHUNKS + 2;

    public interface Sections {
        /** a section of the tile is ready in {@code voxels} (level 0 only, position set), valid during the call */
        void accept(VoxelizedSection voxels);
    }

    private final SeedCore core;
    private final Mapper mapper;
    private final SeedLighting lighting = new SeedLighting();
    private final VoxelizedSection voxels = VoxelizedSection.createEmpty();
    private final SeedChunk[] chunks = new SeedChunk[SIDE * SIDE];
    /** per chunk the first and last section, counted from the lowest one of the world */
    private final int[] from = new int[SIDE * SIDE], to = new int[SIDE * SIDE];
    private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();
    private short[] paletteProperties = new short[256];
    private long[] paletteVoxels = new long[256];
    private final int[] cells = new int[4096];
    private final long[] biomeOf = new long[16];
    private int chunkX, chunkZ;
    private long skipped;
    private int bottom, top;

    public SeedTile(SeedCore core, Mapper mapper) {
        this.core = core;
        this.mapper = mapper;
        this.blockIds.defaultReturnValue(-1);
        this.biomeIds.defaultReturnValue(-1);
    }

    /**
     * Makes the chunks of the tile and their light.
     *
     * @param chunkX  the tile's first chunk
     * @param skipped chunks that are not needed, bit {@code z * 8 + x}
     * @return false when nothing is wanted
     */
    public boolean make(int chunkX, int chunkZ, long skipped) {
        if (skipped == -1L) return false;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.skipped = skipped;
        this.core.make(chunkX, chunkZ, CHUNKS, skipped);
        this.bottom = Integer.MAX_VALUE;
        this.top = 0;
        for (int z = 0; z < SIDE; z++) {
            for (int x = 0; x < SIDE; x++) {
                this.chunks[z * SIDE + x] = nextToWanted(x - 1, z - 1, skipped) ? this.core.chunk(chunkX + x - 1, chunkZ + z - 1) : null;
            }
        }
        int last = this.core.height().getSectionsCount() - 1;
        int minY = this.core.height().getMinBuildHeight();
        for (int z = 0; z < SIDE; z++) {
            for (int x = 0; x < SIDE; x++) {
                int at = z * SIDE + x;
                if (this.chunks[at] == null) continue;
                int lowest = Integer.MAX_VALUE, highest = 0;
                for (int nz = Math.max(0, z - 1); nz <= Math.min(SIDE - 1, z + 1); nz++) {
                    for (int nx = Math.max(0, x - 1); nx <= Math.min(SIDE - 1, x + 1); nx++) {
                        SeedChunk near = this.chunks[nz * SIDE + nx];
                        if (near == null) continue;
                        lowest = Math.min(lowest, near.lowestOpen());
                        highest = Math.max(highest, near.highestSection());
                    }
                }
                // pairs of sections, as Voxy keeps them, with something of the ground below and of the air above
                this.from[at] = Math.max(0, lowest - 1 - minY >> 4) & ~1;
                this.to[at] = Math.min(last, highest + 1 | 1);
                if (this.wanted(x - 1, z - 1)) {
                    this.bottom = Math.min(this.bottom, this.from[at]);
                    this.top = Math.max(this.top, this.to[at]);
                }
            }
        }
        this.lighting.begin((this.top - this.bottom + 1) * 16);
        for (int z = 0; z < SIDE; z++) {
            for (int x = 0; x < SIDE; x++) {
                if (this.chunks[z * SIDE + x] != null) this.light(this.chunks[z * SIDE + x], x, z, this.from[z * SIDE + x]);
            }
        }
        this.lighting.compute(this.core.hasSkyLight());
        return true;
    }

    private static boolean nextToWanted(int x, int z, long skipped) {
        for (int nz = Math.max(0, z - 1); nz <= Math.min(CHUNKS - 1, z + 1); nz++) {
            for (int nx = Math.max(0, x - 1); nx <= Math.min(CHUNKS - 1, x + 1); nx++) {
                if ((skipped >>> nz * CHUNKS + nx & 1L) == 0L) return true;
            }
        }
        return false;
    }

    private boolean wanted(int x, int z) {
        return x >= 0 && z >= 0 && x < CHUNKS && z < CHUNKS && (this.skipped >>> z * CHUNKS + x & 1L) == 0L;
    }

    /** lets the chunks go, so the store can drop them */
    public void done() {
        Arrays.fill(this.chunks, null);
    }

    /** hands over every section of every chunk that is wanted, chunk by chunk and bottom up */
    public void sections(Sections sink) {
        for (int z = 0; z < CHUNKS; z++) {
            for (int x = 0; x < CHUNKS; x++) {
                if (this.wanted(x, z)) this.chunk(x, z, sink);
            }
        }
    }

    /** the number of sections {@link #sections} hands over for this chunk of the tile */
    public int height(int x, int z) {
        int at = (z + 1) * SIDE + x + 1;
        return this.to[at] - this.from[at] + 1;
    }

    private void chunk(int x, int z, Sections sink) {
        int at = (z + 1) * SIDE + x + 1;
        SeedChunk chunk = this.chunks[at];
        Holder<Biome>[] biomes = chunk.ground.biomes;
        for (int i = 0; i < 16; i++) this.biomeOf[i] = Mapper.withBlockBiome(0L, 0, this.biomeId(biomes[i]));
        for (int s = this.from[at]; s <= this.to[at]; s++) {
            this.voxels.setPosition(this.chunkX + x, this.core.height().getMinSection() + s, this.chunkZ + z);
            this.section(chunk.look(s), (x + 1) * 16, (s - this.bottom) * 16, (z + 1) * 16);
            sink.accept(this.voxels);
        }
    }

    private void section(SeedSection section, int x, int layer, int z) {
        long[] out = this.voxels.section;
        int filled = 0;
        if (section.hasOnlyAir()) {
            for (int at = 0; at < 4096; at++) out[at] = Mapper.airWithLight(this.lighting.at(lightAt(at, x, layer, z)));
        } else {
            boolean one = this.read(section.getStates(), true);
            for (int at = 0; at < 4096; at++) {
                long voxel = this.paletteVoxels[one ? 0 : this.cells[at]];
                byte light = this.lighting.at(lightAt(at, x, layer, z));
                if (voxel == 0L) {
                    out[at] = Mapper.airWithLight(light);
                } else {
                    out[at] = Mapper.withLight(voxel | this.biomeOf[at >> 4 & 12 | at >> 2 & 3], light & 255);
                    filled++;
                }
            }
        }
        this.voxels.lvl0NonAirCount = filled;
    }

    private static int lightAt(int at, int x, int layer, int z) {
        return (layer + (at >> 8)) * SeedLighting.LAYER + (z + (at >> 4 & 15)) * SeedLighting.SIDE + x + (at & 15);
    }

    private void light(SeedChunk chunk, int x, int z, int from) {
        short[] blocks = this.lighting.blocks();
        for (int s = this.bottom; s <= this.top; s++) {
            int layer = (s - this.bottom) * 16;
            if (s < from) {
                this.lighting.fill(x * 16, layer, z * 16, SeedLighting.SOLID); // closed ground that nobody looks into
                continue;
            }
            SeedSection section = chunk.look(s);
            if (section.hasOnlyAir()) continue;
            if (this.read(section.getStates(), false)) {
                this.lighting.fill(x * 16, layer, z * 16, this.paletteProperties[0]);
                continue;
            }
            for (int at = 0; at < 4096;) {
                int row = lightAt(at, x * 16, layer, z * 16);
                for (int end = at + 16; at < end; at++) blocks[row++] = this.paletteProperties[this.cells[at]];
            }
        }
    }

    /**
     * Reads the blocks of a section: the place of each in the palette into {@link #cells}, and per place of the palette either the voxel (without light and biome) or
     * what it does to light.
     *
     * @return true when the whole section is the first state of the palette (the cells are not written then)
     */
    private boolean read(PalettedContainer<BlockState> states, boolean voxels) {
        Palette<BlockState> palette = states.data.palette();
        if (!(states.data.storage() instanceof SimpleBitStorage storage)) {
            this.entry(0, palette.valueFor(0), voxels);
            return true;
        }
        int bits = storage.getBits();
        long[] raw = storage.getRaw();
        int perLong = 64 / bits;
        long mask = (1L << bits) - 1L;
        int at = 0;
        for (long word : raw) {
            for (int i = 0; i < perLong && at < 4096; i++, word >>>= bits) this.cells[at++] = (int) (word & mask);
        }
        if (palette instanceof GlobalPalette) {
            // more kinds of blocks than a palette holds: number them in the order they come
            Reference2IntOpenHashMap<BlockState> places = new Reference2IntOpenHashMap<>();
            places.defaultReturnValue(-1);
            for (int i = 0; i < 4096; i++) {
                BlockState state = Block.stateById(this.cells[i]);
                int place = places.getInt(state);
                if (place < 0) {
                    place = places.size();
                    places.put(state, place);
                    this.entry(place, state, voxels);
                }
                this.cells[i] = place;
            }
        } else {
            for (int i = 0; i < palette.getSize(); i++) this.entry(i, palette.valueFor(i), voxels);
        }
        return false;
    }

    private void entry(int place, BlockState state, boolean voxel) {
        if (place >= this.paletteVoxels.length) {
            this.paletteVoxels = Arrays.copyOf(this.paletteVoxels, place * 2);
            this.paletteProperties = Arrays.copyOf(this.paletteProperties, place * 2);
        }
        if (voxel) {
            this.paletteVoxels[place] = state.isAir() ? 0L : Mapper.composeMappingId((byte) 0, this.blockId(state), 0);
        } else {
            short properties = SeedLighting.properties(state);
            this.paletteProperties[place] = properties;
            if (SeedLighting.gives(properties)) this.lighting.sawGlow();
        }
    }

    private int blockId(BlockState state) {
        int id = this.blockIds.getInt(state);
        if (id < 0) this.blockIds.put(state, id = this.mapper.getIdForBlockState(state));
        return id;
    }

    private int biomeId(Holder<Biome> biome) {
        int id = this.biomeIds.getInt(biome);
        if (id < 0) this.biomeIds.put(biome, id = this.mapper.getIdForBiome(biome));
        return id;
    }
}
