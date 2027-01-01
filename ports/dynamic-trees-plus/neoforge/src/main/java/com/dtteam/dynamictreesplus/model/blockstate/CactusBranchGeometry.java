package com.dtteam.dynamictreesplus.model.blockstate;

import com.dtteam.dynamictrees.model.ModelHelper;
import com.google.common.collect.Maps;
import com.mojang.math.Quadrant;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.CuboidModelElement;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Bakes the pieces a cactus branch is put together from: a core, a sleeve for every side and the spikes that stick out
 * of the edges. The shapes are the ones the baked model of older versions made.
 */
public class CactusBranchGeometry {

    private static final float SPIKE_OFFSET_1 = 0.0001f;
    private static final float SPIKE_OFFSET_2 = 0.0002f;

    /** The radii a cactus branch can have. */
    public static final int[] RADII = {4, 5, 7};

    public final QuadsByFace[][] sleeves = new QuadsByFace[6][3];
    public final QuadsByFace[][] cores = new QuadsByFace[3][3]; // 3 cores for 3 axis with the bark texture on all 6 sides rotated appropriately.
    public final QuadsByFace[] rings = new QuadsByFace[3]; // 3 cores with the ring textures on all 6 sides
    public final QuadsByFace[] coreSpikes = new QuadsByFace[3]; // 3 cores with only the spikey edges
    public final QuadsByFace sleeveTopSpikes;

    private final ModelBaker baker;

    public CactusBranchGeometry(ModelBaker baker, Material.Baked bark, Material.Baked ringsMaterial) {
        this.baker = baker;
        for (int i = 0; i < 3; i++) {
            int radius = RADII[i];

            for (Direction dir : Direction.values()) {
                sleeves[dir.get3DDataValue()][i] = bakeSleeve(radius, dir, bark, ringsMaterial);
            }

            cores[0][i] = bakeCore(radius, Axis.Y, bark); //DOWN<->UP
            cores[1][i] = bakeCore(radius, Axis.Z, bark); //NORTH<->SOUTH
            cores[2][i] = bakeCore(radius, Axis.X, bark); //WEST<->EAST

            rings[i] = bakeCore(radius, Axis.Y, ringsMaterial);
            coreSpikes[i] = bakeCoreSpikes(radius, bark);
        }
        sleeveTopSpikes = bakeTopSleeveSpikes(bark);
    }

    /** Quads in the group of the side they belong to. This is not the side they are culled on: a cactus is never culled. */
    public static class QuadsByFace {
        private final Map<Direction, List<BakedQuad>> quads = new EnumMap<>(Direction.class);

        private void addCulledFace(Direction face, BakedQuad quad) {
            quads.computeIfAbsent(face, ignored -> new ArrayList<>()).add(quad);
        }

        public List<BakedQuad> getQuads(Direction face) {
            return quads.getOrDefault(face, List.of());
        }
    }

    /** The positions are in blocks, the texture coordinates go from 0 to 1 over the sprite. */
    private static BakedQuad createQuad(Vector3f v1, float v1u, float v1v, Vector3f v2, float v2u, float v2v, Vector3f v3, float v3u, float v3v, Vector3f v4, float v4u, float v4v, Material.Baked material) {
        Vector3f normal = new Vector3f(v3).sub(v2).cross(new Vector3f(v1).sub(v2)).normalize();
        Direction face = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        TextureAtlasSprite sprite = material.sprite();
        BakedQuad.MaterialInfo info = BakedQuad.MaterialInfo.of(material, sprite.contents().computeTransparency(0, 0, 1, 1), -1, null, 0, true);
        return new BakedQuad(v1, v2, v3, v4,
                UVPair.pack(sprite.getU(v1u), sprite.getV(v1v)),
                UVPair.pack(sprite.getU(v2u), sprite.getV(v2v)),
                UVPair.pack(sprite.getU(v3u), sprite.getV(v3v)),
                UVPair.pack(sprite.getU(v4u), sprite.getV(v4v)),
                face, info);
    }

