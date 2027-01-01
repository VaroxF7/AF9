package com.ashfall.lod.render;

import com.ashfall.lod.vk.ShaderCompiler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;

/**
 * Lets the graphics card find out which groups of quads can be seen, see {@link Clusters}, and draws nothing else.
 *
 * <p>A frame has two parts. {@link #prepare} picks the quads that were seen in the last frame and are still in the picture.
 * They are drawn right after the game's own terrain. Then {@link #lookAgain} leaves the render pass for a moment, makes a
 * {@link DepthPyramid} of what is there by now, and tests every group against it, then every quad of the groups that are left.
 * Quads that were not drawn yet but can be seen follow at once. So nothing that is visible is ever missing, no matter how fast
 * the camera moves, and next to nothing is drawn that is hidden.
 *
 * <p>The order of the groups stays the same in every frame, because the results are written to places that were summed up
 * before. Where the faces of two blocks meet, the order decides which one a pixel shows, and it would flicker otherwise.
 *
 * <p>What is left of a group is then looked at quad by quad: those that point away, are hidden or too small to cover a pixel are
 * left out as well. The result is one list without gaps. Shader packs read quads as instances, so for them it contains the quads
 * themselves, otherwise only their places.
 */
final class GpuCulling implements AutoCloseable {

    /** As in list_draws.comp: an instance stands for this many quads. */
    static final int INSTANCE_QUADS = 64;

    /** A section that the game draws parts of itself. */
    static final int MASKED = 1;

    private static final int TRANSLUCENT = 2;
    private static final int KNOWN_DEPTH = 1;
    private static final int PACK = 2;

    /** Place of the depth pyramid in the inputs of the shaders. */
    private static final int PYRAMID = 13;

    private static final int RUN_GROUPS = 32;
    private static final int ROW = 1024;
    private static final int BLOCK = 256;
    private static final int CLUSTER_BYTES = Clusters.INTS * 4 + 8;
    private static final int SECTION_BYTES = 32;
    private static final int RUN_BYTES = 16;
    private static final int DRAW_HEAD_BYTES = 32;
    private static final int DRAW_BYTES = 64;
    /** Within a draw: the number of workgroups for the mesh shader. */
    private static final int MESH_OFFSET = 32;
    private static final int FRAME_BYTES = 64 + 16 * 6;
    private static final int PICTURE_OFFSET = 64 + 16 * 4;
    /** The largest alignment that Vulkan allows a driver to ask for. */
    private static final int FRAME_STRIDE = 256;
    private static final int PLACE_BYTES = 8;
    private static final int PACK_QUAD_BYTES = PackMesher.QUAD_INTS * 4;
    /** Pixels by which shader packs move the picture back and forth to smooth edges. */
    private static final float PACK_JITTER = 1.5f;

    private final VulkanAccess access;
    private final boolean pack;
    private final ComputeShaders shaders;
    private final DepthPyramid pyramid;
    private final long cullClusters;
    private final long sumBlocks;
    private final long sumTotal;
    private final long listClusters;
    private final long listDraws;
    private final long cullQuads;
    private final long sumQuadBlocks;
    private final long sumQuadTotal;
    private final long listQuads;
    private final long listQuadDraws;

    private QuadArena arena = new QuadArena(1 << 15);
    private StorageBuffer clusters;
    private final GrowingBuffer sections;
    private final GrowingBuffer runs;
    private final GrowingBuffer lists;
    private final GrowingBuffer frames;
    private StorageBuffer kept;
    private StorageBuffer keptCounts;
    private StorageBuffer before;
    private StorageBuffer blocksBefore;
    private StorageBuffer visible;
    private StorageBuffer draws;
    private StorageBuffer quadsOut;
    private ByteBuffer upload = MemoryUtil.memAlloc(1 << 16);

    private ByteBuffer sectionData;
    private int sectionCount;
    private int runCount;
    private int listCount;
    private ComputeShaders.Input[] inputs;
    private boolean waiting;
    /** Where the numbers of this frame are copied to, if anybody wants to know them. */
    private @Nullable GpuBuffer counted;
    /** Size of the picture in the last frame. Another one is only known once the render pass is open. */
    private int width = 1;
    private int height = 1;

