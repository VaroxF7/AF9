package com.ashfall.lod.seedgen;

import com.ashfall.lod.world.LodWorld;
import com.ashfall.lod.world.LodWorldManager;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Hands SeedGen's chunks to the LOD world the client has open. */
public final class SeedLodTarget implements SeedTarget {

    /** Background steps that may wait before SeedGen's threads pause, so that visited chunks never queue behind it for long. */
    private static final int MAX_WAITING = 2048;

    private static volatile SeedLodTarget current;

    private final LodWorld world;

    private SeedLodTarget(LodWorld world) {
        this.world = world;
    }

    /** The open LOD world if it is the one of this dimension, else null. The same world always gives the same object. */
    public static SeedTarget of(String dimensionId) {
        LodWorld world = LodWorldManager.active();
        if (world == null) {
            current = null;
            return null;
        }
        if (!world.dimensionId().equals(dimensionId)) {
            return null;
        }
        SeedLodTarget target = current;
        if (target == null || target.world != world) {
            target = new SeedLodTarget(world);
            current = target;
        }
        return target;
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return world.hasChunk(chunkX, chunkZ);
    }

    @Override
    public boolean hasRealChunk(int chunkX, int chunkZ) {
        return world.hasRealChunk(chunkX, chunkZ);
    }

    @Override
    public void setVersion(long version) {
        world.setSeedVersion(version);
    }

    @Override
    public void accept(ChunkAccess chunk, Light light) {
        while (world.pendingWork() > MAX_WAITING && LodWorldManager.active() == world) {
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        world.ingestChunk(chunk, light::light, true);
    }
}
