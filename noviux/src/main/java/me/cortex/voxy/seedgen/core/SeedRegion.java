package me.cortex.voxy.seedgen.core;

import java.util.AbstractList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * The window a chunk is decorated through: the game's own {@link WorldGenRegion}, 17 x 17 chunks as in a real world, of which the middle 3 x 3 hold the ground and the
 * rest only structure starts and biomes. Everything a feature asks is answered by the game's code; only what leaves the region (entities, light, block updates) is cut off.
 */
final class SeedRegion extends WorldGenRegion {
    /** chunks around the centre a feature may look at, {@code ChunkStatus.FEATURES.getRange()} */
    static final int RANGE = 8;
    private static final int SIDE = 2 * RANGE + 1;
    private final SeedLevel seedLevel;
    private final SeedLight light;
    /** the 3 x 3 chunks in the middle, which nearly every question is about: found without the checks of the game's list */
    private final ChunkAccess[] near = new ChunkAccess[9];
    private final int nearX;
    private final int nearZ;

    interface Chunks {
        ChunkAccess at(int chunkX, int chunkZ);
    }

    /** @param light what the light engine of a real world would answer around this chunk */
    SeedRegion(SeedLevel level, int centerX, int centerZ, Chunks chunks, SeedLight light) {
        super(level, window(centerX, centerZ, chunks), ChunkStatus.FEATURES, 1);
        this.seedLevel = level;
        this.light = light;
        this.nearX = centerX - 1;
        this.nearZ = centerZ - 1;
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ) {
        int dx = chunkX - this.nearX;
        int dz = chunkZ - this.nearZ;
        if (dx < 0 || dx > 2 || dz < 0 || dz > 2) return super.getChunk(chunkX, chunkZ);
        ChunkAccess chunk = this.near[dz * 3 + dx];
        if (chunk == null) this.near[dz * 3 + dx] = chunk = super.getChunk(chunkX, chunkZ);
        return chunk;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return this.getChunk(pos.getX() >> 4, pos.getZ() >> 4).getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return this.getChunk(pos.getX() >> 4, pos.getZ() >> 4).getFluidState(pos);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return this.getChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1;
    }

    @Override
    public boolean ensureCanWrite(BlockPos pos) {
        int dx = (pos.getX() >> 4) - this.nearX;
        int dz = (pos.getZ() >> 4) - this.nearZ;
        return dx >= 0 && dx < 3 && dz >= 0 && dz < 3 || super.ensureCanWrite(pos);
    }

    /** the region's list of chunks, row by row (x first); a far chunk is only made when something asks for it */
    private static List<ChunkAccess> window(int centerX, int centerZ, Chunks chunks) {
        ChunkAccess[] known = new ChunkAccess[SIDE * SIDE];
        return new AbstractList<>() {
            @Override
            public ChunkAccess get(int index) {
                ChunkAccess chunk = known[index];
                if (chunk == null) known[index] = chunk = chunks.at(centerX - RANGE + index % SIDE, centerZ - RANGE + index / SIDE);
                return chunk;
            }

            @Override
            public int size() {
                return SIDE * SIDE;
            }
        };
    }

    @Override public LevelLightEngine getLightEngine() { return this.light; }
    /** entities (animals of a structure, item frames) are not part of far terrain */
    @Override public boolean addFreshEntity(Entity entity) { return true; }
    @Override public boolean isOldChunkAround(net.minecraft.world.level.ChunkPos pos, int radius) { return false; }
    @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) { return new DifficultyInstance(this.seedLevel.getDifficulty(), 0L, 0L, 0.0f); }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        BlockState state = this.getBlockState(pos);
        if (!state.hasBlockEntity()) return null;
        try {
            return super.getBlockEntity(pos);
        } catch (RuntimeException | LinkageError e) {
            return null; // a block entity that needs a running world: its contents are not drawn
        }
    }
}
