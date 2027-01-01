package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntBinaryOperator;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

/**
 * Integrates structure piece foundations smoothly with Terra heightfield terrain.
 *
 * <p>Instead of testing {@code beardifier.compute(...) > 0.0} directly (which snaps the entire
 * axis-aligned {@code ±11}-block kernel box to a sheer flat stone monolith), each nearby rigid
 * piece blends from its exact floor height across a Euclidean, organically warped skirt strictly
 * bounded under 12 blocks so adjacent chunks agree seamlessly via {@link StructureManager}.
 */
public final class StructureTerrainBlender {

    /** Kept strictly below vanilla's 12-block StructureStart inflation to guarantee zero chunk seams. */
    static final double MAX_INFLUENCE_RADIUS = 11.8;
    private static final double FOOTPRINT_PAD = 0.5;
    private static final double BASE_SKIRT_RADIUS = 4.5;
    private static final double RADIUS_PER_BLOCK_DIFF = 0.85;
    private static final double BURY_MAX_RADIUS = 7.0;
    private static final double JUNCTION_MAX_RADIUS = 6.5;

    private static final int CHUNK_MARGIN = 12;
    private static final int MAX_OUTPOST_PIECE_RELIEF = 12;
    private static final int MAX_OUTPOST_CORNER_DELTA = 10;

    private StructureTerrainBlender() {
    }

    /** Terrain adjustment mode mirrored from Minecraft's {@link TerrainAdjustment}. */
    public enum AdjustmentMode {
        NONE,
        BEARD_THIN,
        BEARD_BOX,
        BURY,
        /** Village ground: every piece is levelled to one height and the terrain under and between the pieces is flattened to it. */
        PLATEAU
    }

    /** Axis-aligned horizontal footprint and vertical reference height for a structure piece or junction. */
    public record FootprintRegion(
            int minX,
            int maxX,
            int minY,
            int maxY,
            int minZ,
            int maxZ,
            int groundY,
            AdjustmentMode mode,
            boolean isJunction) {
    }

    /** Blended column height together with the peak structure blend factor in {@code [0, 1]}. */
    public record BlendResult(int surfaceY, double blendWeight, double surfaceF) {
        public BlendResult(int surfaceY, double blendWeight) {
            this(surfaceY, blendWeight, surfaceY);
        }
    }

    public static double smoothstep(double t) {
        if (t <= 0.0) return 0.0;
        if (t >= 1.0) return 1.0;
        return t * t * (3.0 - 2.0 * t);
    }

    /**
     * Blends natural column height {@code baseSurfaceY} smoothly with all active structure pieces.
     *
     * <p>Note that only {@code regions} within {@link #MAX_INFLUENCE_RADIUS} contribute; columns inside
     * a rigid footprint + small pad hold the piece floor height so foundations never float, while columns
     * outside taper along a curved hillside ramp down (or gently up into uphill slopes).
     */
    public static BlendResult blendColumn(
            int wx,
            int wz,
            int baseSurfaceY,
            int minY,
            int maxY,
            List<FootprintRegion> regions) {
        return blendColumn(wx, wz, baseSurfaceY, baseSurfaceY, minY, maxY, regions);
    }

    /**
     * As above for a natural ground height that still has its fraction ({@code baseSurfaceF}, rounding to the whole block heights the
     * blend works on). {@link BlendResult#surfaceF()} is then the blended height with its fraction: the smooth sand and snow layers follow it
     * over the village skirt instead of leaving it a staircase of whole blocks.
     */
    public static BlendResult blendColumn(
            int wx,
            int wz,
            double baseSurfaceF,
            int minY,
            int maxY,
            List<FootprintRegion> regions) {
        return blendColumn(wx, wz, (int) Math.round(baseSurfaceF), baseSurfaceF, minY, maxY, regions);
    }

