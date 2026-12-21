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
import net.minecraft.world.level.lighting.LevelLightEngine;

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

    interface Chunks {
        ChunkAccess at(int chunkX, int chunkZ);
    }

    /** @param light what the light engine of a real world would answer around this chunk */
    SeedRegion(SeedLevel level, int centerX, int centerZ, Chunks chunks, SeedLight light) {
        super(level, window(centerX, centerZ, chunks), ChunkStatus.FEATURES, 1);
        this.seedLevel = level;
        this.light = light;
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
