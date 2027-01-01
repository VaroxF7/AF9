package com.ashfall.lod.render;

import com.ashfall.lod.core.SectionKey;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Collects and issues the draws of {@link PackMesher} meshes, which Iris carries out with the shaders of the active pack. */
final class PackDraws implements AutoCloseable {

    private static final int COMMAND_BYTES = 20;
    private static final LodPipelines.Kind[] KINDS = LodPipelines.Kind.values();

    /** Draws of the areas with the same origin. */
    private static final class Batch {
        final int x;
        final int z;
        /** By kind * 2 + (masked ? 1 : 0): pairs of first quad and quad count. */
        final IntArrayList[] lists = new IntArrayList[KINDS.length * 2];
        final int[] starts = new int[lists.length];
        /** The same lists for {@link GpuCulling}: triples of first group, number of groups, and section. */
        final IntArrayList[] groups = new IntArrayList[KINDS.length * 2];
        GpuBufferSlice transform;

        Batch(int x, int z) {
            this.x = x;
            this.z = z;
            for (int i = 0; i < lists.length; i++) {
                lists[i] = new IntArrayList();
                groups[i] = new IntArrayList();
            }
        }
    }

    private final GrowingBuffer commands = new GrowingBuffer("Ashfall LOD pack draws", GpuBuffer.USAGE_INDIRECT_PARAMETERS, 1 << 16);
    /** In the order in which they were first needed, which is from near to far. */
    private final List<Batch> batches = new ArrayList<>();
    private boolean[] hidden = new boolean[64];
    private int quads;

    void clear() {
        batches.clear();
        quads = 0;
    }

    int quads() {
        return quads;
    }

    private Batch batch(int blockX, int blockZ) {
        int x = PackMesher.anchor(blockX);
        int z = PackMesher.anchor(blockZ);
        for (Batch batch : batches) {
            if (batch.x == x && batch.z == z) {
                return batch;
            }
        }
        Batch batch = new Batch(x, z);
        batches.add(batch);
        return batch;
    }

    private static final int FREE = 0;
    private static final int CUT = 1;
    private static final int COVERED = 2;

    /** @return how much of a section the game draws itself. Also fills {@link #hidden} for the two finest levels */
    private int cover(ColumnMesh.Section section, int level, int x, int z, VanillaMask.View mask) {
        int perAxis = 2 << level;
        if (level > 1 && section.cells() != null) {
            return CUT;
        }
        boolean any = false;
        boolean all = true;
        if (hidden.length < perAxis * perAxis * perAxis) {
            hidden = new boolean[perAxis * perAxis * perAxis];
        }
        for (int cy = 0; cy < perAxis; cy++) {
            for (int cz = 0; cz < perAxis; cz++) {
                for (int cx = 0; cx < perAxis; cx++) {
                    boolean hide = mask.hides(x * perAxis + cx, section.y() * perAxis + cy, z * perAxis + cz);
                    hidden[(cy * perAxis + cz) * perAxis + cx] = hide;
                    any |= hide;
                    all &= hide;
                }
            }
        }
        // A far mesh cannot be cut. That only happens until the mesh for a nearer place is built, and coarse terrain
        // would bury what the game draws.
        return all || any && section.cells() == null ? COVERED : any ? CUT : FREE;
    }

    /**
     * The same as {@link #add} for {@link GpuCulling}, which looks at every quad itself.
     *
     * @param groups place of the first group of the section, then the number of groups of each of its quad groups
     * @param start  place of the first group of the mesh
     */
    boolean addGroups(GpuCulling gpu, ColumnMesh.Section section, int[] groups, int start, int level, int x, int z, int visible, int skirts,
            VanillaMask.View mask, double hiddenBelow) {
        int cover = mask != null ? cover(section, level, x, z, mask) : FREE;
        if (cover == COVERED) {
            return false;
        }
        boolean masked = cover == CUT;
        int span = SectionKey.SECTION_SIZE << level;
        Batch batch = batch(x * span, z * span);
        int number = -1;
        int first = start + groups[0];
        for (int group = 0; group < PackMesher.GROUPS; group++) {
            int count = groups[group + 1];
            if (count > 0 && isWanted(group, masked, visible, skirts)) {
                if (number < 0) {
                    number = gpu.section(x * span, section.y() * span, z * span, level, masked ? GpuCulling.MASKED : 0, hiddenBelow);
                }
                IntArrayList list = batch.groups[kind(group).ordinal() * 2 + (masked ? 1 : 0)];
                int last = list.size() - 3;
                if (last >= 0 && list.getInt(last + 2) == number && list.getInt(last) + list.getInt(last + 1) == first) {
                    list.set(last + 1, list.getInt(last + 1) + count);
                } else {
                    list.add(first);
                    list.add(count);
                    list.add(number);
                }
                quads += section.counts()[group];
            }
            first += count;
        }
        return number >= 0;
    }

