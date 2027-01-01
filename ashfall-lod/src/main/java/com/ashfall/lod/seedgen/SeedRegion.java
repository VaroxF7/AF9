package com.ashfall.lod.seedgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

/**
 * The region the game's own generation steps work in, reading and writing only the chunks of a {@link SeedTile}.
 *
 * <p>A normal {@link WorldGenRegion} reports villager beds, work stations and the like to the server level and keeps
 * spawned entities. SeedGen must leave no trace in the real world, so both are dropped here.
 */
final class SeedRegion extends WorldGenRegion {

    SeedRegion(ServerLevel level, StaticCache2D<GenerationChunkHolder> chunks, ChunkStep step, ChunkAccess center) {
        super(level, chunks, step, center);
    }

    // The game's versions of the next four write an error to the log for every feature that reaches too far. Some mods' features
    // do that a lot, and SeedGen builds hundreds of times more chunks than a player visits. The results are the same.

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return getChunk(pos.getX() >> 4, pos.getZ() >> 4).getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getChunk(pos.getX() >> 4, pos.getZ() >> 4).getFluidState(pos);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return getChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1;
    }

    @Override
    public boolean ensureCanWrite(BlockPos pos) {
        return isWithinWriteZone(pos);
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int updateFlags, int updateLimit) {
        if (!ensureCanWrite(pos)) {
            return false;
        }
        ChunkAccess chunk = getChunk(pos);
        BlockState old = chunk.setBlockState(pos, state, updateFlags);
        if (state.hasBlockEntity()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", pos.getX());
            tag.putInt("y", pos.getY());
            tag.putInt("z", pos.getZ());
            tag.putString("id", "DUMMY");
            chunk.setBlockEntityNbt(tag);
        } else if (old != null && old.hasBlockEntity()) {
            chunk.removeBlockEntity(pos);
        }
        if ((updateFlags & Block.UPDATE_KNOWN_SHAPE) == 0) {
            BlockPos later = state.getPostProcessPos(this, pos);
            if (later != null) {
                getChunk(later).markPosForPostProcessing(later);
            }
        }
        return true;
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return true;
    }

    /** SeedGen chunks are always made by the current generator, so there is no old terrain to blend with. */
    @Override
    public boolean isOldChunkAround(net.minecraft.world.level.ChunkPos pos, int range) {
        return false;
    }
}