    private static BlendResult blendColumn(
            int wx,
            int wz,
            int baseSurfaceY,
            double baseSurfaceF,
            int minY,
            int maxY,
            List<FootprintRegion> regions) {
        if (regions == null || regions.isEmpty()) {
            return new BlendResult(baseSurfaceY, 0.0, baseSurfaceF);
        }

        double lockedSum = 0.0;
        int lockedCount = 0;
        double weightSum = 0.0;
        double weightedTargetSum = 0.0;
        double maxWeight = 0.0;

        int clampMinY = minY + 5;
        int clampMaxY = maxY - 4;

        for (int i = 0, n = regions.size(); i < n; i++) {
            FootprintRegion r = regions.get(i);
            if (r.mode == AdjustmentMode.NONE) {
                continue;
            }

            int targetY = Math.max(clampMinY, Math.min(clampMaxY, r.groundY - 1));
            int diff = targetY - baseSurfaceY;
            if (diff == 0) {
                continue;
            }

            if (r.mode == AdjustmentMode.BURY) {
                // Buried structures (strongholds, trail ruins) never carve the surface down.
                if (diff <= 0 || diff > 14 || baseSurfaceY < r.minY - 8 || baseSurfaceY > r.maxY + 8) {
                    continue;
                }
            } else if (r.mode != AdjustmentMode.PLATEAU) {
                // Protect deep underground structures (e.g. Ancient Cities at Y=-51) from carving surface craters.
                if (diff < 0 && baseSurfaceY > Math.max(r.maxY + 8, targetY + 14)) {
                    continue;
                }
            }

            int dx = Math.max(0, Math.max(r.minX - wx, wx - r.maxX));
            int dz = Math.max(0, Math.max(r.minZ - wz, wz - r.maxZ));
            double dist = Math.hypot(dx, dz);

            double maxR;
            double pad;
            if (r.isJunction) {
                pad = 0.0;
                maxR = Math.min(JUNCTION_MAX_RADIUS, 3.0 + Math.abs(diff) * 0.6);
            } else if (r.mode == AdjustmentMode.BURY) {
                pad = 0.0;
                maxR = Math.min(BURY_MAX_RADIUS, 4.0 + Math.abs(diff) * 0.35);
            } else if (r.mode == AdjustmentMode.PLATEAU) {
                // a village is levelled by up to ~20 blocks: its skirt is wide enough to ramp that back like a hillside, not a cliff wall
                pad = FOOTPRINT_PAD;
                maxR = Math.min(VILLAGE_SKIRT_MAX, Math.max(6.0, 4.0 + Math.abs(diff) * VILLAGE_RADIUS_PER_BLOCK_DIFF));
            } else {
                pad = FOOTPRINT_PAD;
                maxR = Math.min(MAX_INFLUENCE_RADIUS, Math.max(5.5, BASE_SKIRT_RADIUS + Math.abs(diff) * RADIUS_PER_BLOCK_DIFF));
            }

            if (dist >= maxR) {
                continue;
            }

            double w;
            if (dist <= pad) {
                w = 1.0;
            } else {
                double span = Math.max(0.5, maxR - pad);
                double tRaw = (dist - pad) / span;
                // World-deterministic contour undulation that vanishes identically at tRaw=0 and tRaw=1
                // so foundations stay solid and chunk boundaries never develop seams.
                double organic = (0.65 * Math.sin(wx * 0.17 + wz * 0.11) + 0.35 * Math.cos(wx * 0.13 - wz * 0.21))
                        * 0.08 * Math.sin(Math.PI * tRaw);
                double t = Math.max(0.0, Math.min(1.0, tRaw + organic));
                w = 1.0 - smoothstep(t);
            }

            if (w <= 0.0) {
                continue;
            }
            if (!r.isJunction && w >= 0.999) {
                lockedSum += targetY;
                lockedCount++;
            }

            double weight = w * w;
            weightSum += weight;
            weightedTargetSum += weight * targetY;
            if (w > maxWeight) {
                maxWeight = w;
            }
        }

        if (maxWeight <= 0.0) {
            return new BlendResult(baseSurfaceY, 0.0, baseSurfaceF);
        }

        if (lockedCount > 0) {
            int pinnedY = Math.max(clampMinY, Math.min(clampMaxY, (int) Math.round(lockedSum / lockedCount)));
            return new BlendResult(pinnedY, 1.0, pinnedY);
        }

        double blendedTarget = weightedTargetSum / weightSum;
        double smoothY = baseSurfaceF * (1.0 - maxWeight) + blendedTarget * maxWeight;
        int finalY = Math.max(clampMinY, Math.min(clampMaxY, (int) Math.round(smoothY)));
        // the fraction is only meaningful while the whole block height was not clamped
        double smoothF = Math.max(clampMinY, Math.min(clampMaxY, smoothY));
        return new BlendResult(finalY, maxWeight, smoothF);
    }