    private static LodPipelines.Kind kind(int group) {
        return group < PackMesher.FLUID_SKIRTS ? KINDS[group / BlockFaces.COUNT] : group < PackMesher.DARK_SKIRTS ? LodPipelines.Kind.TRANSLUCENT : LodPipelines.Kind.OPAQUE;
    }

    /** Skirts are only needed next to finer detail. The cut edge of a section shows its inside, and with it the back of every face. */
    private static boolean isWanted(int group, boolean masked, int visible, int skirts) {
        if (group >= PackMesher.FLUID_SKIRTS) {
            int side = group - PackMesher.FLUID_SKIRTS & 3;
            return (skirts >> (group < PackMesher.DARK_SKIRTS ? side : side + 4) & 1) != 0;
        }
        return masked || (visible >> group % BlockFaces.COUNT & 1) != 0;
    }

    private static final int OPAQUE_LISTS = LodPipelines.Kind.TRANSLUCENT.ordinal() * 2;

    void prepareGroups(GpuCulling gpu, GpuCulling.View view, @Nullable GpuBuffer counts) {
        List<IntArrayList> wanted = new ArrayList<>();
        for (Batch batch : batches) {
            wanted.addAll(List.of(batch.groups).subList(0, OPAQUE_LISTS));
        }
        for (Batch batch : batches) {
            wanted.addAll(List.of(batch.groups).subList(OPAQUE_LISTS, batch.groups.length));
        }
        gpu.prepare(wanted, batches.size() * OPAQUE_LISTS, quads, view, counts);
        for (Batch batch : batches) {
            batch.transform = transform(batch, view.rotation(), view.camera());
        }
        RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(6);
    }

    /** @return the number of a list in {@link #prepareGroups} */
    private int listOf(int batch, int which) {
        return which < OPAQUE_LISTS ? batch * OPAQUE_LISTS + which : batches.size() * OPAQUE_LISTS + batch * 2 + which - OPAQUE_LISTS;
    }

