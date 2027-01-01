package com.ashfall.core.client.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;


import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rings of the Orbital Array Mk2 as the real blocks: every block of a band keeps its own model (the casing's quads,
 * texture and all) and is drawn turning with the ring, the way GTNH's Godforge turns its ring. The blocks are baked once
 * (when the band's blocks change) into a flat vertex list in the ring's own frame, centre at the origin and lying in
 * the x/y plane, and replayed each frame under the ring's turning pose. A face against another block of the band is left
 * out, so the ring is a skin of its outer faces, the quads of the models exactly as the world draws them.
 */
final class RingBlocks {

    /** A block of a band: its place in the pattern's space (right, up, back from the controller) and in the world. */
    record Cell(int right, int up, int back, BlockPos pos, BlockState state) {}

    /** Per vertex: position (3), normal (3), uv (2), light (1, int bits), tint colour (1, int bits: 0xRRGGBB). */
    private static final int FLOATS = 10;

    /** The mesh is split by the angle round the ring's axis, so a frame draws only the stretches of the ring in view. */
    private static final int SECTORS = 64;

    private static final class Mesh {

        long[] signature;
        /** The lights round the ring when it was baked, and when they were last compared (they come in as chunks light up). */
        long lightHash;
        long lightChecked;
        final float[][] data = new float[SECTORS][];
        final int[] size = new int[SECTORS];
        /** Per sector: the bounding sphere (centre and radius), in the ring's frame. */
        final float[] bounds = new float[SECTORS * 4];

        void quad(float[] q) {
            float cx = (q[0] + q[FLOATS] + q[2 * FLOATS] + q[3 * FLOATS]) / 4F;
            float cy = (q[1] + q[FLOATS + 1] + q[2 * FLOATS + 1] + q[3 * FLOATS + 1]) / 4F;
            int sector = Math.min(SECTORS - 1,
                    (int) ((Math.atan2(cy, cx) + Math.PI) / (2 * Math.PI) * SECTORS));
            float[] d = data[sector];
            int n = size[sector];
            if (d == null) data[sector] = d = new float[1 << 10];
            if (n + 4 * FLOATS > d.length) data[sector] = d = Arrays.copyOf(d, d.length * 2);
            System.arraycopy(q, 0, d, n, 4 * FLOATS);
            size[sector] = n + 4 * FLOATS;
        }

        /** Computes each sector's bounding sphere once all the quads are in. */
        void finish() {
            for (int sector = 0; sector < SECTORS; sector++) {
                float[] d = data[sector];
                if (d == null) continue;
                float minX = Float.MAX_VALUE, minY = minX, minZ = minX, maxX = -minX, maxY = -minX, maxZ = -minX;
                for (int i = 0; i < size[sector]; i += FLOATS) {
                    minX = Math.min(minX, d[i]);
                    maxX = Math.max(maxX, d[i]);
                    minY = Math.min(minY, d[i + 1]);
                    maxY = Math.max(maxY, d[i + 1]);
                    minZ = Math.min(minZ, d[i + 2]);
                    maxZ = Math.max(maxZ, d[i + 2]);
                }
                bounds[sector * 4] = (minX + maxX) / 2F;
                bounds[sector * 4 + 1] = (minY + maxY) / 2F;
                bounds[sector * 4 + 2] = (minZ + maxZ) / 2F;
                float hx = (maxX - minX) / 2F, hy = (maxY - minY) / 2F, hz = (maxZ - minZ) / 2F;
                bounds[sector * 4 + 3] = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
            }
        }
    }

    /** Per controller, per band: the baked blocks. Client thread only. */
    private static final Map<Long, Mesh[]> MESHES = new HashMap<>();

    private RingBlocks() {}

    static void forget(long controller) {
        MESHES.remove(controller);
    }

    static void clear() {
        MESHES.clear();
    }

    private static long key(int right, int up, int back) {
        return BlockPos.asLong(right, up, back);
    }

    /**
     * Bakes one band's blocks when they changed. {@code zc} is the ring's centre along the back axis, {@code origin} the
     * controller block, and {@code right}, {@code up}, {@code back} the world directions of the pattern's axes.
     */
    static void update(long controller, int bands, int band, float zc, List<Cell> cells, ClientLevel level,
                       BlockPos origin, Direction right, Direction up, Direction back) {
        Mesh[] meshes = MESHES.computeIfAbsent(controller, key -> new Mesh[bands]);
        if (meshes.length != bands) {
            meshes = new Mesh[bands];
            MESHES.put(controller, meshes);
        }
        long[] signature = new long[cells.size()];
        for (int i = 0; i < signature.length; i++) {
            Cell cell = cells.get(i);
            signature[i] = cell.pos().asLong() * 31 + Block.getId(cell.state());
        }
        Arrays.sort(signature);
        long now = System.currentTimeMillis();
        Mesh old = meshes[band];
        if (old != null && Arrays.equals(old.signature, signature)) {
            // the baked lights go stale (a chunk's light arrives after the ring was baked: black stretches), so look again every second
            if (now - old.lightChecked < 1000) return;
            old.lightChecked = now;
            if (old.lightHash == lightHash(cells, level)) return;
        }
        Mesh mesh = new Mesh();
        mesh.signature = signature;
        mesh.lightHash = lightHash(cells, level);
        mesh.lightChecked = now;

        Set<Long> present = new HashSet<>();
        for (Cell cell : cells) present.add(key(cell.right(), cell.up(), cell.back()));
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        List<BlockStateModelPart> parts = new ArrayList<>();
        for (Cell cell : cells) {
            BlockState state = cell.state();
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            parts.clear();
            // the model of the block in its place, so connected-texture models pick their neighbours' variants
            models.get(state).collectParts(level, cell.pos(), state, RandomSource.create(state.getSeed(cell.pos())), parts);
            for (Direction face : FACES) {
                if (face != null) {
                    // a face against another block of the band is never seen
                    int dr = step(face, right), du = step(face, up), db = step(face, back);
                    if (present.contains(key(cell.right() + dr, cell.up() + du, cell.back() + db))) continue;
                }
                for (BlockStateModelPart part : parts) {
                    for (BakedQuad quad : part.getQuads(face)) emit(mesh, quad, cell, level, origin, right, up, back, zc);
                }
            }
        }
        mesh.finish();
        meshes[band] = mesh;
    }

    /** A hash of the light next to every cell, to know when the baked lights are out of date. */
    private static long lightHash(List<Cell> cells, ClientLevel level) {
        long h = 1125899906842597L;
        for (Cell cell : cells) {
            for (Direction d : Direction.values()) {
                h = h * 31 + faceLight(level, cell.pos().relative(d));
            }
        }
        return h;
    }

    /** The light of the air a face looks into; a solid block there is lit as sky, and unlit air (light not arrived yet) as full sky too, never black. */
    private static int faceLight(ClientLevel level, BlockPos lit) {
        if (level.getBlockState(lit).isSolidRender()) return LightCoordsUtil.pack(0, 15);
        int light = LightCoordsUtil.getLightCoords(level, lit);
        return light == 0 ? LightCoordsUtil.pack(0, 15) : light;
    }

    private static final Direction[] FACES = { null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST };

    /** The step of a world direction along a pattern axis: 1, -1 or 0. */
    private static int step(Direction world, Direction axis) {
        return world == axis ? 1 : world == axis.getOpposite() ? -1 : 0;
    }

    private static void emit(Mesh mesh, BakedQuad quad, Cell cell, ClientLevel level, BlockPos origin, Direction right,
                             Direction up, Direction back, float zc) {
        Direction dir = quad.direction();
        // the light of the air the face looks into; a solid block there (a spoke the beam replaces) would be black
        BlockPos lit = cell.pos().relative(dir);
        int light = faceLight(level, lit);
        float nx = dot(dir, right), ny = dot(dir, up), nz = dot(dir, back);
        // a tinted face (a frame's material colour, a leaf's biome) is drawn in the colour the world draws it in
        int tint = 0xFFFFFF;
        if (quad.materialInfo().isTinted()) {
            var source = Minecraft.getInstance().getBlockColors().getTintSource(cell.state(), quad.materialInfo().tintIndex());
            if (source != null) tint = source.colorInWorld(cell.state(), level, cell.pos()) & 0xFFFFFF;
        }
        if (quad.materialInfo().lightEmission() > 0) {
            light = LightCoordsUtil.lightCoordsWithEmission(light, quad.materialInfo().lightEmission());
        }
        float[] q = new float[4 * FLOATS];
        for (int i = 0; i < 4; i++) {
            var v = quad.position(i);
            // the vertex in the world, relative to the controller block's middle, then onto the pattern's axes
            float wx = cell.pos().getX() + v.x() - origin.getX() - 0.5F;
            float wy = cell.pos().getY() + v.y() - origin.getY() - 0.5F;
            float wz = cell.pos().getZ() + v.z() - origin.getZ() - 0.5F;
            float x = wx * right.getStepX() + wy * right.getStepY() + wz * right.getStepZ();
            float y = wx * up.getStepX() + wy * up.getStepY() + wz * up.getStepZ();
            float z = wx * back.getStepX() + wy * back.getStepY() + wz * back.getStepZ() + 0.5F;
            // about the ring's centre (the middle of the controller's column in x and y, zc along the axis)
            int k = i * FLOATS;
            q[k] = x;
            q[k + 1] = y;
            q[k + 2] = z - zc;
            q[k + 3] = nx;
            q[k + 4] = ny;
            q[k + 5] = nz;
            q[k + 6] = UVPair.unpackU(quad.packedUV(i));
            q[k + 7] = UVPair.unpackV(quad.packedUV(i));
            q[k + 8] = Float.intBitsToFloat(light);
            q[k + 9] = Float.intBitsToFloat(tint);
        }
        mesh.quad(q);
    }

    private static float red(float bits) {
        return (Float.floatToRawIntBits(bits) >> 16 & 255) / 255F;
    }

    private static float green(float bits) {
        return (Float.floatToRawIntBits(bits) >> 8 & 255) / 255F;
    }

    private static float blue(float bits) {
        return (Float.floatToRawIntBits(bits) & 255) / 255F;
    }

    private static float dot(Direction world, Direction axis) {
        return world.getStepX() * axis.getStepX() + world.getStepY() * axis.getStepY()
                + world.getStepZ() * axis.getStepZ();
    }

    /**
     * Draws one band's blocks under the pose (the ring's turning pose, its centre at the origin). The pose maps the ring's
     * frame to the space round the camera, so a stretch of the ring that is behind the camera or well out of the view is
     * left out whole.
     */
    static void draw(long controller, int band, VertexConsumer c, PoseStack.Pose pose) {
        Mesh[] meshes = MESHES.get(controller);
        if (meshes == null || band >= meshes.length || meshes[band] == null) return;
        Mesh mesh = meshes[band];
        Vector3f view = new Vector3f();
        // the pose ends in the world's directions; the camera's turn makes that the view
        Quaternionf look = Minecraft.getInstance().gameRenderer.mainCamera().rotation().conjugate(new Quaternionf());
        // the camera in the ring's frame (the origin of the view space), for leaving out the quads that face away
        Vector3f cam = new Matrix4f(pose.pose()).invert().transformPosition(new Vector3f());
        for (int sector = 0; sector < SECTORS; sector++) {
            float[] d = mesh.data[sector];
            if (d == null) continue;
            float r = mesh.bounds[sector * 4 + 3] + 1F;
            pose.pose().transformPosition(mesh.bounds[sector * 4], mesh.bounds[sector * 4 + 1],
                    mesh.bounds[sector * 4 + 2], view);
            look.transform(view);
            // the camera looks down -z in view space: behind it, or beyond a wide view cone, nothing of it can show
            float ahead = -view.z + r;
            if (ahead < 0 || Math.abs(view.x) > ahead * 3.4F + r || Math.abs(view.y) > ahead * 2.2F + r) continue;
            for (int q = 0; q < mesh.size[sector]; q += 4 * FLOATS) {
                // a quad facing away from the camera is hidden by the ring's own blocks: a closed skin of outer faces
                if (d[q + 3] * (cam.x - d[q]) + d[q + 4] * (cam.y - d[q + 1]) + d[q + 5] * (cam.z - d[q + 2]) <= 0F) {
                    continue;
                }
                for (int i = q; i < q + 4 * FLOATS; i += FLOATS) {
                    c.addVertex(pose.pose(), d[i], d[i + 1], d[i + 2]).setColor(red(d[i + 9]), green(d[i + 9]), blue(d[i + 9]), 1F).setUv(d[i + 6], d[i + 7])
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(Float.floatToRawIntBits(d[i + 8]))
                            .setNormal(pose, d[i + 3], d[i + 4], d[i + 5]);
                }
            }
        }
    }
}
