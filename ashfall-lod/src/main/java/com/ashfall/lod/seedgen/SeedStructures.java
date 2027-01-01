package com.ashfall.lod.seedgen;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/** Structure lookups inside a {@link SeedTile}, without the server's structure cache that the locate command uses. */
final class SeedStructures extends StructureManager {

    private final WorldOptions options;

    SeedStructures(LevelAccessor level, WorldOptions options) {
        super(level, options, null);
        this.options = options;
    }

    @Override
    public StructureManager forWorldGenRegion(WorldGenRegion region) {
        return new SeedStructures(region, options);
    }

    @Override
    public StructureCheckResult checkStructurePresence(ChunkPos pos, Structure structure, StructurePlacement placement, boolean createReference) {
        return StructureCheckResult.START_NOT_PRESENT;
    }

    @Override
    public void addReference(StructureStart start) {
        start.addReference();
    }
}