    private QuadsByFace bakeSleeve(int radius, Direction dir, Material.Baked bark, Material.Baked top) {
        // Work in double units(*2)
        int dradius = radius * 2;
        int halfSize = (16 - dradius) / 2;
        int halfSizeX = dir.getStepX() != 0 ? halfSize : dradius;
        int halfSizeY = dir.getStepY() != 0 ? halfSize : dradius;
        int halfSizeZ = dir.getStepZ() != 0 ? halfSize : dradius;
        int move = 16 - halfSize;
        int centerX = 16 + (dir.getStepX() * move);
        int centerY = 16 + (dir.getStepY() * move);
        int centerZ = 16 + (dir.getStepZ() * move);

        Vector3f posFrom = new Vector3f((centerX - halfSizeX) / 2f, (centerY - halfSizeY) / 2f, (centerZ - halfSizeZ) / 2f);
        Vector3f posTo = new Vector3f((centerX + halfSizeX) / 2f, (centerY + halfSizeY) / 2f, (centerZ + halfSizeZ) / 2f);

        boolean negative = dir.getAxisDirection() == AxisDirection.NEGATIVE;
        if (dir.getAxis() == Axis.Z) { // North/South
            negative = !negative;
        }

        Map<Direction, CuboidFace> mapFacesIn = Maps.newEnumMap(Direction.class);

        for (Direction face : Direction.values()) {
            if (dir.getOpposite() != face) { // Discard side of sleeve that faces core
                CuboidFace.UVs uvface = null;
                if (dir == face) { // Side of sleeve that faces away from core
                    if (radius == 4 || (radius == 5 && dir == Direction.DOWN)) {
                        uvface = new CuboidFace.UVs(8 - radius, 8 - radius, 8 + radius, 8 + radius);
                    }
                } else { // UV for Bark texture
                    uvface = new CuboidFace.UVs(8 - radius, negative ? 16 - halfSize : 0, 8 + radius, negative ? 16 : halfSize);
                }
                if (uvface != null) {
                    Quadrant rotation = dir == face ? Quadrant.R0 : getFaceQuadrant(dir.getAxis(), face);
                    mapFacesIn.put(face, new CuboidFace(null, -1, "", uvface, rotation));
                }
            }
        }

        CuboidModelElement part = new CuboidModelElement(posFrom, posTo, mapFacesIn);
        QuadsByFace builder = new QuadsByFace();

        for (Map.Entry<Direction, CuboidFace> e : part.faces().entrySet()) {
            Direction face = e.getKey();
            builder.addCulledFace(face, ModelHelper.makeBakedQuad(this.baker, part, e.getValue(), (dir == face) ? top : bark, face));
        }
        float minV = (negative ? 16 - halfSize : 0) / 16f;
        float maxV = (negative ? 16 : halfSize) / 16f;
        switch (dir.getAxis()) {
            case X:

                builder.addCulledFace(Direction.NORTH, createQuad(
                        v(posTo.x() / 16f, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 16/ 16f, minV,
                        v(posTo.x() / 16f, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 14/ 16f, minV,
                        v(posFrom.x() / 16f, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 14/ 16f, maxV,
                        v(posFrom.x() / 16f, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 16/ 16f, maxV, bark));
                builder.addCulledFace(Direction.NORTH, createQuad(
                        v(posTo.x() / 16f, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 2/ 16f, minV,
                        v(posTo.x() / 16f, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 0, minV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 0, maxV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 2/ 16f, maxV, bark));
                builder.addCulledFace(Direction.SOUTH, createQuad(
                        v(posFrom.x() / 16f, posTo.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 16/ 16f, maxV,
                        v(posFrom.x() / 16f, posTo.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 14/ 16f, maxV,
                        v(posTo.x() / 16f, posTo.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 14/ 16f, minV,
                        v(posTo.x() / 16f, posTo.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 16/ 16f, minV, bark));
                builder.addCulledFace(Direction.SOUTH, createQuad(
                        v(posFrom.x() / 16f, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 2/ 16f, maxV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 0, maxV,
                        v(posTo.x() / 16f, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 0, minV,
                        v(posTo.x() / 16f, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 2/ 16f, minV, bark));

                builder.addCulledFace(Direction.DOWN, createQuad(
                        v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                        v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV, bark));
                builder.addCulledFace(Direction.DOWN, createQuad(
                        v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, minV,
                        v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV,
                        v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, maxV, bark));
                builder.addCulledFace(Direction.UP, createQuad(
                        v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                        v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                        v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                        v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, minV, bark));
                builder.addCulledFace(Direction.UP, createQuad(
                        v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 2/ 16f, maxV,
                        v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 0, maxV,
                        v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 0, minV,
                        v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 2/ 16f, minV, bark));

                break;
            case Y:

                builder.addCulledFace(Direction.WEST, createQuad(
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV, bark));
                builder.addCulledFace(Direction.WEST, createQuad(
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, maxV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV, bark));
                builder.addCulledFace(Direction.EAST, createQuad(
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, minV, bark));
                builder.addCulledFace(Direction.EAST, createQuad(
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, minV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV, bark));

                builder.addCulledFace(Direction.NORTH, createQuad(
                        v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 16/ 16f, maxV,
                        v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 14/ 16f, maxV,
                        v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 14/ 16f, minV,
                        v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 16/ 16f, minV, bark));
                builder.addCulledFace(Direction.NORTH, createQuad(
                        v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 2/ 16f, maxV,
                        v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 0, maxV,
                        v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 0, minV,
                        v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 2/ 16f, minV, bark));
                builder.addCulledFace(Direction.SOUTH, createQuad(
                        v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 16/ 16f, minV,
                        v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 14/ 16f, minV,
                        v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 14/ 16f, maxV,
                        v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 16/ 16f, maxV, bark));
                builder.addCulledFace(Direction.SOUTH, createQuad(
                        v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 2/ 16f, minV,
                        v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 0, minV,
                        v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 0, maxV,
                        v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 2/ 16f, maxV, bark));


                break;
            case Z:

                builder.addCulledFace(Direction.WEST, createQuad(
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV, bark));
                builder.addCulledFace(Direction.WEST, createQuad(
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f), 2/ 16f, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f), 0, minV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f), 0, maxV,
                        v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f), 2/ 16f, maxV, bark));
                builder.addCulledFace(Direction.EAST, createQuad(
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV, bark));
                builder.addCulledFace(Direction.EAST, createQuad(
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f), 2/ 16f, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f), 0, maxV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f), 0, minV,
                        v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f), 2/ 16f, minV, bark));

                builder.addCulledFace(Direction.DOWN, createQuad(
                        v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 16/ 16f, maxV,
                        v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 14/ 16f, maxV,
                        v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 14/ 16f, minV,
                        v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 16/ 16f, minV, bark));
                builder.addCulledFace(Direction.DOWN, createQuad(
                        v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 2/ 16f, maxV,
                        v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 0, maxV,
                        v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 0, minV,
                        v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 2/ 16f, minV, bark));
                builder.addCulledFace(Direction.UP, createQuad(
                        v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 16/ 16f, minV,
                        v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 14/ 16f, minV,
                        v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 14/ 16f, maxV,
                        v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 16/ 16f, maxV, bark));
                builder.addCulledFace(Direction.UP, createQuad(
                        v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 2/ 16f, minV,
                        v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 0, minV,
                        v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 0, maxV,
                        v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 2/ 16f, maxV, bark));

                break;
        }

        return builder;
    }

    private QuadsByFace bakeCore(int radius, Axis axis, Material.Baked icon) {

        Vector3f posFrom = new Vector3f(8 - radius, 8 - radius, 8 - radius);
        Vector3f posTo = new Vector3f(8 + radius, 8 + radius, 8 + radius);

        Map<Direction, CuboidFace> mapFacesIn = Maps.newEnumMap(Direction.class);

        for (Direction face : Direction.values()) {
            CuboidFace.UVs uvface = new CuboidFace.UVs(8 - radius, 8 - radius, 8 + radius, 8 + radius);
            mapFacesIn.put(face, new CuboidFace(null, -1, "", uvface, getFaceQuadrant(axis, face)));
        }

        CuboidModelElement part = new CuboidModelElement(posFrom, posTo, mapFacesIn);
        QuadsByFace builder = new QuadsByFace();

        for (Map.Entry<Direction, CuboidFace> e : part.faces().entrySet()) {
            Direction face = e.getKey();
            builder.addCulledFace(face, ModelHelper.makeBakedQuad(this.baker, part, e.getValue(), icon, face));
        }

        return builder;
    }

    private QuadsByFace bakeCoreSpikes(int radius, Material.Baked bark) {
        float minV = (8 - radius) / 16f;
        float maxV = (8 + radius) / 16f;

        Vector3f posFrom = new Vector3f(8 - radius, 8 - radius, 8 - radius);
        Vector3f posTo = new Vector3f(8 + radius, 8 + radius, 8 + radius);

        QuadsByFace builder = new QuadsByFace();

        // X
        builder.addCulledFace(Direction.UP, createQuad(
                v(posTo.x() / 16f, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 16/ 16f, minV,
                v(posTo.x() / 16f, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 14/ 16f, minV,
                v(posFrom.x() / 16f, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 14/ 16f, maxV,
                v(posFrom.x() / 16f, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.DOWN, createQuad(
                v(posTo.x() / 16f, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 2/ 16f, minV,
                v(posTo.x() / 16f, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 0, minV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 0, maxV,
                v(posFrom.x() / 16f, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f - SPIKE_OFFSET_2), 2/ 16f, maxV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom.x() / 16f, posTo.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 16/ 16f, maxV,
                v(posFrom.x() / 16f, posTo.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 14/ 16f, maxV,
                v(posTo.x() / 16f, posTo.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 14/ 16f, minV,
                v(posTo.x() / 16f, posTo.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.DOWN, createQuad(
                v(posFrom.x() / 16f, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 2/ 16f, maxV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 0, maxV,
                v(posTo.x() / 16f, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 0, minV,
                v(posTo.x() / 16f, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f + SPIKE_OFFSET_2), 2/ 16f, minV, bark));

        builder.addCulledFace(Direction.SOUTH, createQuad(
                v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV, bark));
        builder.addCulledFace(Direction.NORTH, createQuad(
                v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, minV,
                v(posTo.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV,
                v(posFrom.x() / 16f, posFrom.y() / 16f - SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, maxV, bark));
        builder.addCulledFace(Direction.SOUTH, createQuad(
                v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posTo.z() / 16f - 0.0625f), 14/ 16f, minV, bark));
        builder.addCulledFace(Direction.NORTH, createQuad(
                v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, maxV,
                v(posFrom.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV,
                v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV,
                v(posTo.x() / 16f, posTo.y() / 16f + SPIKE_OFFSET_2, posFrom.z() / 16f - 0.0625f), 0, minV, bark));

        // Y
        builder.addCulledFace(Direction.SOUTH, createQuad(
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.NORTH, createQuad(
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, maxV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV, bark));
        builder.addCulledFace(Direction.SOUTH, createQuad(
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f - 0.0625f), 14/ 16f, minV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posTo.z() / 16f + 0.0625f), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.NORTH, createQuad(
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posFrom.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f - 0.0625f), 0, minV,
                v(posTo.x() / 16f + SPIKE_OFFSET_1, posTo.y() / 16f, posFrom.z() / 16f + 0.0625f), 2/ 16f, minV, bark));

        builder.addCulledFace(Direction.EAST, createQuad(
                v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 16/ 16f, maxV,
                v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 14/ 16f, maxV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 14/ 16f, minV,
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.WEST, createQuad(
                v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 2/ 16f, maxV,
                v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 0, maxV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 0, minV,
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f, posFrom.z() / 16f - SPIKE_OFFSET_1), 2/ 16f, minV, bark));
        builder.addCulledFace(Direction.EAST, createQuad(
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 16/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 14/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 14/ 16f, maxV,
                v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.WEST, createQuad(
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 2/ 16f, minV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 0, minV,
                v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 0, maxV,
                v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f, posTo.z() / 16f + SPIKE_OFFSET_1), 2/ 16f, maxV, bark));

        // Z
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.DOWN, createQuad(
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f), 2/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f), 0, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f), 0, maxV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f), 2/ 16f, maxV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.DOWN, createQuad(
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posTo.z() / 16f), 2/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posTo.z() / 16f), 0, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f - 0.0625f, posFrom.z() / 16f), 0, minV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posFrom.y() / 16f + 0.0625f, posFrom.z() / 16f), 2/ 16f, minV, bark));

        builder.addCulledFace(Direction.EAST, createQuad(
                v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 16/ 16f, maxV,
                v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 14/ 16f, maxV,
                v(posTo.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 14/ 16f, minV,
                v(posTo.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.WEST, createQuad(
                v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 2/ 16f, maxV,
                v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posTo.z() / 16f), 0, maxV,
                v(posFrom.x() / 16f - 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 0, minV,
                v(posFrom.x() / 16f + 0.0625f, posFrom.y() / 16f - SPIKE_OFFSET_1, posFrom.z() / 16f), 2/ 16f, minV, bark));
        builder.addCulledFace(Direction.EAST, createQuad(
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 16/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 14/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 14/ 16f, maxV,
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.WEST, createQuad(
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 2/ 16f, minV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 0, minV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 0, maxV,
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 2/ 16f, maxV, bark));


        return builder;
    }

    private QuadsByFace bakeTopSleeveSpikes(Material.Baked bark) {
        float minV = 4/ 16f;
        float maxV = 12/ 16f;

        Vector3f posFrom = new Vector3f(4, 16, 4);
        Vector3f posTo = new Vector3f(12, 16, 12);

        QuadsByFace builder = new QuadsByFace();


        builder.addCulledFace(Direction.UP, createQuad(
                v(posTo, posTo, posFrom, 0, +0.0625f, -SPIKE_OFFSET_2), 16/ 16f, minV,
                v(posTo, posTo, posFrom, 0, -0.0625f, -SPIKE_OFFSET_2), 14/ 16f, minV,
                v(posFrom, posTo, posFrom, 0, -0.0625f, -SPIKE_OFFSET_2), 14/ 16f, maxV,
                v(posFrom, posTo, posFrom, 0, +0.0625f, -SPIKE_OFFSET_2), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom, posTo, posTo, 0, +0.0625f, +SPIKE_OFFSET_2), 16/ 16f, maxV,
                v(posFrom, posTo, posTo, 0, -0.0625f, +SPIKE_OFFSET_2), 14/ 16f, maxV,
                v(posTo, posTo, posTo, 0, -0.0625f, +SPIKE_OFFSET_2), 14/ 16f, minV,
                v(posTo, posTo, posTo, 0, +0.0625f, +SPIKE_OFFSET_2), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom, posTo, posTo, 0, +SPIKE_OFFSET_2, -0.0625f), 14/ 16f, maxV,
                v(posFrom, posTo, posTo, 0, +SPIKE_OFFSET_2, +0.0625f), 16/ 16f, maxV,
                v(posTo, posTo, posTo, 0, +SPIKE_OFFSET_2, +0.0625f), 16/ 16f, minV,
                v(posTo, posTo, posTo, 0, +SPIKE_OFFSET_2, -0.0625f), 14/ 16f, minV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom, posTo, posFrom, 0, +SPIKE_OFFSET_2, -0.0625f), 0, maxV,
                v(posFrom, posTo, posFrom, 0, +SPIKE_OFFSET_2, +0.0625f), 2/ 16f, maxV,
                v(posTo, posTo, posFrom, 0, +SPIKE_OFFSET_2, +0.0625f), 2/ 16f, minV,
                v(posTo, posTo, posFrom, 0, +SPIKE_OFFSET_2, -0.0625f), 0, minV, bark));

        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                v(posFrom.x() / 16f - SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posTo.z() / 16f), 16/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posTo.z() / 16f), 14/ 16f, maxV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f - 0.0625f, posFrom.z() / 16f), 14/ 16f, minV,
                v(posTo.x() / 16f + SPIKE_OFFSET_2, posTo.y() / 16f + 0.0625f, posFrom.z() / 16f), 16/ 16f, minV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 16/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 14/ 16f, minV,
                v(posTo.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 14/ 16f, maxV,
                v(posTo.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 16/ 16f, maxV, bark));
        builder.addCulledFace(Direction.UP, createQuad(
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 2/ 16f, minV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posFrom.z() / 16f), 0, minV,
                v(posFrom.x() / 16f - 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 0, maxV,
                v(posFrom.x() / 16f + 0.0625f, posTo.y() / 16f + SPIKE_OFFSET_1, posTo.z() / 16f), 2/ 16f, maxV, bark));


        return builder;
    }

    /**
     * A Hack to determine the UV face angle for a block column on a certain axis. Not the one in {@link ModelHelper},
     * which turns the north side of a z-axis core the other way.
     */
    private static Quadrant getFaceQuadrant(Axis axis, Direction face) {
        if (axis == Axis.Y) { //UP / DOWN
            return Quadrant.R0;
        } else if (axis == Axis.Z) {//NORTH / SOUTH
            return switch (face) {
                case UP -> Quadrant.R0;
                case WEST -> Quadrant.R270;
                case DOWN -> Quadrant.R180;
                default -> Quadrant.R90;
            };
        } else { //EAST/WEST
            return (face == Direction.NORTH) ? Quadrant.R270 : Quadrant.R90;
        }
    }

    private static Vector3f v(Vector3f xVec, Vector3f yVec, Vector3f zVec, float xOffset, float yOffset, float zOffset) {
        return v(xVec.x() / 16f + xOffset, yVec.y() / 16f + yOffset, zVec.z() / 16f + zOffset);
    }

    private static Vector3f v(float x, float y, float z) {
        return new Vector3f(x, y, z);
    }

    public static int getRadiusIndex(int radius) {
        for (int i = 0; i < RADII.length; i++) {
            if (radius == RADII[i]) return i;
        }
        return 0;
    }

}
