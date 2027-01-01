package com.ashfall.lod.render;

import com.ashfall.lod.world.VoxelKind;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Takes the picture of a block from its six sides.
 *
 * <p>The block's real model is drawn straight from each side into 16x16 pixels on the CPU, so any vanilla or modded model
 * works without a list of special cases. Runs on the mesh threads.
 */
final class BlockBaker {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/blocks");
    private static final int T = BakedBlock.TILE;
    private static final int WHITE = 0xFFFFFFFF;
    /** Models end a little before or behind the side of their block, which hides seams. */
    private static final float SIDE_TOLERANCE = 1f / 128;

    private final BlockStateModelSet models;
    private final FluidStateModelSet fluids;
    private final BlockColors colors;
    private final BiomeTints tints;
    private final boolean fillLeaves;

    BlockBaker(BlockStateModelSet models, FluidStateModelSet fluids, BlockColors colors, BiomeTints tints, boolean fillLeaves) {
        this.models = models;
        this.fluids = fluids;
        this.colors = colors;
        this.tints = tints;
        this.fillLeaves = fillLeaves;
    }

    /** One side of the block while it is drawn. */
    private static final class Canvas {
        final int[] color = new int[T * T];
        final float[] depth = new float[T * T];
        final byte[] tint = new byte[T * T];
        boolean translucent;
        boolean shaded = true;
        int emission;

        Canvas() {
            Arrays.fill(depth, Float.MAX_VALUE);
        }
    }

    BakedBlock bake(BlockState state) {
        try {
            if (state.getBlock() instanceof LiquidBlock) {
                return bakeFluid(state);
            }
            return bakeModel(state);
        } catch (RuntimeException e) {
            LOGGER.warn("The model of {} cannot be drawn for the LOD, the block is left out", state, e);
            return BakedBlock.NOTHING;
        }
    }

    /**
     * Takes the picture of a block that reaches out to its neighbours.
     *
     * @param around by {@link BlockFaces} number: what stands there, {@code null} for something the block does not reach out to
     * @param closed by {@link BlockFaces} number: whether the neighbour covers that end completely
     */
    BakedBlock bakeJoined(BlockState state, BlockState[] around, boolean[] closed) {
        try {
            Probe probe = new Probe(state, around);
            List<BlockStateModelPart> parts = parts(state, probe);
            Canvas[] sides = canvases();
            for (BakedQuad quad : quads(parts)) {
                for (int face = 0; face < sides.length; face++) {
                    // The end of the part that reaches the neighbour belongs to the neighbour.
                    if (!closed[face] && (around[face] == null || !liesOnSide(quad, face))) {
                        draw(quad, state, probe, sides[face], face, 0, 0, false);
                    }
                }
            }
            return finish(state, parts, sides, false);
        } catch (RuntimeException e) {
            LOGGER.warn("The model of {} cannot be drawn next to {}", state, Arrays.toString(around), e);
            return null;
        }
    }

    /** Takes the picture of the part of a wide block that reaches into a block beside it. */
    BakedBlock bakeBeside(BlockState state, int x, int z) {
        try {
            Probe probe = new Probe(state);
            List<BlockStateModelPart> parts = parts(state, probe);
            Canvas[] sides = canvases();
            for (BakedQuad quad : quads(parts)) {
                for (int face = 0; face < sides.length; face++) {
                    draw(quad, state, probe, sides[face], face, x, z, true);
                }
            }
            return finish(state, parts, sides, true);
        } catch (RuntimeException e) {
            LOGGER.warn("The sides of {} cannot be drawn", state, e);
            return BakedBlock.NOTHING;
        }
    }