    /**
     * Collects structure piece footprints anchored near {@code chunkPos} using the exact same
     * {@code StructureStart} / 12-block radius contract as Minecraft's {@code Beardifier}.
     */
    public static List<FootprintRegion> collectRegions(StructureManager structureManager, ChunkPos chunkPos) {
        if (structureManager == null) {
            return Collections.emptyList();
        }
        List<StructureStart> starts = GameStructures.starts(structureManager, 
                chunkPos, s -> s.terrainAdaptation() != TerrainAdjustment.NONE);
        if (starts.isEmpty()) {
            return Collections.emptyList();
        }
        return collectRegions(starts, structureManager.registryAccess().lookupOrThrow(Registries.STRUCTURE), chunkPos);
    }

    /**
     * The same footprints from the structure starts the chunk references (every start whose box reaches the chunk, with any terrain adjustment or none: the ones with none
     * are skipped here), for callers that hold the starts themselves instead of a {@link StructureManager}: SeedGen builds them without a level.
     */
    public static List<FootprintRegion> collectRegions(List<StructureStart> allStarts, Registry<Structure> structureRegistry, ChunkPos chunkPos) {
        List<StructureStart> starts = new ArrayList<>();
        for (StructureStart start : allStarts) {
            if (start.getStructure().terrainAdaptation() != TerrainAdjustment.NONE) starts.add(start);
        }
        if (starts.isEmpty()) {
            return Collections.emptyList();
        }

        int minBlockX = chunkPos.getMinBlockX();
        int minBlockZ = chunkPos.getMinBlockZ();
        int maxBlockX = minBlockX + 15;
        int maxBlockZ = minBlockZ + 15;
        List<FootprintRegion> regions = new ArrayList<>();

        for (int si = 0, sn = starts.size(); si < sn; si++) {
            StructureStart start = starts.get(si);
            AdjustmentMode startMode = toMode(start.getStructure().terrainAdaptation());
            List<StructurePiece> pieces = start.getPieces();
            if (startMode != AdjustmentMode.NONE && isVillage(structureRegistry, start.getStructure())) {
                // One flat plateau for the whole village (padded so the gaps between buildings are levelled too).
                int ground = villageGroundLevel(pieces);
                for (int pi = 0, pn = pieces.size(); pi < pn; pi++) {
                    StructurePiece piece = pieces.get(pi);
                    if (!piece.isCloseToChunk(chunkPos, VILLAGE_REACH)) {
                        continue;
                    }
                    BoundingBox box = piece.getBoundingBox();
                    regions.add(new FootprintRegion(
                            box.minX() - VILLAGE_PAD, box.maxX() + VILLAGE_PAD, box.minY(), box.maxY(),
                            box.minZ() - VILLAGE_PAD, box.maxZ() + VILLAGE_PAD, ground, AdjustmentMode.PLATEAU, false));
                }
                continue;
            }
            for (int pi = 0, pn = pieces.size(); pi < pn; pi++) {
                StructurePiece piece = pieces.get(pi);
                if (!piece.isCloseToChunk(chunkPos, CHUNK_MARGIN)) {
                    continue;
                }
                if (piece instanceof PieceBeardifierModifier modifier) {
                    AdjustmentMode mode = toMode(modifier.getTerrainAdjustment());
                    if (mode != AdjustmentMode.NONE) {
                        BoundingBox box = modifier.getBeardifierBox();
                        regions.add(new FootprintRegion(
                                box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                                box.minY() + modifier.getBeardifierGroundLevelDelta(), mode, false));
                    }
                } else if (piece instanceof PoolElementStructurePiece poolPiece) {
                    if (poolPiece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID
                            && startMode != AdjustmentMode.NONE) {
                        BoundingBox box = poolPiece.getBoundingBox();
                        regions.add(new FootprintRegion(
                                box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                                box.minY() + poolPiece.getGroundLevelDelta(), startMode, false));
                    }
                    List<JigsawJunction> junctions = poolPiece.getJunctions();
                    for (int ji = 0, jn = junctions.size(); ji < jn; ji++) {
                        JigsawJunction junction = junctions.get(ji);
                        int jx = junction.getSourceX();
                        int jz = junction.getSourceZ();
                        if (jx > minBlockX - CHUNK_MARGIN && jx < maxBlockX + CHUNK_MARGIN
                                && jz > minBlockZ - CHUNK_MARGIN && jz < maxBlockZ + CHUNK_MARGIN) {
                            int jy = junction.getSourceGroundY();
                            regions.add(new FootprintRegion(
                                    jx, jx, jy, jy + 3, jz, jz, jy, AdjustmentMode.BEARD_THIN, true));
                        }
                    }
                } else if (startMode != AdjustmentMode.NONE) {
                    BoundingBox box = piece.getBoundingBox();
                    regions.add(new FootprintRegion(
                            box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                            box.minY(), startMode, false));
                }
            }
        }
        return regions.isEmpty() ? Collections.emptyList() : regions;
    }