    GpuCulling(VulkanAccess access, ShaderCompiler compiler, boolean pack) throws IOException {
        this.access = access;
        this.pack = pack;
        int uniform = VK12.VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
        int buffer = VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        this.shaders = new ComputeShaders(access, compiler, VK12.VK_SHADER_STAGE_COMPUTE_BIT, new int[] {uniform, uniform, buffer, buffer, buffer, buffer, buffer, buffer,
                buffer, buffer, buffer, buffer, buffer, VK12.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, buffer, buffer, buffer});
        this.cullClusters = shaders.load("compute/cull_clusters.comp", Map.of());
        this.sumBlocks = shaders.load("compute/sum_blocks.comp", Map.of());
        this.sumTotal = shaders.load("compute/sum_total.comp", Map.of());
        this.listClusters = shaders.load("compute/list_clusters.comp", Map.of());
        this.listDraws = shaders.load("compute/list_draws.comp", Map.of());
        Map<String, String> ofQuads = pack ? Map.of("FOR_PACKS", "1") : Map.of();
        Map<String, String> sumOfQuads = Map.of("QUADS", "1");
        this.cullQuads = shaders.load("compute/cull_quads.comp", ofQuads);
        this.sumQuadBlocks = shaders.load("compute/sum_blocks.comp", sumOfQuads);
        this.sumQuadTotal = shaders.load("compute/sum_total.comp", sumOfQuads);
        this.listQuads = shaders.load("compute/list_quads.comp", ofQuads);
        this.listQuadDraws = shaders.load("compute/list_draws.comp", pack ? Map.of("QUADS", "1", "FOR_PACKS", "1") : sumOfQuads);
        this.pyramid = new DepthPyramid(access, compiler);
        this.clusters = new StorageBuffer(access, 0, (long) arena.capacity() * CLUSTER_BYTES);
        this.sections = new GrowingBuffer("Ashfall LOD visible sections", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, 1 << 16, access);
        this.runs = new GrowingBuffer("Ashfall LOD runs", 0, 1 << 16, access);
        this.lists = new GrowingBuffer("Ashfall LOD lists", 0, 1 << 10, access);
        this.frames = new GrowingBuffer("Ashfall LOD culling", GpuBuffer.USAGE_UNIFORM, FRAME_STRIDE * 2);
    }

    // --- meshes ---------------------------------------------------------------------------------------------------------

    /** @return the place of the first group */
    int add(Clusters mesh, int firstQuad) {
        int count = mesh.count();
        int start = arena.allocate(count);
        while (start < 0) {
            int capacity = Math.max(arena.capacity() * 2, arena.capacity() + count);
            StorageBuffer larger = new StorageBuffer(access, 0, (long) capacity * CLUSTER_BYTES);
            RenderSystem.getDevice().createCommandEncoder().copyToBuffer(clusters.slice(), larger.slice(0, clusters.size()));
            clusters.close();
            clusters = larger;
            arena.grow(capacity);
            start = arena.allocate(count);
        }
        int bytes = count * CLUSTER_BYTES;
        if (upload.capacity() < bytes) {
            MemoryUtil.memFree(upload);
            upload = MemoryUtil.memAlloc(bytes * 2);
        }
        upload.clear();
        int[] words = mesh.words();
        for (int i = 0; i < words.length; i += Clusters.INTS) {
            // None of its quads was seen in the last frame.
            upload.putInt(words[i] + firstQuad).putInt(words[i + 1]).putInt(words[i + 2]).putLong(0);
        }
        upload.flip();
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(clusters.slice((long) start * CLUSTER_BYTES, bytes), upload);
        return start;
    }

    void remove(int start, int count) {
        arena.release(start, count);
    }

    // --- what the processor already knows ---------------------------------------------------------------------------------

    void begin(int mostSections) {
        sectionData = sections.staging(mostSections * SECTION_BYTES);
        sectionCount = 0;
        waiting = false;
    }

    /** @return the number of the section */
    int section(int x, int y, int z, int level, int flags, double hiddenBelow) {
        sectionData.putInt(x).putInt(y).putInt(z).putInt(level).putInt(flags)
                .putInt((int) Math.floor(Math.clamp(hiddenBelow, -1e9, 1e9))).putInt(0).putInt(0);
        return sectionCount++;
    }

    /**
     * What the shaders need to know about a frame.
     *
     * @param faces see {@link BlockTable}, {@code null} for shader packs
     */
    record View(Matrix4fc rotation, Vec3 camera, VanillaMask mask, int renderDistance, VanillaMask.Range range, GpuBuffer maskBits, GpuBuffer quads,
            @Nullable GpuBuffer faces) {}