    private static GpuBufferSlice transform(Batch batch, Matrix4fc view, Vec3 camera) {
        return RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(view), new Vector4f(1f),
                new Vector3f((float) (batch.x - camera.x), (float) -camera.y, (float) (batch.z - camera.z)), new Matrix4f());
    }

    /**
     * @param first   place of the section in the quad buffer
     * @param visible bit per face that can be seen from here
     * @param skirts  bit per side towards finer detail, and from bit 4 on, towards caves
     * @param mask    what the game draws itself, {@code null} where that is nothing
     * @return whether anything is drawn
     */
    boolean add(ColumnMesh.Section section, int first, int level, int x, int z, int visible, int skirts, VanillaMask.View mask) {
        int span = SectionKey.SECTION_SIZE << level;
        Batch batch = batch(x * span, z * span);
        int before = quads;
        int[] counts = section.counts();
        int[] cells = section.cells();
        int perAxis = 2 << level;
        if (mask != null) {
            int cover = cover(section, level, x, z, mask);
            if (cover == COVERED) {
                return false;
            }
            if (cover == FREE) {
                mask = null;
            }
        }
        // The cut edge shows the inside of the LOD, which only the pipelines without culling draw.
        boolean masked = mask != null;
        int at = 0;
        for (int group = 0; group < PackMesher.GROUPS; group++) {
            int count = counts[group];
            if (count == 0) {
                continue;
            }
            boolean wanted = isWanted(group, masked, visible, skirts);
            IntArrayList list = batch.lists[kind(group).ordinal() * 2 + (masked ? 1 : 0)];
            if (!masked) {
                if (wanted) {
                    run(list, first, count);
                }
                first += count;
                continue;
            }
            int run = 0;
            for (int left = count; left > 0; at += 2) {
                int cell = cells[at];
                int size = cells[at + 1];
                int cx = cell & 31;
                int cz = cell >> PackMesher.CELL_BITS & 31;
                int cy = cell >> PackMesher.CELL_BITS * 2;
                boolean show = wanted && !(level <= 1 ? hidden[(cy * perAxis + cz) * perAxis + cx]
                        : mask.hides(x * perAxis + cx, section.y() * perAxis + cy, z * perAxis + cz));
                if (show) {
                    run += size;
                } else if (run > 0) {
                    run(list, first - run, run);
                    run = 0;
                }
                first += size;
                left -= size;
            }
            if (run > 0) {
                run(list, first - run, run);
            }
        }
        return quads > before;
    }

    private void run(IntArrayList list, int first, int count) {
        int last = list.size() - 1;
        if (last > 0 && list.getInt(last - 1) + list.getInt(last) == first) {
            list.set(last, list.getInt(last) + count);
        } else {
            list.add(first);
            list.add(count);
        }
        quads += count;
    }

    void upload(Matrix4fc view, Vec3 camera) {
        int total = 0;
        for (Batch batch : batches) {
            for (IntArrayList list : batch.lists) {
                total += list.size() / 2;
            }
        }
        ByteBuffer out = commands.staging(total * COMMAND_BYTES);
        int start = 0;
        for (Batch batch : batches) {
            batch.transform = transform(batch, view, camera);
            for (int i = 0; i < batch.lists.length; i++) {
                IntArrayList list = batch.lists[i];
                int count = list.size() / 2;
                batch.starts[i] = start;
                start += count;
                for (int d = 0; d < count; d++) {
                    int at = place(i, d, count);
                    out.putInt(6).putInt(list.getInt(at + 1)).putInt(0).putInt(0).putInt(list.getInt(at));
                }
            }
        }
        commands.upload();
        RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(6);
    }

    /** Opaque from near to far, translucent from far to near. */
    private static int place(int list, int draw, int count) {
        return (list / 2 == LodPipelines.Kind.TRANSLUCENT.ordinal() ? count - 1 - draw : draw) * 2;
    }

    /** @param gpu given if the draws come from {@link #prepareGroups} */
    void drawOpaque(RenderPass pass, GpuBuffer quads, GpuTextureView atlas, @Nullable GpuCulling gpu) {
        bind(pass, quads, atlas);
        draw(pass, LodPipelines.Kind.OPAQUE, true, gpu);
        draw(pass, LodPipelines.Kind.OPAQUE, false, gpu);
        draw(pass, LodPipelines.Kind.CUTOUT, true, gpu);
        draw(pass, LodPipelines.Kind.CUTOUT, false, gpu);
    }

    void drawTranslucent(RenderPass pass, GpuBuffer quads, GpuTextureView atlas, @Nullable GpuCulling gpu) {
        bind(pass, quads, atlas);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, false, gpu);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, true, gpu);
    }

    private void bind(RenderPass pass, GpuBuffer quads, GpuTextureView atlas) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("Sampler0", atlas, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true));
        pass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setVertexBuffer(0, quads.slice());
        pass.setIndexBuffer(indices.getBuffer(), indices.type());
    }

    private void draw(RenderPass pass, LodPipelines.Kind kind, boolean masked, @Nullable GpuCulling gpu) {
        int which = kind.ordinal() * 2 + (masked ? 1 : 0);
        boolean bound = false;
        for (int b = 0; b < batches.size(); b++) {
            int number = kind == LodPipelines.Kind.TRANSLUCENT ? batches.size() - 1 - b : b;
            Batch batch = batches.get(number);
            IntArrayList list = gpu != null ? batch.groups[which] : batch.lists[which];
            int count = list.size() / 2;
            if (count == 0) {
                continue;
            }
            if (!bound) {
                bound = true;
                pass.setPipeline(RenderSystem.getCompiledPipeline(LodPipelines.forPacks(kind, masked), pass.activeSubpass()));
            }
            pass.setUniform("DynamicTransforms", batch.transform);
            if (gpu != null) {
                pass.drawIndexedIndirect(gpu.draw(listOf(number, which)), 1);
                continue;
            }
            if (RenderSystem.isMultidrawIndirectAvailable()) {
                int most = RenderSystem.getDevice().getDeviceInfo().limits().maxDrawIndirectDrawCount();
                for (int done = 0; done < count; done += most) {
                    int part = Math.min(most, count - done);
                    pass.drawIndexedIndirect(commands.gpu().slice((long) (batch.starts[which] + done) * COMMAND_BYTES, (long) part * COMMAND_BYTES), part);
                }
                continue;
            }
            for (int d = 0; d < count; d++) {
                int at = place(which, d, count);
                pass.drawIndexed(6, list.getInt(at + 1), 0, 0, list.getInt(at));
            }
        }
    }

    @Override
    public void close() {
        commands.close();
    }
}