    /**
     * Checks whether all placed pieces of an outpost sit on dry land at mutually coherent elevations
     * (prevents submerged river tents/cages or sheer cliff-hanging feature shelves).
     */
    public static boolean areOutpostPiecesGrounded(
            StructureStart start,
            IntBinaryOperator heightSampler,
            int seaLevel) {
        if (start == null) {
            return false;
        }
        List<StructurePiece> pieces = start.getPieces();
        if (pieces.isEmpty()) {
            return false;
        }

        List<FootprintRegion> footprints = new ArrayList<>(pieces.size());
        for (int i = 0, n = pieces.size(); i < n; i++) {
            StructurePiece piece = pieces.get(i);
            BoundingBox box = piece.getBoundingBox();
            int groundY = box.minY();
            boolean rigid = true;
            if (piece instanceof PoolElementStructurePiece poolPiece) {
                groundY = box.minY() + poolPiece.getGroundLevelDelta();
                rigid = poolPiece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
            }
            footprints.add(new FootprintRegion(
                    box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                    groundY, rigid ? AdjustmentMode.BEARD_THIN : AdjustmentMode.NONE, false));
        }
        return arePieceBoundsGrounded(footprints, heightSampler, seaLevel);
    }

    /** Pure-Java outpost piece sanity check testable without live Minecraft registries. */
    static boolean arePieceBoundsGrounded(
            List<FootprintRegion> pieces,
            IntBinaryOperator heightSampler,
            int seaLevel) {
        if (pieces == null || pieces.isEmpty()) {
            return false;
        }
        int minRigidGroundY = Integer.MAX_VALUE;
        int maxRigidGroundY = Integer.MIN_VALUE;

        for (int i = 0, n = pieces.size(); i < n; i++) {
            FootprintRegion piece = pieces.get(i);
            int cx = (piece.minX + piece.maxX) >> 1;
            int cz = (piece.minZ + piece.maxZ) >> 1;
            if (heightSampler.applyAsInt(cx, cz) < seaLevel + 1) {
                return false;
            }

            int hMinMin = heightSampler.applyAsInt(piece.minX, piece.minZ);
            int hMaxMin = heightSampler.applyAsInt(piece.maxX, piece.minZ);
            int hMinMax = heightSampler.applyAsInt(piece.minX, piece.maxZ);
            int hMaxMax = heightSampler.applyAsInt(piece.maxX, piece.maxZ);
            if (hMinMin < seaLevel || hMaxMin < seaLevel || hMinMax < seaLevel || hMaxMax < seaLevel) {
                return false;
            }

            if (piece.mode != AdjustmentMode.NONE) {
                if (piece.groundY < minRigidGroundY) minRigidGroundY = piece.groundY;
                if (piece.groundY > maxRigidGroundY) maxRigidGroundY = piece.groundY;

                int expectedFloor = piece.groundY - 1;
                if (expectedFloor < seaLevel) {
                    return false;
                }
                if (Math.abs(expectedFloor - hMinMin) > MAX_OUTPOST_CORNER_DELTA
                        || Math.abs(expectedFloor - hMaxMin) > MAX_OUTPOST_CORNER_DELTA
                        || Math.abs(expectedFloor - hMinMax) > MAX_OUTPOST_CORNER_DELTA
                        || Math.abs(expectedFloor - hMaxMax) > MAX_OUTPOST_CORNER_DELTA) {
                    return false;
                }
            }
        }

        if (minRigidGroundY != Integer.MAX_VALUE && (maxRigidGroundY - minRigidGroundY) > MAX_OUTPOST_PIECE_RELIEF) {
            return false;
        }
        return true;
    }