    /**
     * @param wanted      triples of first group, number of groups, and section. All opaque lists come first
     * @param translucent number of the first list with quads one can see through. These are drawn from far to near
     * @param mostQuads   quads in all lists together
     * @param counts      if given, the numbers of this frame are copied there
     */
    void prepare(List<IntArrayList> wanted, int translucent, long mostQuads, View view, @Nullable GpuBuffer counts) {
        this.counted = counts;
        int total = 0;
        int groups = 0;
        for (IntArrayList list : wanted) {
            for (int i = 1; i < list.size(); i += 3) {
                total += (list.getInt(i) + RUN_GROUPS - 1) / RUN_GROUPS;
                groups += list.getInt(i);
            }
        }
        listCount = wanted.size();
        ByteBuffer runOut = runs.staging(total * RUN_BYTES);
        ByteBuffer listOut = lists.staging(listCount * 8);
        int opaqueRuns = 0;
        runCount = 0;
        for (int l = 0; l < listCount; l++) {
            IntArrayList list = wanted.get(l);
            boolean back = l >= translucent;
            if (l == translucent) {
                opaqueRuns = runCount;
            }
            int first = runCount;
            int size = list.size() / 3;
            for (int i = 0; i < size; i++) {
                int at = (back ? size - 1 - i : i) * 3;
                int start = list.getInt(at);
                for (int left = list.getInt(at + 1); left > 0; left -= RUN_GROUPS, start += RUN_GROUPS) {
                    runOut.putInt(start).putInt(Math.min(left, RUN_GROUPS)).putInt(list.getInt(at + 2)).putInt(back ? TRANSLUCENT : 0);
                    runCount++;
                }
            }
            listOut.putInt(first).putInt(runCount);
        }
        if (translucent >= listCount) {
            opaqueRuns = runCount;
        }
        if (runCount == 0) {
            return;
        }
        sections.upload();
        runs.upload();
        lists.upload();
        int counted = Math.max(runCount, groups) + BLOCK & -BLOCK;
        kept = atLeast(kept, 0, counted * 8L);
        keptCounts = atLeast(keptCounts, 0, counted * 4L);
        before = atLeast(before, 0, counted * 4L);
        blocksBefore = atLeast(blocksBefore, 0, counted / BLOCK * 4L + 4);
        visible = atLeast(visible, 0, groups * 8L);
        draws = atLeast(draws, GpuBuffer.USAGE_INDIRECT_PARAMETERS | GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, DRAW_HEAD_BYTES + (long) listCount * DRAW_BYTES);
        quadsOut = pack ? atLeast(quadsOut, GpuBuffer.USAGE_VERTEX, mostQuads * PACK_QUAD_BYTES)
                : atLeast(quadsOut, GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, mostQuads * PLACE_BYTES);
        ByteBuffer frame = frames.staging(FRAME_STRIDE * 2);
        describe(frame, 0, view, opaqueRuns);
        describe(frame, FRAME_STRIDE, view, runCount);
        frame.position(FRAME_STRIDE * 2);
        frames.upload();

        VkCommandBuffer commands = access.commands();
        pyramid.resize(commands, width, height);
        shaders.newFrame();
        inputs = new ComputeShaders.Input[] {ComputeShaders.Input.of(RenderSystem.getProjectionMatrixBuffer()), null, input(clusters), input(sections.gpu()),
                input(runs.gpu()), input(lists.gpu()), input(view.maskBits), input(kept), input(keptCounts), input(before), input(blocksBefore), input(visible), input(draws),
                pyramid.input(), input(view.quads), input(quadsOut), view.faces != null ? input(view.faces) : null};
        cull(commands, 0, opaqueRuns);
        waiting = true;
    }

    private void describe(ByteBuffer out, int at, View view, int runsNow) {
        boolean first = at == 0;
        view.rotation.get(at, out);
        int x = (int) Math.floor(view.camera.x);
        int y = (int) Math.floor(view.camera.y);
        int z = (int) Math.floor(view.camera.z);
        out.position(at + 64);
        out.putInt(x).putInt(y).putInt(z).putInt(first ? 1 : 2);
        out.putFloat((float) (x - view.camera.x)).putFloat((float) (y - view.camera.y)).putFloat((float) (z - view.camera.z)).putFloat(0);
        out.putInt(x >> 4).putInt(y >> 4).putInt(z >> 4).putInt(view.range != VanillaMask.Range.CHUNKS ? view.renderDistance * 16 : -view.renderDistance);
        out.putInt(view.mask.size() - 1).putInt(view.mask.words()).putInt(view.mask.minSectionY()).putInt(view.range == VanillaMask.Range.SPHERE ? 2 : 1);
        describePicture(out);
        out.putInt(runsNow).putInt(listCount).putInt((first ? 0 : KNOWN_DEPTH) | (pack ? PACK : 0)).putInt(0);
    }

    private void describePicture(ByteBuffer out) {
        out.putFloat(width).putFloat(height).putFloat(pack ? PACK_JITTER : 0.5f).putFloat(DepthPyramid.levels(width, height));
    }

    private static ComputeShaders.Input input(GpuBuffer buffer) {
        return ComputeShaders.Input.of(buffer.slice());
    }

