package me.cortex.voxy.seedgen.terrain;

import java.util.EnumSet;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.worldgen.NovigenChunkGenerator;

/**
 * The decoration of a tile exactly as the real chunks get it: the ground SeedGen builds (the same {@code NovigenColumns.buildColumn} the real generator's terrain
 * and surface rules are) is put into in-memory chunks, then the real generator's own surface decoration runs over them ({@link NovigenChunkGenerator#decorateSurface}:
 * vanilla's surface feature steps and every Novigen populator, in their order, with the random the real chunks seed them with), over a ring of chunks around the
 * tile so what a neighbour places (a tree crown, a shrub) reaches in. The result is read back column by column; no plant, tree or snow layer is invented.
 */
final class TileDecoration implements TreeGrower.ChunkWorld {
    /** what a tile needs of the terrain it decorates */
    interface Ground {
        /** fills {@code states} (index y - minY) with the column, returns the surface height and puts the biome-blended steepness into {@code slope[0]}; structure blocks are in it already */
        int column(int wx, int wz, BlockState[] states, int[] slope);

        /** the biome of a block column, with the generation settings (features) of the world's data */
        Holder<Biome> biome(int wx, int wz);
    }

    /** the blocks below the surface that are kept (everything under is stone no surface feature looks at) */
    private static final int DEPTH = 24;
    private static final EnumSet<Heightmap.Types> AFTER_FEATURES = EnumSet.of(Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE,
            Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);
    private static final EnumSet<Heightmap.Types> BEFORE_FEATURES = EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG);

    private final NovigenChunkGenerator generator;
    private final long seed;
    private final int minY;
    private final int height;
    private final int sea;
    private final Registry<Biome> biomeRegistry;
    private final RegistryAccess access;
    private final StructureManager manager;
    private final LevelHeightAccessor heights;
    /** the chunks of the ground, row major from (firstX, firstZ), size x size */
    private final int firstX;
    private final int firstZ;
    private final int size;
    private final ProtoChunk[] chunks;
    private final int[] lows;
    private final BiomeManager biomeManager;
    private final ProtoChunk outside;
    /**
     * what the ground build found for the columns of the tile itself (not the ring), kept so the tile's own column build does not compute the ground a second time:
     * surface height, steepness, and the blocks under the part that lives in the chunks (run length coded, they are mostly a few thick layers)
     */
    private final int tileChunkX;
    private final int tileChunkZ;
    private final int tileWidth;
    private final int[] tileSurface;
    private final int[] tileSlope;
    private final BlockState[][] lowerStates;
    private final short[][] lowerRuns;
    private final int[] slopeOut = new int[1];

    TileDecoration(RealStructureWorld world, long seed, int minY, int height, int sea, int tileChunkX, int tileChunkZ, int tileChunks) {
        this.generator = world.generator();
        this.seed = seed;
        this.minY = minY;
        this.height = height;
        this.sea = sea;
        this.biomeRegistry = world.biomeRegistry();
        this.access = world.registryAccess();
        this.manager = world.structureManager();
        this.heights = LevelHeightAccessor.create(minY, height);
        // a chunk is decorated from the ground of the 3x3 chunks around it, and the ring of decorated chunks around the tile reaches into it
        this.firstX = tileChunkX - 2;
        this.firstZ = tileChunkZ - 2;
        this.size = tileChunks + 4;
        this.tileChunkX = tileChunkX;
        this.tileChunkZ = tileChunkZ;
        this.tileWidth = tileChunks * 16;
        this.tileSurface = new int[this.tileWidth * this.tileWidth];
        this.tileSlope = new int[this.tileWidth * this.tileWidth];
        this.lowerStates = new BlockState[this.tileWidth * this.tileWidth][];
        this.lowerRuns = new short[this.tileWidth * this.tileWidth][];
        this.chunks = new ProtoChunk[this.size * this.size];
        this.lows = new int[this.size * 16 * this.size * 16];
        this.biomeManager = new BiomeManager((qx, qy, qz) -> this.noiseBiome(qx, qy, qz), BiomeManager.obfuscateSeed(seed));
        this.outside = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, this.heights, this.biomeRegistry, null);
    }

    private ProtoChunk at(int chunkX, int chunkZ) {
        int ix = chunkX - this.firstX;
        int iz = chunkZ - this.firstZ;
        if (ix < 0 || iz < 0 || ix >= this.size || iz >= this.size) return null;
        return this.chunks[ix * this.size + iz];
    }

    @Override
    public ChunkAccess chunk(int chunkX, int chunkZ) {
        ProtoChunk c = this.at(chunkX, chunkZ);
        return c != null ? c : this.outside;
    }

    @Override
    public BiomeManager biomeManager() {
        return this.biomeManager;
    }

    @Override
    public Holder<Biome> noiseBiome(int quartX, int quartY, int quartZ) {
        return this.chunk(quartX >> 2, quartZ >> 2).getNoiseBiome(quartX, quartY, quartZ);
    }

    /** builds the ground of every chunk, then decorates the tile and the ring around it */
    void run(Ground ground, int tileChunkX, int tileChunkZ, int tileChunks) {
        BlockState[] states = new BlockState[this.height];
        for (int ix = 0; ix < this.size; ix++) {
            for (int iz = 0; iz < this.size; iz++) {
                this.chunks[ix * this.size + iz] = this.fill(ground, this.firstX + ix, this.firstZ + iz, states);
            }
        }
        WorldGenLevel level = null;
        for (int cx = tileChunkX - 1; cx <= tileChunkX + tileChunks; cx++) {
            for (int cz = tileChunkZ - 1; cz <= tileChunkZ + tileChunks; cz++) {
                ProtoChunk chunk = this.at(cx, cz);
                Heightmap.primeHeightmaps(chunk, AFTER_FEATURES);
                RandomSource random = RandomSource.create(this.seed ^ ((long) cx * 341873128712L + (long) cz * 132897987541L));
                TreeGrower.World world = new TreeGrower.World(this.generator, this.minY, this.height, null, this.access);
                level = TreeGrower.chunkLevel(this, random, world, this.seed);
                try {
                    this.generator.decorateSurface(level, chunk, this.manager);
                } catch (RuntimeException | StackOverflowError | LinkageError e) {
                    VoxySeedGen.LOGGER.info("Voxy SeedGen could not decorate chunk {},{} ({}); it keeps its bare ground", cx, cz, e.toString());
                }
                // the chunk is finished: the heightmaps of what is in it now (the ones the real chunk keeps up from here on)
                Heightmap.primeHeightmaps(chunk, AFTER_FEATURES);
            }
        }
    }

    private ProtoChunk fill(Ground ground, int chunkX, int chunkZ, BlockState[] states) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, this.heights, this.biomeRegistry, null);
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        @SuppressWarnings("unchecked")
        Holder<Biome>[] quart = new Holder[16];
        for (int qx = 0; qx < 4; qx++) {
            for (int qz = 0; qz < 4; qz++) {
                quart[qx * 4 + qz] = ground.biome(minX + qx * 4, minZ + qz * 4);
            }
        }
        chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> quart[(qx & 3) * 4 + (qz & 3)], null);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int surfaceY = ground.column(minX + lx, minZ + lz, states, this.slopeOut);
                int top = this.height - 1;
                while (top > 0 && states[top].isAir()) top--;
                int low = Math.max(0, Math.min(Math.min(surfaceY, this.sea) - this.minY - DEPTH, top));
                this.keep(minX + lx, minZ + lz, surfaceY, this.slopeOut[0], states, low);
                this.lows[((chunkX - this.firstX) * 16 + lx) * this.size * 16 + (chunkZ - this.firstZ) * 16 + lz] = low;
                for (int i = low; i <= top; i++) {
                    BlockState state = states[i];
                    if (state.isAir()) continue;
                    int y = this.minY + i;
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                    section.setBlockState(lx, y & 15, lz, state, false);
                }
            }
        }
        chunk.setStatus(ChunkStatus.CARVERS);
        Heightmap.primeHeightmaps(chunk, BEFORE_FEATURES);
        return chunk;
    }

    /** remembers the ground of a column of the tile (the ring is not asked for again): surface, steepness and the blocks below {@code low} */
    private void keep(int wx, int wz, int surfaceY, int slope, BlockState[] states, int low) {
        int ix = wx - (this.tileChunkX << 4);
        int iz = wz - (this.tileChunkZ << 4);
        if (ix < 0 || iz < 0 || ix >= this.tileWidth || iz >= this.tileWidth) return;
        int at = ix * this.tileWidth + iz;
        this.tileSurface[at] = surfaceY;
        this.tileSlope[at] = slope;
        int runs = 0;
        for (int i = 0; i < low; i++) if (i == 0 || states[i] != states[i - 1]) runs++;
        BlockState[] kinds = new BlockState[runs];
        short[] lengths = new short[runs];
        int r = -1;
        for (int i = 0; i < low; i++) {
            if (i == 0 || states[i] != states[i - 1]) {
                r++;
                kinds[r] = states[i];
            }
            lengths[r]++;
        }
        this.lowerStates[at] = kinds;
        this.lowerRuns[at] = lengths;
    }

    /** the surface height the ground build gave this column of the tile */
    int surface(int wx, int wz) {
        return this.tileSurface[(wx - (this.tileChunkX << 4)) * this.tileWidth + (wz - (this.tileChunkZ << 4))];
    }

    /** the steepness the ground build gave this column of the tile */
    int slope(int wx, int wz) {
        return this.tileSlope[(wx - (this.tileChunkX << 4)) * this.tileWidth + (wz - (this.tileChunkZ << 4))];
    }

    /** puts the blocks of a tile column that the decorated chunks do not hold (below {@link #read}'s part) into {@code states} */
    void readLower(int wx, int wz, BlockState[] states) {
        int at = (wx - (this.tileChunkX << 4)) * this.tileWidth + (wz - (this.tileChunkZ << 4));
        BlockState[] kinds = this.lowerStates[at];
        short[] lengths = this.lowerRuns[at];
        int i = 0;
        for (int r = 0; r < kinds.length; r++) {
            for (int k = 0; k < lengths[r]; k++) states[i++] = kinds[r];
        }
    }

    /**
     * Replaces the part of a column that was decorated by what the decorated chunk holds now.
     *
     * @return one above the highest block that is not air
     */
    int read(int wx, int wz, BlockState[] states) {
        ProtoChunk chunk = this.at(wx >> 4, wz >> 4);
        int low = this.lows[((wx >> 4) - this.firstX) * 16 * this.size * 16 + (wx & 15) * this.size * 16 + ((wz >> 4) - this.firstZ) * 16 + (wz & 15)];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(wx, 0, wz);
        int top = 0;
        for (int i = low; i < this.height; i++) {
            BlockState state = chunk.getBlockState(pos.setY(this.minY + i));
            states[i] = state;
            if (!state.isAir()) top = i + 1;
        }
        return top;
    }
}
