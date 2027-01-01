package com.dtteam.dynamictreesplus.model.blockstate;

import com.dtteam.dynamictrees.api.network.Connections;
import com.dtteam.dynamictrees.model.BlockStateModelWithConnectionData;
import com.dtteam.dynamictrees.model.ModelConnections;
import com.dtteam.dynamictrees.model.ModelHelper;
import com.dtteam.dynamictrees.model.blockstate.BranchBlockStateModel;
import com.dtteam.dynamictrees.model.parts.BranchModelPart;
import com.dtteam.dynamictreesplus.block.CactusBranchBlock;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Puts a cactus branch together from the pieces in {@link CactusBranchGeometry}, by the radius of the branch and of
 * the branches it connects to.
 */
public class CactusBranchBlockStateModel implements DynamicBlockStateModel, BlockStateModelWithConnectionData {

    private static final int SMALLEST_RADIUS = CactusBranchGeometry.RADII[0];

    private final CactusBranchGeometry geometry;
    private final Material.Baked bark;
    private final @BakedQuad.MaterialFlags int materialFlags;
    private final Map<Shape, BranchModelPart> parts = new ConcurrentHashMap<>();

    public CactusBranchBlockStateModel(CactusBranchGeometry geometry, Material.Baked bark) {
        this.geometry = geometry;
        this.bark = bark;
        int flags = 0;
        for (Direction dir : Direction.values()) {
            for (BakedQuad quad : geometry.cores[0][0].getQuads(dir)) flags |= quad.materialInfo().flags();
            for (BakedQuad quad : geometry.rings[0].getQuads(dir)) flags |= quad.materialInfo().flags();
        }
        this.materialFlags = flags;
    }

    /**
     * Everything the look of a cactus branch depends on. The radii are in the order of the directions, DUNSWE.
     */
    private record Shape(int radius, boolean horizontalOrigin, @Nullable Direction ringOnly, List<Integer> connections) {

        private static Shape of(BlockState state, Connections data) {
            return new Shape(
                    state.getBlock() instanceof CactusBranchBlock branch ? branch.getRadius(state) : 0,
                    state.hasProperty(CactusBranchBlock.ORIGIN) && state.getValue(CactusBranchBlock.ORIGIN).getAxis().isHorizontal(),
                    data instanceof ModelConnections modelConnections ? modelConnections.getRingOnly() : null,
                    Arrays.stream(data.getAllRadii()).boxed().toList()
            );
        }
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return getPart(state, ModelHelper.getModelConnections(level, pos, state));
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        collectParts(state, parts, ModelHelper.getModelConnections(level, pos, state));
    }

    @Override
    public void collectParts(BlockState state, List<BlockStateModelPart> parts, Connections connectionsData) {
        parts.add(getPart(state, connectionsData));
    }

    private BranchModelPart getPart(BlockState state, Connections connectionsData) {
        return parts.computeIfAbsent(Shape.of(state, connectionsData), this::buildPart);
    }

    private BranchModelPart buildPart(Shape shape) {
        QuadCollection.Builder quads = new QuadCollection.Builder();
        if (shape.radius() > 0) {
            addQuads(quads, shape);
        }
        return new BranchModelPart(quads.build(), true, bark);
    }

    private void addQuads(QuadCollection.Builder quads, Shape shape) {
        final int coreRadius = shape.radius();
        final int coreIndex = CactusBranchGeometry.getRadiusIndex(coreRadius);
        final int[] connections = shape.connections().stream().mapToInt(Integer::intValue).toArray();
        final int numConnections = BranchBlockStateModel.countConnections(connections);

        if (numConnections == 0 && shape.ringOnly() != null) {
            addAll(quads, geometry.rings[coreIndex].getQuads(shape.ringOnly()));
            return;
        }

        // The tip of an arm that has just grown sideways gets a stub that points up.
        final boolean extraUpSleeve = coreRadius == SMALLEST_RADIUS && numConnections == 1 && shape.horizontalOrigin();
        if (extraUpSleeve) {
            connections[Direction.UP.get3DDataValue()] = SMALLEST_RADIUS;
        }

        // The source direction is the biggest connection from one of the 6 directions
        Direction sourceDir = BranchBlockStateModel.get3DSourceDir(coreRadius, connections);
        if (sourceDir == null) {
            sourceDir = Direction.DOWN;
        }
        final int coreDir = sourceDir.get3DDataValue() >> 1; // DUNSWE to the axes Y, Z, X

        // This is for drawing the rings on a terminating branch
        final Direction coreRingDir = (numConnections == 1) ? sourceDir.getOpposite() : null;

        for (Direction face : Direction.values()) {
            // Get quads for core model
            if (coreRadius != connections[face.get3DDataValue()]) {
                addAll(quads, (coreRingDir == face ? geometry.rings[coreIndex] : geometry.cores[coreDir][coreIndex]).getQuads(face));
            }

            // Get quads for core spikes
            if (coreRadius > connections[face.get3DDataValue()]) {
                for (BakedQuad quad : geometry.coreSpikes[coreIndex].getQuads(face)) {
                    if (coreRadius > connections[quad.direction().get3DDataValue()]) {
                        quads.addUnculledFace(quad);
                    }
                }
            }

            // Get quads for sleeves models
            for (Direction connDir : Direction.values()) {
                final int idx = connDir.get3DDataValue();
                final int connRadius = connections[idx];
                // Leave out the end of the sleeve, except below and on the stub.
                if (connRadius >= SMALLEST_RADIUS && ((connDir == Direction.UP && connRadius == SMALLEST_RADIUS && extraUpSleeve) || face != connDir || connDir == Direction.DOWN)) {
                    addAll(quads, geometry.sleeves[idx][CactusBranchGeometry.getRadiusIndex(connRadius)].getQuads(face));
                }
            }
        }

        if (extraUpSleeve) {
            addAll(quads, geometry.sleeveTopSpikes.getQuads(Direction.UP));
        }
    }

    private static void addAll(QuadCollection.Builder builder, List<BakedQuad> quads) {
        quads.forEach(builder::addUnculledFace);
    }

    @Override
    public Material.Baked particleMaterial() {
        return bark;
    }

    @Override
    public @BakedQuad.MaterialFlags int materialFlags() {
        return materialFlags;
    }

}
