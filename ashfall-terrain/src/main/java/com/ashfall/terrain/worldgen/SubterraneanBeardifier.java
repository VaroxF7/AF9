package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Applies vanilla 3D {@link Beardifier} carving and floor foundation support for subterranean
 * {@link TerrainAdjustment#BEARD_BOX} / {@link TerrainAdjustment#BEARD_THIN} structures such as Ancient Cities.
 *
 * <p>Because Terra fills terrain columns by heightfield rather than a 3D density router, and
 * {@link StructureTerrainBlender} skips deep structures to avoid surface craters, deep structures
 * otherwise generate buried inside solid deepslate or cut by deep carvers, lava, and aquifers.
 */
public final class SubterraneanBeardifier {

    private static final double CARVE_THRESHOLD = -0.14;
    private static final double FOUNDATION_THRESHOLD = 0.14;
    private static final double QUICK_SKIP_DENSITY = 0.09;
    private static final int SUBTERRANEAN_CLEARANCE = 10;
    private static final int SURFACE_ROOF_MARGIN = TerraCaveField.ROOF;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();

    private SubterraneanBeardifier() {
    }

    /** Piece bounding volume above the ground floor that must stay open cavern air. */
    public record ClearBox(int minX, int maxX, int groundY, int maxY, int minZ, int maxZ) {
        boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= groundY && y <= maxY && z >= minZ && z <= maxZ;
        }

        boolean withinKernelXZ(int x, int z) {
            return x >= minX - Beardifier.BEARD_KERNEL_RADIUS
                    && x <= maxX + Beardifier.BEARD_KERNEL_RADIUS
                    && z >= minZ - Beardifier.BEARD_KERNEL_RADIUS
                    && z <= maxZ + Beardifier.BEARD_KERNEL_RADIUS;
        }
    }

    /** Chunk-local collection of subterranean structure pieces, junctions, and their {@link Beard}. */
    public record Context(
            Beard beard,
            List<ClearBox> clearBoxes,
            List<JigsawJunction> junctions,
            int minY,
            int maxY) {

        boolean affectsColumn(int wx, int wz) {
            for (int i = 0, n = clearBoxes.size(); i < n; i++) {
                if (clearBoxes.get(i).withinKernelXZ(wx, wz)) {
                    return true;
                }
            }
            for (int i = 0, n = junctions.size(); i < n; i++) {
                JigsawJunction j = junctions.get(i);
                if (Math.abs(wx - j.getSourceX()) <= Beardifier.BEARD_KERNEL_RADIUS
                        && Math.abs(wz - j.getSourceZ()) <= Beardifier.BEARD_KERNEL_RADIUS) {
                    return true;
                }
            }
            return false;
        }

        boolean isInsideClearBox(int wx, int wy, int wz) {
            for (int i = 0, n = clearBoxes.size(); i < n; i++) {
                if (clearBoxes.get(i).contains(wx, wy, wz)) {
                    return true;
                }
            }
            return false;
        }
    }

    public static Context collect(
            StructureManager structureManager,
            ChunkPos chunkPos,
            IntBinaryOperator heightSampler) {
        if (structureManager == null) {
            return null;
        }
        List<StructureStart> starts = GameStructures.starts(structureManager, 
                chunkPos, s -> s.terrainAdaptation() != TerrainAdjustment.NONE);
        if (starts.isEmpty()) {
            return null;
        }

        Registry<Structure> structureRegistry =
                structureManager.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        int minBlockX = chunkPos.getMinBlockX();
        int minBlockZ = chunkPos.getMinBlockZ();
        int maxBlockX = minBlockX + 15;
        int maxBlockZ = minBlockZ + 15;

        ObjectList<Beardifier.Rigid> rigids = new ObjectArrayList<>(16);
        ObjectList<JigsawJunction> junctions = new ObjectArrayList<>(32);
        List<ClearBox> clearBoxes = new ArrayList<>(16);
        int[] yBounds = { Integer.MAX_VALUE, Integer.MIN_VALUE };

        for (int si = 0, sn = starts.size(); si < sn; si++) {
            StructureStart start = starts.get(si);
            if (StructureTerrainBlender.isVillage(structureRegistry, start.getStructure())) {
                continue;
            }
            TerrainAdjustment startAdj = start.getStructure().terrainAdaptation();
            List<StructurePiece> pieces = start.getPieces();
            for (int pi = 0, pn = pieces.size(); pi < pn; pi++) {
                StructurePiece piece = pieces.get(pi);
                if (!piece.isCloseToChunk(chunkPos, Beardifier.BEARD_KERNEL_RADIUS)) {
                    continue;
                }
                if (piece instanceof PieceBeardifierModifier modifier) {
                    TerrainAdjustment adj = modifier.getTerrainAdjustment();
                    if (isCarvingAdjustment(adj)) {
                        BoundingBox box = modifier.getBeardifierBox();
                        if (isSubterranean(box, heightSampler)) {
                            addRigid(rigids, clearBoxes, yBounds, box, adj, modifier.getBeardifierGroundLevelDelta());
                        }
                    }
                } else if (piece instanceof PoolElementStructurePiece poolPiece) {
                    if (isCarvingAdjustment(startAdj)) {
                        if (poolPiece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID) {
                            BoundingBox box = poolPiece.getBoundingBox();
                            if (isSubterranean(box, heightSampler)) {
                                addRigid(rigids, clearBoxes, yBounds, box, startAdj, poolPiece.getGroundLevelDelta());
                            }
                        }
                        List<JigsawJunction> pieceJunctions = poolPiece.getJunctions();
                        for (int ji = 0, jn = pieceJunctions.size(); ji < jn; ji++) {
                            JigsawJunction junction = pieceJunctions.get(ji);
                            int jx = junction.getSourceX();
                            int jz = junction.getSourceZ();
                            if (jx >= minBlockX - Beardifier.BEARD_KERNEL_RADIUS
                                    && jx <= maxBlockX + Beardifier.BEARD_KERNEL_RADIUS
                                    && jz >= minBlockZ - Beardifier.BEARD_KERNEL_RADIUS
                                    && jz <= maxBlockZ + Beardifier.BEARD_KERNEL_RADIUS
                                    && junction.getSourceGroundY() + 4
                                            < heightSampler.applyAsInt(jx, jz) - SUBTERRANEAN_CLEARANCE) {
                                junctions.add(junction);
                                int jy = junction.getSourceGroundY();
                                yBounds[0] = Math.min(yBounds[0], jy - Beardifier.BEARD_KERNEL_RADIUS);
                                yBounds[1] = Math.max(yBounds[1], jy + Beardifier.BEARD_KERNEL_RADIUS);
                            }
                        }
                    }
                } else if (isCarvingAdjustment(startAdj)) {
                    BoundingBox box = piece.getBoundingBox();
                    if (isSubterranean(box, heightSampler)) {
                        addRigid(rigids, clearBoxes, yBounds, box, startAdj, 0);
                    }
                }
            }
        }

        if (rigids.isEmpty() && junctions.isEmpty()) {
            return null;
        }
        return new Context(
                new Beard(rigids, junctions),
                clearBoxes,
                List.copyOf(junctions),
                yBounds[0],
                yBounds[1]);
    }

    /**
     * The pull of the structures on the ground around them, in the doubles of 1.20.1's {@code Beardifier} (26.4's counts in floats and only answers for whole
     * density volumes); only the two adjustments that carve are ever asked for here.
     */
    record Beard(List<Beardifier.Rigid> pieces, List<JigsawJunction> junctions) {
        private static final int R = Beardifier.BEARD_KERNEL_RADIUS;
        private static final float[] KERNEL = new float[2 * R * 2 * R * 2 * R];

        static {
            for (int z = 0; z < 2 * R; z++) {
                for (int x = 0; x < 2 * R; x++) {
                    for (int y = 0; y < 2 * R; y++) {
                        KERNEL[(z * 2 * R + x) * 2 * R + y] = (float) Math.pow(Math.E, -Mth.lengthSquared(x - R, y - R + 0.5, z - R) / 16.0);
                    }
                }
            }
        }

        double at(int x, int y, int z) {
            double sum = 0.0;
            for (int i = 0, n = this.pieces.size(); i < n; i++) {
                Beardifier.Rigid piece = this.pieces.get(i);
                BoundingBox box = piece.box();
                int dx = Math.max(0, Math.max(box.minX() - x, x - box.maxX()));
                int dz = Math.max(0, Math.max(box.minZ() - z, z - box.maxZ()));
                int ground = box.minY() + piece.groundLevelDelta();
                int up = y - ground;
                int dy = piece.terrainAdjustment() == TerrainAdjustment.BEARD_BOX ? Math.max(0, Math.max(ground - y, y - box.maxY())) : up;
                sum += pull(dx, dy, dz, up) * 0.8;
            }
            for (int i = 0, n = this.junctions.size(); i < n; i++) {
                JigsawJunction junction = this.junctions.get(i);
                int dy = y - junction.getSourceGroundY();
                sum += pull(x - junction.getSourceX(), dy, z - junction.getSourceZ(), dy) * 0.4;
            }
            return sum;
        }

        private static double pull(int dx, int dy, int dz, int up) {
            if (dx < -R || dx >= R || dy < -R || dy >= R || dz < -R || dz >= R) return 0.0;
            double h = up + 0.5;
            double d = -h * Mth.fastInvSqrt(Mth.lengthSquared(dx, h, dz) / 2.0) / 2.0;
            return d * KERNEL[((dz + R) * 2 * R + dx + R) * 2 * R + dy + R];
        }
    }

    public static void applyToChunk(
            ChunkAccess chunk,
            Context ctx,
            NoiseGenerator noise,
            IntBinaryOperator heightSampler,
            int minWorldY,
            int maxWorldY) {
        if (ctx == null) {
            return;
        }
        int floorY = minWorldY + 5;
        int scanMinY = Math.max(floorY, ctx.minY());
        int scanMaxY = Math.min(maxWorldY, ctx.maxY());
        if (scanMinY > scanMaxY) {
            return;
        }

        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                if (!ctx.affectsColumn(wx, wz)) {
                    continue;
                }
                int surfaceY = TerraColumns.clampSurface(heightSampler.applyAsInt(wx, wz), minWorldY, maxWorldY);
                int colMaxY = Math.min(scanMaxY, surfaceY - SURFACE_ROOF_MARGIN);
                if (scanMinY > colMaxY) {
                    continue;
                }

                for (int y = scanMinY; y <= colMaxY; y++) {
                    pos.set(lx, y, lz);
                    BlockState cur = chunk.getBlockState(pos);
                    if (cur.is(Blocks.BEDROCK)) {
                        continue;
                    }
                    if (ctx.isInsideClearBox(wx, y, wz)) {
                        if (!cur.isAir()) {
                            chunk.setBlockState(pos, CAVE_AIR, 0);
                        }
                        continue;
                    }

                    double density = ctx.beard().at(wx, y, wz);
                    if (Math.abs(density) < QUICK_SKIP_DENSITY) {
                        continue;
                    }
                    double wobble = noise != null ? noise.noise3(wx / 14.0f, y / 10.0f, wz / 14.0f) * 0.045 : 0.0;
                    double adjusted = density + wobble;
                    if (adjusted < CARVE_THRESHOLD) {
                        if (!cur.isAir()) {
                            chunk.setBlockState(pos, CAVE_AIR, 0);
                        }
                    } else if (adjusted > FOUNDATION_THRESHOLD) {
                        if (cur.isAir() || cur.is(Blocks.WATER) || cur.is(Blocks.LAVA) || !cur.getFluidState().isEmpty()) {
                            chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, 0);
                        }
                    }
                }
            }
        }
    }

    static boolean isSubterranean(BoundingBox box, IntBinaryOperator heightSampler) {
        int cx = (box.minX() + box.maxX()) >> 1;
        int cz = (box.minZ() + box.maxZ()) >> 1;
        return box.maxY() < heightSampler.applyAsInt(cx, cz) - SUBTERRANEAN_CLEARANCE;
    }

    private static boolean isCarvingAdjustment(TerrainAdjustment adj) {
        return adj == TerrainAdjustment.BEARD_BOX || adj == TerrainAdjustment.BEARD_THIN;
    }

    private static void addRigid(
            ObjectList<Beardifier.Rigid> rigids,
            List<ClearBox> clearBoxes,
            int[] yBounds,
            BoundingBox box,
            TerrainAdjustment adj,
            int groundLevelDelta) {
        rigids.add(new Beardifier.Rigid(box, adj, groundLevelDelta));
        int groundY = box.minY() + groundLevelDelta;
        clearBoxes.add(new ClearBox(box.minX(), box.maxX(), groundY, Math.max(groundY, box.maxY()), box.minZ(), box.maxZ()));
        yBounds[0] = Math.min(yBounds[0], box.minY() - Beardifier.BEARD_KERNEL_RADIUS);
        yBounds[1] = Math.max(yBounds[1], box.maxY() + Beardifier.BEARD_KERNEL_RADIUS);
    }
}