    /**
     * Checks that an entire structure footprint (such as a Woodland Mansion, which builds its own
     * cobblestone foundation down to solid blocks) sits above {@code seaLevel} with total terrain
     * relief at most {@code maxRelief} blocks, preventing giant cliff/river-spanning walls.
     */
    public static boolean isFootprintFlatDryGround(
            int minX,
            int maxX,
            int minZ,
            int maxZ,
            IntBinaryOperator heightSampler,
            int seaLevel,
            int step,
            int maxRelief) {
        if (maxX < minX || maxZ < minZ || step <= 0) {
            return false;
        }
        int minH = Integer.MAX_VALUE;
        int maxH = Integer.MIN_VALUE;
        for (int x = minX; x <= maxX; x += step) {
            for (int z = minZ; z <= maxZ; z += step) {
                int h = heightSampler.applyAsInt(x, z);
                if (h < seaLevel + 1) {
                    return false;
                }
                if (h < minH) minH = h;
                if (h > maxH) maxH = h;
                if (maxH - minH > maxRelief) {
                    return false;
                }
            }
            int edgeH = heightSampler.applyAsInt(x, maxZ);
            if (edgeH < seaLevel + 1) return false;
            if (edgeH < minH) minH = edgeH;
            if (edgeH > maxH) maxH = edgeH;
            if (maxH - minH > maxRelief) return false;
        }
        for (int z = minZ; z <= maxZ; z += step) {
            int edgeH = heightSampler.applyAsInt(maxX, z);
            if (edgeH < seaLevel + 1) return false;
            if (edgeH < minH) minH = edgeH;
            if (edgeH > maxH) maxH = edgeH;
            if (maxH - minH > maxRelief) return false;
        }
        int cornerH = heightSampler.applyAsInt(maxX, maxZ);
        if (cornerH < seaLevel + 1) return false;
        if (cornerH < minH) minH = cornerH;
        if (cornerH > maxH) maxH = cornerH;
        return maxH - minH <= maxRelief;
    }

    /** Padding (blocks) added around every village piece when its ground is levelled. */
    static final int VILLAGE_PAD = 3;
    /** Widest skirt (blocks) of the village plateau, reached at a height step of about 15 blocks. */
    static final double VILLAGE_SKIRT_MAX = 24.0;
    /** How fast the village skirt widens with the height step (about 1.3 blocks out per block up or down, an even hillside). */
    static final double VILLAGE_RADIUS_PER_BLOCK_DIFF = 1.3;
    /** How far (blocks) from a village piece's own box the levelled ground and its skirt can reach: padding plus the widest skirt. */
    public static final int VILLAGE_REACH = VILLAGE_PAD + (int) Math.ceil(VILLAGE_SKIRT_MAX);
    /**
     * Extra margin (blocks) by which the generator adds village references to chunks, beyond the 12 blocks the game already adds around every
     * structure with a terrain adjustment. A chunk only sees the structures it holds a reference to, so without it the village skirt
     * ({@link #VILLAGE_REACH} blocks) stopped dead at the first chunk border outside that 12 block margin: a straight step in the ground.
     */
    public static final int VILLAGE_REFERENCE_MARGIN = VILLAGE_REACH - 12 + 1;

