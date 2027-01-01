package com.ashfall.lod.seedgen;

import java.util.concurrent.CompletableFuture;

import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** One in-memory chunk of a {@link SeedTile}. It is never handed to the server's chunk map. */
final class SeedHolder extends GenerationChunkHolder {

    final ProtoChunk chunk;

    SeedHolder(ProtoChunk chunk) {
        super(chunk.getPos());
        this.chunk = chunk;
    }

    @Override
    public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) {
        return chunk;
    }

    @Override
    public ChunkAccess getChunkIfPresent(ChunkStatus status) {
        return chunk;
    }

    @Override
    public ChunkAccess getLatestChunk() {
        return chunk;
    }

    @Override
    public ChunkStatus getPersistedStatus() {
        return chunk.getPersistedStatus();
    }

    @Override
    protected void addSaveDependency(CompletableFuture<?> sync) {
    }

    @Override
    public int getTicketLevel() {
        return 0;
    }

    @Override
    public int getQueueLevel() {
        return 0;
    }
}
