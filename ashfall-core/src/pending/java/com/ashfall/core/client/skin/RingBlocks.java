package com.ashfall.core.client.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.model.data.ModelData;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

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
        /** The whole ring uploaded once (the GPU draws it under the ring's pose); null until first drawn that way. */
        VertexBuffer vbo;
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

    /** Switch for the uploaded-mesh path: -Dashfall.noRingVbo=true draws every frame from the arrays again. */
    private static final boolean VBO_ALLOWED = !Boolean.getBooleanOr("ashfall.noRingVbo", false);
    private static boolean vboFailed;

    static void forget(long controller) {
        free(MESHES.remove(controller));
    }

    static void clear() {
        for (Mesh[] meshes : MESHES.values()) free(meshes);
        MESHES.clear();
    }

    private static void free(Mesh[] meshes) {
        if (meshes == null) return;
        for (Mesh mesh : meshes) {
            if (mesh != null && mesh.vbo != null) mesh.vbo.close();
        }
    }

    /** Whether the rings can be drawn from uploaded buffers (not under a shader pack: it draws through its own programs). */
    static boolean canUpload() {
        return VBO_ALLOWED && !vboFailed && !com.ashfall.core.client.render.IrisCompat.shaderPackInUse();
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
        if (meshes[band] != null && meshes[band].vbo != null) meshes[band].vbo.close();
        Mesh mesh = new Mesh();
        mesh.signature = signature;
        mesh.lightHash = lightHash(cells, level);
        mesh.lightChecked = now;

        Set<Long> present = new HashSet<>();
        for (Cell cell : cells) present.add(TowerDraw.key(cell.right(), cell.up(), cell.back()));
        var renderer = Minecraft.getInstance().getBlockRenderer();
        for (Cell cell : cells) {
            BlockState state = cell.state();
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            BakedModel model = renderer.getBlockModel(state);
            // the model data of the block in its place, so connected-texture models pick their neighbours' variants
            ModelData data = model.getModelData(level, cell.pos(), state, ModelData.EMPTY);
            for (Direction face : FACES) {
                if (face != null) {
                    // a face against another block of the band is never seen
                    int dr = step(face, right), du = step(face, up), db = step(face, back);
                    if (present.contains(TowerDraw.key(cell.right() + dr, cell.up() + du, cell.back() + db))) continue;
                }
                RandomSource random = RandomSource.create(state.getSeed(cell.pos()));
                for (BakedQuad quad : model.getQuads(state, face, random, data, null)) {
                    emit(mesh, quad, cell, level, origin, right, up, back, zc);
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
        if (level.getBlockState(lit).isSolidRender(level, lit)) return LightCoordsUtil.pack(0, 15);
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
        int[] v = quad.getVertices();
        Direction dir = quad.getDirection();
        // the light of the air the face looks into; a solid block there (a spoke the beam replaces) would be black
        BlockPos lit = cell.pos().relative(dir);
        int light = faceLight(level, lit);
        float nx = dot(dir, right), ny = dot(dir, up), nz = dot(dir, back);
        // a tinted face (a frame's material colour, a leaf's biome) is drawn in the colour the world draws it in
        int tint = 0xFFFFFF;
        if (quad.isTinted()) {
            int color = Minecraft.getInstance().getBlockColors().getColor(cell.state(), level, cell.pos(),
                    quad.getTintIndex());
            if (color != -1) tint = color & 0xFFFFFF;
        }
        float[] q = new float[4 * FLOATS];
        for (int i = 0; i < 4; i++) {
            int o = i * 8;
            // the vertex in the world, relative to the controller block's middle, then onto the pattern's axes
            float wx = cell.pos().getX() + Float.intBitsToFloat(v[o]) - origin.getX() - 0.5F;
            float wy = cell.pos().getY() + Float.intBitsToFloat(v[o + 1]) - origin.getY() - 0.5F;
            float wz = cell.pos().getZ() + Float.intBitsToFloat(v[o + 2]) - origin.getZ() - 0.5F;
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
            q[k + 6] = Float.intBitsToFloat(v[o + 4]);
            q[k + 7] = Float.intBitsToFloat(v[o + 5]);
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
     * frame to the view (camera) space, so a stretch of the ring that is behind the camera or well out of the view is
     * left out whole.
     */
    /**
     * Draws one band from its uploaded buffer under the pose (entity shader state set up here); false when it could not,
     * so the caller draws it the slow way. The normals are in the ring's frame, so the caller sets the level's lights
     * into that frame first ({@link RingDraw}).
     */
    static boolean drawUploaded(long controller, int band, PoseStack.Pose pose) {
        Mesh[] meshes = MESHES.get(controller);
        if (meshes == null || band >= meshes.length || meshes[band] == null) return true;
        Mesh mesh = meshes[band];
        try {
            if (mesh.vbo == null) {
                int quads = 0;
                for (int s = 0; s < SECTORS; s++) quads += mesh.size[s] / (4 * FLOATS);
                if (quads == 0) return true;
                BufferBuilder builder = new BufferBuilder(quads * 4 * DefaultVertexFormat.NEW_ENTITY.getVertexSize());
                builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
                for (int s = 0; s < SECTORS; s++) {
                    float[] d = mesh.data[s];
                    for (int i = 0; d != null && i < mesh.size[s]; i += FLOATS) {
                        builder.addVertex(d[i], d[i + 1], d[i + 2]).setColor(red(d[i + 9]), green(d[i + 9]), blue(d[i + 9]), 1F).setUv(d[i + 6], d[i + 7])
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(Float.floatToRawIntBits(d[i + 8]))
                                .setNormal(d[i + 3], d[i + 4], d[i + 5]);
                    }
                }
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(builder.end());
                VertexBuffer.unbind();
                mesh.vbo = buffer;
            }
            RenderType type = RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS);
            type.setupRenderState();
            try {
                mesh.vbo.bind();
                mesh.vbo.drawWithShader(pose.pose(), RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
                VertexBuffer.unbind();
            } finally {
                type.clearRenderState();
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            vboFailed = true;
            return false;
        }
    }

    static void draw(long controller, int band, VertexConsumer c, PoseStack.Pose pose) {
        Mesh[] meshes = MESHES.get(controller);
        if (meshes == null || band >= meshes.length || meshes[band] == null) return;
        Mesh mesh = meshes[band];
        Vector3f view = new Vector3f();
        // the camera in the ring's frame (the origin of the view space), for leaving out the quads that face away
        Vector3f cam = new Matrix4f(pose.pose()).invert().transformPosition(new Vector3f());
        for (int sector = 0; sector < SECTORS; sector++) {
            float[] d = mesh.data[sector];
            if (d == null) continue;
            float r = mesh.bounds[sector * 4 + 3] + 1F;
            pose.pose().transformPosition(mesh.bounds[sector * 4], mesh.bounds[sector * 4 + 1],
                    mesh.bounds[sector * 4 + 2], view);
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