    /** Rock (blocks) kept solid under the ground of a village piece or a rigid structure piece, as vanilla's beard keeps caves away from them. */
    static final int STRUCTURE_CAVE_ROOF = 12;
    /** Over how many blocks beside a piece's footprint that solid rock thins out to nothing. */
    static final double STRUCTURE_CAVE_ROOF_TAPER = 8.0;

    /**
     * How many blocks under {@code surfaceY} (the column's ground after the structure blend) must stay solid rock: {@link #STRUCTURE_CAVE_ROOF}
     * under and right beside a village piece or a rigid surface structure piece, thinning out over {@link #STRUCTURE_CAVE_ROOF_TAPER} blocks.
     * The vanilla noise router adds the structure beard to its density, so its caves never open under a village; Terra carves its caves and
     * runs vanilla's carvers after the terrain is filled, so this rock is put back after them. Buried structures and structures deep under the
     * ground (Ancient Cities) do not count. 0 when no piece is near.
     */
    public static int caveRoofDepth(int wx, int wz, int surfaceY, List<FootprintRegion> regions) {
        if (regions == null || regions.isEmpty()) {
            return 0;
        }
        double best = 0.0;
        for (int i = 0, n = regions.size(); i < n; i++) {
            FootprintRegion r = regions.get(i);
            if (r.isJunction || r.mode == AdjustmentMode.NONE || r.mode == AdjustmentMode.BURY) {
                continue;
            }
            if (r.maxY < surfaceY - STRUCTURE_CAVE_ROOF || r.groundY - 1 > surfaceY + STRUCTURE_CAVE_ROOF * 2) {
                continue; // a structure deep under this ground, or one floating far above it
            }
            int dx = Math.max(0, Math.max(r.minX - wx, wx - r.maxX));
            int dz = Math.max(0, Math.max(r.minZ - wz, wz - r.maxZ));
            double dist = Math.hypot(dx, dz);
            double w = dist <= FOOTPRINT_PAD ? 1.0 : 1.0 - smoothstep((dist - FOOTPRINT_PAD) / STRUCTURE_CAVE_ROOF_TAPER);
            if (w > best) {
                best = w;
            }
        }
        return (int) Math.round(STRUCTURE_CAVE_ROOF * best);
    }

    /** True for vanilla and modded villages (the village tag, or a "village" structure id). */
    public static boolean isVillage(Registry<Structure> registry, Structure structure) {
        Identifier id = registry.getKey(structure);
        return (id != null && id.getPath().contains("village")) || registry.wrapAsHolder(structure).is(StructureTags.VILLAGE);
    }

    /** The y of the first free block above the ground that a piece was built for. */
    public static int pieceGroundLevel(StructurePiece piece) {
        BoundingBox box = piece.getBoundingBox();
        if (piece instanceof PoolElementStructurePiece poolPiece) {
            return box.minY() + poolPiece.getGroundLevelDelta();
        }
        return box.minY();
    }

    /** The common ground level of a village: the median of its pieces' ground levels. */
    public static int villageGroundLevel(List<StructurePiece> pieces) {
        if (pieces.isEmpty()) {
            return 0;
        }
        int[] levels = new int[pieces.size()];
        for (int i = 0; i < levels.length; i++) {
            levels[i] = pieceGroundLevel(pieces.get(i));
        }
        java.util.Arrays.sort(levels);
        return levels[levels.length / 2];
    }

    private static AdjustmentMode toMode(TerrainAdjustment adj) {
        if (adj == null) {
            return AdjustmentMode.NONE;
        }
        return switch (adj) {
            case NONE, ENCAPSULATE -> AdjustmentMode.NONE; // ENCAPSULATE (trial chambers) came after 1.20.1
            case BEARD_THIN -> AdjustmentMode.BEARD_THIN;
            case BEARD_BOX -> AdjustmentMode.BEARD_BOX;
            case BURY -> AdjustmentMode.BURY;
        };
    }
}