    private StorageBuffer atLeast(StorageBuffer buffer, int usage, long bytes) {
        if (buffer != null && buffer.size() >= bytes) {
            return buffer;
        }
        if (buffer != null) {
            buffer.close();
        }
        return new StorageBuffer(access, usage, Math.max(1 << 12, bytes + bytes / 4 + 15 & ~15));
    }

    private void cull(VkCommandBuffer commands, int part, int runsNow) {
        inputs[1] = ComputeShaders.Input.of(frames.gpu().slice((long) part * FRAME_STRIDE, FRAME_BYTES));
        long set = shaders.inputs(inputs);
        VulkanAccess.barrier(commands);
        shaders.run(commands, cullClusters, set, Math.min(runsNow, ROW), (runsNow + ROW - 1) / ROW);
        VulkanAccess.barrier(commands);
        shaders.run(commands, sumBlocks, set, (runsNow + BLOCK - 1) / BLOCK, 1);
        VulkanAccess.barrier(commands);
        shaders.run(commands, sumTotal, set, 1, 1);
        VulkanAccess.barrier(commands);
        shaders.run(commands, listClusters, set, (runsNow + 63) / 64, 1);
        shaders.run(commands, listDraws, set, (listCount + 15) / 16, 1);
        VulkanAccess.barrier(commands);
        shaders.run(commands, cullQuads, set, draws, 4);
        VulkanAccess.barrier(commands);
        shaders.run(commands, sumQuadBlocks, set, draws, 20);
        VulkanAccess.barrier(commands);
        shaders.run(commands, sumQuadTotal, set, 1, 1);
        VulkanAccess.barrier(commands);
        shaders.run(commands, listQuads, set, draws, 4);
        shaders.run(commands, listQuadDraws, set, (listCount + 15) / 16, 1);
        VulkanAccess.barrier(commands);
        if (counted != null) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VK12.vkCmdCopyBuffer(commands, draws.vkBuffer(), ((VulkanGpuBuffer) counted).vkBuffer(),
                        VkBufferCopy.calloc(1, stack).dstOffset((long) part * GpuTimer.COUNT_BYTES).size(GpuTimer.COUNT_BYTES));
            }
            VulkanAccess.barrier(commands);
        }
    }

    // --- inside the render pass -------------------------------------------------------------------------------------------

    /**
     * Call once per frame, after everything from {@link #prepare} was drawn. Afterwards the lists contain what was missing.
     */
    void lookAgain(RenderPass pass) {
        if (!waiting) {
            return;
        }
        waiting = false;
        VulkanAccess.OpenPass open = access.open(pass);
        if (open == null) {
            throw new IllegalStateException("Unknown kind of render pass: " + pass.getClass().getName());
        }
        GpuTextureView depth = open.depth();
        VkCommandBuffer commands = access.commands();
        open.leave(commands);
        try {
            VulkanAccess.barrier(commands);
            if (depth.getWidth(0) != width || depth.getHeight(0) != height) {
                width = depth.getWidth(0);
                height = depth.getHeight(0);
                pyramid.resize(commands, width, height);
                inputs[PYRAMID] = pyramid.input();
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    ByteBuffer picture = stack.malloc(16);
                    describePicture(picture);
                    VK12.vkCmdUpdateBuffer(commands, ((VulkanGpuBuffer) frames.gpu()).vkBuffer(), FRAME_STRIDE + PICTURE_OFFSET, picture.flip());
                }
                VulkanAccess.barrier(commands);
            }
            pyramid.build(commands, depth);
            cull(commands, 1, runCount);
        } finally {
            open.enter(commands);
        }
    }

    boolean isEmpty() {
        return runCount == 0;
    }

    /** @return one indirect draw with all that is visible of a list */
    GpuBufferSlice draw(int list) {
        return draws.slice(DRAW_HEAD_BYTES + (long) list * DRAW_BYTES, 20);
    }

    VulkanGpuBuffer draws() {
        return draws;
    }

    /** @return where in {@link #draws} the number of mesh shader workgroups of a list is */
    static long meshDraw(int list) {
        return DRAW_HEAD_BYTES + (long) list * DRAW_BYTES + MESH_OFFSET;
    }

    GpuBuffer sections() {
        return sections.gpu();
    }

    /** The visible quads: for shader packs as vertices, otherwise two numbers each, their place and their section. */
    GpuBuffer quads() {
        return quadsOut;
    }

    @Override
    public void close() {
        pyramid.close();
        shaders.close();
        for (VulkanGpuBuffer buffer : new VulkanGpuBuffer[] {clusters, kept, keptCounts, before, blocksBefore, visible, draws, quadsOut}) {
            if (buffer != null) {
                buffer.close();
            }
        }
        sections.close();
        runs.close();
        lists.close();
        frames.close();
        MemoryUtil.memFree(upload);
    }
}
