package com.ashfall.terrain.util;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/** Structure questions the game answered with one call in 1.20.1 and no longer does, with the answers of 1.20.1. */
public final class GameStructures {
    private GameStructures() {}

    /** True where the chunk of the position is referenced by any structure (1.20.1's {@code StructureManager.hasAnyStructureAt}). */
    public static boolean anyAt(StructureManager structures, BlockPos pos) {
        return !structures.getAllStructuresAt(pos).isEmpty();
    }

    /** True where a structure references this chunk (1.20.1's {@code ChunkAccess.hasAnyStructureReferences}). */
    public static boolean anyIn(ChunkAccess chunk) {
        return !chunk.getAllReferences().isEmpty();
    }

    public static List<StructureStart> starts(StructureManager structures, ChunkPos pos, Predicate<Structure> matching) {
        return structures.startsForStructure(pos.x(), pos.z(), matching);
    }
}