    /**
     * How far a block reaches out towards a neighbour.
     *
     * @param neighbour what stands at that side, air everywhere else
     * @return half the width of the part that touches the side, in blocks; 0 if nothing does
     */
    float reach(BlockState state, int face, @Nullable BlockState neighbour) {
        BlockState[] around = new BlockState[BlockFaces.COUNT];
        around[face] = neighbour;
        float reach = 0;
        try {
            int normal = BlockFaces.axisNormal(face);
            float side = BlockFaces.positive(face) ? 1f : 0f;
            for (BakedQuad quad : quads(parts(state, new Probe(state, around)))) {
                for (int i = 0; i < 4; i++) {
                    Vector3fc p = quad.position(i);
                    if (Math.abs(p.get(normal) - side) < SIDE_TOLERANCE) {
                        reach = Math.max(reach, Math.max(Math.abs(p.get(BlockFaces.axisA(face)) - 0.5f), Math.abs(p.get(BlockFaces.axisB(face)) - 0.5f)));
                    }
                }
            }
        } catch (RuntimeException e) {
            LOGGER.debug("The model of {} cannot be read next to {}", state, neighbour, e);
            return 0;
        }
        return reach;
    }

    private boolean joins(BlockState state) {
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            if (reach(state, face, null) == 0 && reach(state, face, state) > 0) {
                return true;
            }
        }
        return false;
    }

    /** @return whether a model is wider than its block, by more than the little that hides seams */
    private static boolean isWide(List<BlockStateModelPart> parts) {
        for (BakedQuad quad : quads(parts)) {
            for (int i = 0; i < 4; i++) {
                Vector3fc p = quad.position(i);
                if (Math.abs(p.x() - 0.5f) > 0.5f + 1f / 32 || Math.abs(p.z() - 0.5f) > 0.5f + 1f / 32) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean liesOnSide(BakedQuad quad, int face) {
        int normal = BlockFaces.axisNormal(face);
        float side = BlockFaces.positive(face) ? 1f : 0f;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(quad.position(i).get(normal) - side) >= SIDE_TOLERANCE) {
                return false;
            }
        }
        return true;
    }

    private List<BlockStateModelPart> parts(BlockState state, Probe probe) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        models.get(state).collectParts(probe, BlockPos.ZERO, state, RandomSource.create(42L), parts);
        return parts;
    }

    private static List<BakedQuad> quads(List<BlockStateModelPart> parts) {
        List<BakedQuad> quads = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            for (Direction direction : Direction.values()) {
                quads.addAll(part.getQuads(direction));
            }
            quads.addAll(part.getQuads(null));
        }
        return quads;
    }

    private static Canvas[] canvases() {
        Canvas[] sides = new Canvas[BlockFaces.COUNT];
        for (int face = 0; face < sides.length; face++) {
            sides[face] = new Canvas();
        }
        return sides;
    }

    private BakedBlock bakeModel(BlockState state) {
        Probe probe = new Probe(state);
        List<BlockStateModelPart> parts = parts(state, probe);
        Canvas[] sides = canvases();
        boolean drewAnything = false;
        for (BakedQuad quad : quads(parts)) {
            drewAnything = true;
            for (int face = 0; face < sides.length; face++) {
                draw(quad, state, probe, sides[face], face, 0, 0, false);
            }
        }
        boolean decoration = VoxelKind.of(state) == VoxelKind.DECORATION;
        if (!drewAnything) {
            // Chests, beds, signs and the like are drawn by code instead of a model: a box in their particle texture.
            if (decoration) {
                return BakedBlock.NOTHING;
            }
            drawBox(state, models.get(state).particleMaterial(probe, BlockPos.ZERO, state).sprite(), sides);
        }
        BakedBlock block = finish(state, parts, sides, false);
        boolean wide = block.occludes() && isWide(parts);
        boolean joins = !block.occludes() && drewAnything && !decoration && joins(state);
        return joins || wide ? new BakedBlock(block.faces(), block.occludes(), block.mergesSelf(), 0, block.darkens(), block.darkened(), joins, wide) : block;
    }

    private BakedBlock finish(BlockState state, List<BlockStateModelPart> parts, Canvas[] sides, boolean mergesSelf) {
        boolean decoration = VoxelKind.of(state) == VoxelKind.DECORATION;
        boolean leaves = state.getBlock() instanceof LeavesBlock;
        BakedBlock.Face[] faces = new BakedBlock.Face[BlockFaces.COUNT];
        boolean cube = true;
        boolean seeThrough = false;
        for (int face = 0; face < faces.length; face++) {
            faces[face] = finish(sides[face], decoration, leaves && fillLeaves);
            cube &= faces[face] != null && faces[face].layer() == BlockFaces.LAYER_OPAQUE && faces[face].inset() == 0;
            seeThrough |= faces[face] != null && faces[face].layer() == BlockFaces.LAYER_TRANSLUCENT;
        }
        return new BakedBlock(faces, cube, mergesSelf || seeThrough || leaves || state.skipRendering(state, Direction.UP), 0,
                state.getShadeBrightness(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 1f, !parts.isEmpty() && isDarkened(parts.getFirst(), state), false, false);
    }

    private static boolean isDarkened(BlockStateModelPart part, BlockState state) {
        return switch (part.ambientOcclusion()) {
            case TRUE -> true;
            case FALSE -> false;
            case DEFAULT -> state.getLightEmission(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) == 0;
        };
    }

    private BakedBlock bakeFluid(BlockState state) {
        FluidState fluid = state.getFluidState();
        FluidModel model = fluids.get(fluid);
        Probe probe = new Probe(state);
        int color = WHITE;
        if (model.fluidTintSource() != null) {
            color = model.fluidTintSource().colorInWorld(fluid, state, probe, BlockPos.ZERO);
        }
        int tint = tints.slot(probe.takeResolver());
        float height = Math.min(1f, fluid.getOwnHeight());
        boolean translucent = model.layer() == ChunkSectionLayer.TRANSLUCENT;
        BakedBlock.Face[] faces = new BakedBlock.Face[BlockFaces.COUNT];
        for (int face = 0; face < faces.length; face++) {
            boolean side = face > BlockFaces.DOWN;
            Texels texels = new Texels((side ? model.flowingMaterial() : model.stillMaterial()).sprite());
            int[] pixels = new int[T * T];
            for (int b = 0; b < T; b++) {
                for (int a = 0; a < T; a++) {
                    // The flowing texture is twice as large as a block and runs downwards.
                    int pixel = side ? texels.sample((a + 0.5f) / T / 2f, (T - b - 0.5f) / T / 2f) : texels.sample((a + 0.5f) / T, (b + 0.5f) / T);
                    pixel = multiply(pixel, color | 0xFF000000);
                    if (!translucent) {
                        pixel = pixel & 0xFFFFFF | (tint != 0 ? 0xFF000000 : 0);
                    }
                    pixels[b * T + a] = pixel;
                }
            }
            int inset = face == BlockFaces.UP ? Math.round((1f - height) * 64f) : 0;
            faces[face] = new BakedBlock.Face(pixels, inset, translucent ? BlockFaces.LAYER_TRANSLUCENT : BlockFaces.LAYER_OPAQUE,
                    tint, true, 0);
        }
        return new BakedBlock(faces, false, true, 1 + BuiltInRegistries.FLUID.getId(sourceOf(fluid)), false, false, false, false);
    }

    private static net.minecraft.world.level.material.Fluid sourceOf(FluidState fluid) {
        return fluid.getType() instanceof net.minecraft.world.level.material.FlowingFluid flowing ? flowing.getSource().getType() : fluid.getType();
    }

    /**
     * Draws a quad onto one side if it can be seen from there.
     *
     * @param x      how many blocks the picture is taken beside the block the quad belongs to, the same for {@code z}
     * @param inside leaves out what is in front of or behind the block of the picture
     */
    private void draw(BakedQuad quad, BlockState state, Probe probe, Canvas canvas, int face, int x, int z, boolean inside) {
        Vector3fc p0 = quad.position0();
        Vector3f normal = new Vector3f(quad.position1()).sub(p0).cross(new Vector3f(quad.position2()).sub(p0));
        if (normal.lengthSquared() < 1.0E-10f) {
            normal.set(quad.position2()).sub(p0).cross(new Vector3f(quad.position3()).sub(p0));
        }
        if (normal.lengthSquared() < 1.0E-10f) {
            return;
        }
        normal.normalize();
        float facing = normal.get(BlockFaces.axisNormal(face)) * (BlockFaces.positive(face) ? 1f : -1f);
        if (facing < 0.05f) {
            return;
        }
        BakedQuad.MaterialInfo material = quad.materialInfo();
        TextureAtlasSprite sprite = material.sprite();
        Texels texels = new Texels(sprite);
        int constant = WHITE;
        int tint = 0;
        if (material.isTinted()) {
            BlockTintSource source = colors.getTintSource(state, material.tintIndex());
            if (source != null) {
                constant = source.colorInWorld(state, probe, BlockPos.ZERO) | 0xFF000000;
                tint = tints.slot(probe.takeResolver());
            }
        }
        boolean translucent = material.layer() == ChunkSectionLayer.TRANSLUCENT;
        boolean solid = material.layer() == ChunkSectionLayer.SOLID;
        float[] a = new float[4];
        float[] b = new float[4];
        float[] d = new float[4];
        float[] u = new float[4];
        float[] v = new float[4];
        float[] away = {x, 0, z};
        float spanU = sprite.getU1() - sprite.getU0();
        float spanV = sprite.getV1() - sprite.getV0();
        for (int i = 0; i < 4; i++) {
            Vector3fc p = quad.position(i);
            a[i] = (p.get(BlockFaces.axisA(face)) - away[BlockFaces.axisA(face)]) * T;
            b[i] = (p.get(BlockFaces.axisB(face)) - away[BlockFaces.axisB(face)]) * T;
            float along = p.get(BlockFaces.axisNormal(face)) - away[BlockFaces.axisNormal(face)];
            d[i] = BlockFaces.positive(face) ? 1f - along : along;
            u[i] = (UVPair.unpackU(quad.packedUV(i)) - sprite.getU0()) / spanU;
            v[i] = (UVPair.unpackV(quad.packedUV(i)) - sprite.getV0()) / spanV;
        }
        boolean drew = false;
        for (int half = 0; half < 2; half++) {
            int i1 = half + 1;
            int i2 = half + 2;
            float area = (a[i1] - a[0]) * (b[i2] - b[0]) - (a[i2] - a[0]) * (b[i1] - b[0]);
            if (Math.abs(area) < 1.0E-4f) {
                continue;
            }
            int minA = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(a[i1], a[i2]))));
            int maxA = Math.min(T - 1, (int) Math.ceil(Math.max(a[0], Math.max(a[i1], a[i2]))));
            int minB = Math.max(0, (int) Math.floor(Math.min(b[0], Math.min(b[i1], b[i2]))));
            int maxB = Math.min(T - 1, (int) Math.ceil(Math.max(b[0], Math.max(b[i1], b[i2]))));
            for (int py = minB; py <= maxB; py++) {
                for (int px = minA; px <= maxA; px++) {
                    float ca = px + 0.5f;
                    float cb = py + 0.5f;
                    float w1 = ((ca - a[0]) * (b[i2] - b[0]) - (a[i2] - a[0]) * (cb - b[0])) / area;
                    float w2 = ((a[i1] - a[0]) * (cb - b[0]) - (ca - a[0]) * (b[i1] - b[0])) / area;
                    float w0 = 1f - w1 - w2;
                    if (w0 < -1.0E-4f || w1 < -1.0E-4f || w2 < -1.0E-4f) {
                        continue;
                    }
                    int texel = texels.sample(w0 * u[0] + w1 * u[i1] + w2 * u[i2], w0 * v[0] + w1 * v[i1] + w2 * v[i2]);
                    if (solid) {
                        texel |= 0xFF000000;
                    } else if (!translucent && (texel >>> 24) < 26) {
                        continue;
                    } else if (translucent && texel >>> 24 == 0) {
                        continue;
                    }
                    int index = py * T + px;
                    float depth = w0 * d[0] + w1 * d[i1] + w2 * d[i2];
                    if (inside && (depth < -SIDE_TOLERANCE || depth > 1 + SIDE_TOLERANCE)) {
                        continue;
                    }
                    depth = Math.max(0f, depth);
                    if (depth > canvas.depth[index] + 1.0E-4f) {
                        continue;
                    }
                    texel = multiply(texel, constant);
                    if (translucent) {
                        canvas.translucent = true;
                        texel = canvas.depth[index] == Float.MAX_VALUE ? texel : blend(texel, canvas.color[index]);
                    } else {
                        texel |= 0xFF000000;
                    }
                    canvas.color[index] = texel;
                    canvas.depth[index] = depth;
                    canvas.tint[index] = (byte) tint;
                    drew = true;
                }
            }
        }
        if (drew) {
            canvas.emission = Math.max(canvas.emission, material.lightEmission());
            canvas.shaded &= material.shadeDirectionOverride() != Direction.UP || face == BlockFaces.UP;
        }
    }

    private static void drawBox(BlockState state, TextureAtlasSprite sprite, Canvas[] sides) {
        if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            return;
        }
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            return;
        }
        AABB box = shape.bounds();
        double[] min = {box.minX, box.minY, box.minZ};
        double[] max = {box.maxX, box.maxY, box.maxZ};
        Texels texels = new Texels(sprite);
        for (int face = 0; face < sides.length; face++) {
            int normal = BlockFaces.axisNormal(face);
            float depth = (float) Math.clamp(BlockFaces.positive(face) ? 1 - max[normal] : min[normal], 0, 1);
            for (int b = 0; b < T; b++) {
                for (int a = 0; a < T; a++) {
                    double ca = (a + 0.5) / T;
                    double cb = (b + 0.5) / T;
                    int axisA = BlockFaces.axisA(face);
                    int axisB = BlockFaces.axisB(face);
                    if (ca > min[axisA] && ca < max[axisA] && cb > min[axisB] && cb < max[axisB]) {
                        sides[face].color[b * T + a] = texels.sample((float) ca, 1f - (float) cb) | 0xFF000000;
                        sides[face].depth[b * T + a] = depth;
                    }
                }
            }
        }
    }

    private static @Nullable BakedBlock.Face finish(Canvas canvas, boolean decoration, boolean fillHoles) {
        int covered = 0;
        int[] tintVotes = new int[16];
        float nearest = Float.MAX_VALUE;
        float depthSum = 0;
        long red = 0;
        long green = 0;
        long blue = 0;
        for (int i = 0; i < T * T; i++) {
            if (canvas.depth[i] == Float.MAX_VALUE) {
                continue;
            }
            covered++;
            tintVotes[canvas.tint[i]]++;
            nearest = Math.min(nearest, canvas.depth[i]);
            depthSum += canvas.depth[i];
            red += canvas.color[i] >> 16 & 255;
            green += canvas.color[i] >> 8 & 255;
            blue += canvas.color[i] & 255;
        }
        if (covered == 0) {
            return null;
        }
        int tint = 0;
        for (int i = 1; i < tintVotes.length; i++) {
            if (tintVotes[i] > (tint == 0 ? 0 : tintVotes[tint])) {
                tint = i;
            }
        }
        boolean holes = covered < T * T;
        int[] pixels = canvas.color;
        if (holes && fillHoles && !canvas.translucent) {
            // Dense leaves: a gap shows the dark inside of the tree instead of the sky behind it.
            int inside = shade(red / covered) << 16 | shade(green / covered) << 8 | shade(blue / covered);
            for (int i = 0; i < T * T; i++) {
                if (canvas.depth[i] == Float.MAX_VALUE) {
                    pixels[i] = inside;
                    canvas.tint[i] = (byte) tint;
                }
            }
            holes = false;
        }
        int layer = canvas.translucent ? BlockFaces.LAYER_TRANSLUCENT : holes ? BlockFaces.LAYER_CUTOUT : BlockFaces.LAYER_OPAQUE;
        if (layer == BlockFaces.LAYER_OPAQUE) {
            for (int i = 0; i < T * T; i++) {
                pixels[i] = pixels[i] & 0xFFFFFF | (tint != 0 && canvas.tint[i] == tint ? 0xFF000000 : 0);
            }
        } else if (tint != 0 && tintVotes[tint] * 2 < covered) {
            tint = 0;
        }
        // Crossed plants stand in the middle of the block, everything else at its outermost surface.
        float depth = decoration ? depthSum / covered : nearest;
        return new BakedBlock.Face(pixels, Math.clamp(Math.round(depth * 64f), 0, 63), layer, tint, canvas.shaded, Math.clamp(canvas.emission, 0, 15));
    }

    private static int shade(long channel) {
        return (int) (channel / 4);
    }

    private static int multiply(int color, int by) {
        if (by == WHITE) {
            return color;
        }
        int a = (color >>> 24) * (by >>> 24) / 255;
        int r = (color >> 16 & 255) * (by >> 16 & 255) / 255;
        int g = (color >> 8 & 255) * (by >> 8 & 255) / 255;
        int b = (color & 255) * (by & 255) / 255;
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static int blend(int front, int back) {
        int alpha = front >>> 24;
        int rest = 255 - alpha;
        int a = Math.min(255, alpha + (back >>> 24) * rest / 255);
        int r = ((front >> 16 & 255) * alpha + (back >> 16 & 255) * rest) / 255;
        int g = ((front >> 8 & 255) * alpha + (back >> 8 & 255) * rest) / 255;
        int b = ((front & 255) * alpha + (back & 255) * rest) / 255;
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** Reads the first animation frame of a sprite, at the size closest to one texel per pixel. */
    private static final class Texels {
        private final NativeImage image;
        private final int width;
        private final int height;

        Texels(TextureAtlasSprite sprite) {
            SpriteContents contents = sprite.contents();
            int level = 0;
            while (level + 1 < contents.byMipLevel.length && contents.width() >> level > T && contents.height() >> level > T) {
                level++;
            }
            image = contents.byMipLevel[level];
            width = Math.max(1, contents.width() >> level);
            height = Math.max(1, contents.height() >> level);
        }

        int sample(float u, float v) {
            int x = Math.clamp((int) (u * width), 0, width - 1);
            int y = Math.clamp((int) (v * height), 0, height - 1);
            return image.getPixel(x, y);
        }
    }

    /** A world of one block, and of its neighbours if they matter, that notices which biome colour a block asks for. */
    private static final class Probe implements BlockAndTintGetter {
        private static final BlockState[] ALONE = new BlockState[BlockFaces.COUNT];
        private final BlockState state;
        private final BlockState[] around;
        private @Nullable ColorResolver resolver;

        Probe(BlockState state) {
            this(state, ALONE);
        }

        Probe(BlockState state, BlockState[] around) {
            this.state = state;
            this.around = around;
        }

        @Nullable ColorResolver takeResolver() {
            ColorResolver asked = resolver;
            resolver = null;
            return asked;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver color) {
            resolver = color;
            return WHITE;
        }

        @Override
        public CardinalLighting cardinalLighting() {
            return CardinalLighting.DEFAULT;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return LevelLightEngine.EMPTY;
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (pos.equals(BlockPos.ZERO)) {
                return state;
            }
            if (Math.abs(pos.getX()) + Math.abs(pos.getY()) + Math.abs(pos.getZ()) == 1) {
                for (int face = 0; face < BlockFaces.COUNT; face++) {
                    if (around[face] != null && BlockFaces.direction(face).getUnitVec3i().equals(pos)) {
                        return around[face];
                    }
                }
            }
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 16;
        }

        @Override
        public int getMinY() {
            return 0;
        }
    }
}
