package com.ashfall.lod.render;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.vk.ShaderCompiler;
import com.ashfall.lod.world.LodWorkers;
import com.ashfall.lod.world.LodVoxel;
import com.ashfall.lod.world.LodWorld;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Draws the {@link LodWorld} of one dimension. Lives on the render thread; only the meshes are built elsewhere.
 *
 * <p>The world is split into columns, 32 voxels wide at every detail level. Each frame the columns whose voxels are about
 * as large on screen as the configured quality are drawn, everything that is out of view is left out on the CPU, and the
 * rest goes to the GPU in a few indirect draws.
 */
final class LodRenderer implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/renderer");

    private static final int LEVELS = SectionKey.NUM_LEVELS;
    private static final int COMPACT_BYTES = 8;
    private static final int COMMAND_BYTES = 20;
    private static final int DRAW_DATA_BYTES = 16;
    private static final int FRAME_BYTES = 64 + 16 * 5;
    private static final int FIRST_BYTES = 8 << 20;
    /** Full detail at 1440p needs about half of it. When it is full, the detail is lowered evenly. */
    private static final long MOST_BYTES = Long.getLong("ashfall.lod.videoMemory", 1536) << 20;
    /** Meshes for shader packs are two and a half times as large per quad, and nearby ones cannot join quads. */
    private static final long MOST_PACK_BYTES = Long.getLong("ashfall.lod.videoMemory", 2048) << 20;
    private static final int UPLOAD_BYTES_PER_FRAME = 16 << 20;
    private static final long SELECT_INTERVAL_MS = 40;
    /** While the camera stands still and only meshes come in. */
    private static final long STILL_SELECT_INTERVAL_MS = 120;
    private static final long REBUILD_DELAY_MS = 250;
    /** Meshes that were not needed for this many selections are dropped. */
    private static final int KEEP_SELECTIONS = 1000;
    private static final int TINT_REFRESH_FRAMES = 200;
    /** Voxels narrower than this many pixels get simpler faces, see {@link MeshBuilder#FAR}. */
    private static final double PLAIN_PIXELS = 2;
    /** Meshes with cells, which the mask needs, are built this many blocks before they are needed. */
    private static final double MASK_MARGIN = 96;
    private static final short[] NO_GROUND = new short[0];
    /** Times its own width. */
    private static final int FAR_GROUND = 5;
    /** A camera that sees more than this much larger than usual is a zoom, and not the change of view while sprinting. */
    private static final double LEAST_ZOOM = 1.25;
    /** Blocks up to which caves are shown while the player is in one. */
    private static final double CAVE_REACH = 384;
    /** Blocks of ground that one may look through from inside. */
    private static final double TUNNEL_REACH = 192;
    private static final long CAVE_ENTER_MS = 500;
    private static final long CAVE_LEAVE_MS = 5000;

    private static final int LIST_OPAQUE_MASKED = 0;
    private static final int LIST_OPAQUE = 1;
    private static final int LIST_CUTOUT_MASKED = 2;
    private static final int LIST_CUTOUT = 3;
    private static final int LIST_TRANSLUCENT = 4;
    private static final int LIST_TRANSLUCENT_MASKED = 5;
    private static final int LISTS = 6;
    /** The list for the same quads where the game draws a part of the section itself. */
    private static final int[] MASKED_LIST = {0, LIST_OPAQUE_MASKED, 0, LIST_CUTOUT_MASKED, LIST_TRANSLUCENT_MASKED};

    private static final class Column {
        final int level;
        final int x;
        final int z;
        ColumnMesh.Section[] sections = new ColumnMesh.Section[0];
        short[] ground = NO_GROUND;
        int start;
        int count;
        /** The same mesh in groups, if the graphics card chooses what to draw. */
        @Nullable Clusters clusters;
        int firstCluster;
        boolean ready;
        /** How the mesh was built, see {@link MeshBuilder}, and how it is wanted now. */
        int variant;
        int wantedVariant;
        /** Everything below this height is behind other terrain. */
        double hiddenBelow = Double.NEGATIVE_INFINITY;
        boolean building;
        /** Time of the first change that the mesh does not show yet, 0 if it is up to date. */
        long changedAt;
        int lastNeeded;
        double distance;
        /** Selection in which it was last chosen to be drawn. */
        int lastDrawn;
        /**
         * Bit per horizontal direction, from {@link BlockFaces#SOUTH} on: the neighbour there is drawn in finer detail. From bit 4
         * on: it shows caves that this one leaves out.
         */
        int skirts;

        Column(int level, int x, int z) {
            this.level = level;
            this.x = x;
            this.z = z;
        }
    }

    /** Ways to draw the LOD. All look the same, they are only there to compare their speed. */
    enum Way {
        BEST("in the best way that the graphics card knows"),
        NO_MESH("without mesh shaders"),
        /** As on OpenGL. */
        SIMPLE("without letting the graphics card leave out what is hidden");

        final String description;

        Way(String description) {
            this.description = description;
        }
    }

    static volatile Way way = Way.BEST;

    private record Finished(Column column, ColumnMesh mesh, @Nullable Clusters clusters, int variant) {}

    private record Wish(Column column, double priority) {}

    private final LodWorld world;
    private final LodWorkers workers;
    private final LodConfig config;
    private final BlockStateModelSet models;
    private final boolean fillLeaves;
    private final BlockTable blocks;
    private final MeshBuilder mesher;
    /** Set while a shader pack is active: how its shaders want the LOD. */
    private final @Nullable ShaderPacks.Look look;
    private final @Nullable PackDraws packDraws;
    private final BiomeTints tints;

    @SuppressWarnings("unchecked")
    private final Long2ObjectOpenHashMap<Column>[] columns = new Long2ObjectOpenHashMap[LEVELS];
    private final Set<Long> changes = ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<Finished> finished = new ConcurrentLinkedQueue<>();
    private final AtomicInteger building = new AtomicInteger();
    private volatile boolean closed;

    /** Lets the graphics card choose what to draw. {@code null} where that is not possible. */
    private final @Nullable GpuCulling culling;
    /** Whether that is used in the current frame. */
    private boolean culled;
    /** Draws what it chose with mesh shaders. {@code null} where there are none. */
    private @Nullable MeshDraws meshes;
    private boolean meshed;
    private final long mostBufferBytes;
    private final @Nullable VulkanAccess vulkan;
    private final QuadArena arena;
    private GpuBuffer quads;
    /** One byte per quad, see {@link ColumnMesher}. {@code null} for shader packs, whose vertices contain it. */
    private @Nullable GpuBuffer corners;
    private int mostQuads;
    private final int bytesPerQuad;
    private final TileAtlas atlas;
    private int[] faceData = new int[256 * BlockFaces.COUNT];
    private final GrowingBuffer faces;
    private final GrowingBuffer biomes;
    private final GrowingBuffer maskBits;
    private final GrowingBuffer drawData = new GrowingBuffer("Ashfall LOD sections", GpuBuffer.USAGE_VERTEX, 1 << 16);
    private final GrowingBuffer commands = new GrowingBuffer("Ashfall LOD draws", GpuBuffer.USAGE_INDIRECT_PARAMETERS, 1 << 16);
    private final GrowingBuffer frameData = new GrowingBuffer("Ashfall LOD frame", GpuBuffer.USAGE_UNIFORM, FRAME_BYTES);
    private VanillaMask mask;
    private ByteBuffer upload = MemoryUtil.memAlloc(1 << 20);

    private List<Column> selected = new ArrayList<>();
    private final List<Wish> wishes = new ArrayList<>();
    private int selection;
    private long lastSelection;
    private boolean selectAgain = true;
    private Vec3 selectedFrom = Vec3.ZERO;
    private final Matrix4f selectedView = new Matrix4f();
    private FrustumIntersection frustum = new FrustumIntersection();
    /** Pixels that one block covers at a distance of one block, without and with the current zoom. */
    private double pixels;
    private double zoomedPixels;
    private double maskRange;
    /** More than 1 while the meshes of the wanted detail do not fit into the memory: all levels start this much closer. */
    private double coarser = 1;
    private long lastCoarser;
    private final Horizon horizon = new Horizon();
    private Vec3 horizonFrom = Vec3.ZERO;
    private int horizonSelection = -1;
    private boolean horizonAgain;
    private boolean inCave;
    /** Since when the light at the camera says the opposite of {@link #inCave}, 0 if it does not. */
    private long caveChange;
    private final Timing timing = new Timing();
    private int frame;
    private int[] lastTints = new int[0];

    /** Triples of first quad, quad count and index of the draw data. */
    private final IntArrayList[] lists = new IntArrayList[LISTS];
    private final int[] listStart = new int[LISTS];
    private int drawnSections;
    private int drawnQuads;
    private boolean prepared;
    private @Nullable GpuTimer timer;

    /** @param look the wishes of the active shader pack, {@code null} without one */
    LodRenderer(LodWorld world, LodWorkers workers, LodConfig config, Minecraft minecraft, @Nullable ShaderPacks.Look look, @Nullable VulkanAccess vulkan) {
        this.look = look;
        this.vulkan = vulkan;
        this.culling = vulkan != null ? startCulling(vulkan, look != null) : null;
        this.mostBufferBytes = culling != null ? vulkan.mostBufferBytes() : 0;
        // The shaders of packs are made for the usual way.
        this.meshes = culling != null && look == null ? MeshDraws.create(vulkan) : null;
        this.faces = createBuffer("Ashfall LOD faces");
        this.biomes = createBuffer("Ashfall LOD biome colours");
        this.maskBits = createBuffer("Ashfall LOD mask");
        this.packDraws = look != null ? new PackDraws() : null;
        this.bytesPerQuad = look != null ? PackMesher.QUAD_INTS * 4 : COMPACT_BYTES;
        this.atlas = new TileAtlas(look != null);
        this.tints = new BiomeTints(minecraft.level);
        this.world = world;
        this.workers = workers;
        this.config = config;
        this.models = minecraft.getModelManager().getBlockStateModelSet();
        this.fillLeaves = config.isEnableLeafHoleFill();
        BlockBaker baker = new BlockBaker(models, minecraft.getModelManager().getFluidStateModelSet(), minecraft.getBlockColors(), tints,
                fillLeaves);
        this.blocks = new BlockTable(world.palette(), baker, look != null);
        int seaLevel = minecraft.level.getSeaLevel();
        ColumnMesher compact = new ColumnMesher(world, blocks, seaLevel);
        if (look != null) {
            CardinalLighting light = look.shaded() ? minecraft.level.cardinalLighting() : new CardinalLighting(1f, 1f, 1f, 1f, 1f, 1f);
            this.mesher = new PackMesher(compact, blocks, world.palette(), tints, look,
                    new float[] {light.up(), light.down(), light.south(), light.north(), light.east(), light.west()}, seaLevel);
        } else {
            this.mesher = compact;
        }
        for (int i = 0; i < LEVELS; i++) {
            columns[i] = new Long2ObjectOpenHashMap<>();
        }
        for (int i = 0; i < LISTS; i++) {
            lists[i] = new IntArrayList();
        }
        this.mostQuads = look != null ? (int) (MOST_PACK_BYTES / bytesPerQuad)
                : (int) Math.min(MOST_BYTES / bytesPerQuad, RenderSystem.getDevice().getDeviceInfo().limits().maxTexelBufferElements());
        this.arena = new QuadArena(Math.min(FIRST_BYTES / COMPACT_BYTES, mostQuads));
        this.quads = createQuadBuffer(arena.capacity());
        this.corners = look == null ? createCornerBuffer(arena.capacity()) : null;
        world.setListener((level, x, z) -> changes.add(SectionKey.pack(level, x, 0, z)));
    }

    private static @Nullable GpuCulling startCulling(VulkanAccess vulkan, boolean pack) {
        try (ShaderCompiler compiler = new ShaderCompiler()) {
            return new GpuCulling(vulkan, compiler, pack);
        } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.warn("The graphics card cannot choose which LOD is visible, so more than that is drawn", e);
            return null;
        }
    }

    private GrowingBuffer createBuffer(String name) {
        return new GrowingBuffer(name, GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, 4096, culling != null ? vulkan : null);
    }

    private GpuBuffer createQuadBuffer(int capacity) {
        if (culling != null) {
            return new StorageBuffer(vulkan, look != null ? GpuBuffer.USAGE_VERTEX : GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, (long) capacity * bytesPerQuad);
        }
        return RenderSystem.getDevice().createBuffer(() -> "Ashfall LOD quads",
                (look != null ? GpuBuffer.USAGE_VERTEX : GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER) | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, (long) capacity * bytesPerQuad);
    }

    private GpuBuffer createCornerBuffer(int capacity) {
        if (culling != null) {
            return new StorageBuffer(vulkan, GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, room(capacity));
        }
        return RenderSystem.getDevice().createBuffer(() -> "Ashfall LOD corners",
                GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, capacity);
    }

    LodWorld world() {
        return world;
    }

    /** @return whether this renderer still fits the loaded resource packs and settings */
    boolean matches(LodWorld current, Minecraft minecraft, @Nullable ShaderPacks.Look currentLook) {
        return world == current && models == minecraft.getModelManager().getBlockStateModelSet()
                && fillLeaves == config.isEnableLeafHoleFill()
                && (look == null ? currentLook == null : look.same(currentLook));
    }

    void chunkUnloaded(int chunkX, int chunkZ) {
        if (mask != null) {
            mask.clear(chunkX, chunkZ);
        }
    }

    // --- per frame, before the render pass ------------------------------------------------------------------------

    void prepare(LevelRenderer levelRenderer, CameraRenderState camera, OptionsRenderState options, ClientLevel level, VanillaMask.Range range) {
        frame++;
        prepared = false;
        timing.start();
        collectChanges();
        uploadFinished();
        uploadLooks();
        timing.step(Timing.UPLOAD);
        // A little wider than the view, because view bobbing and damage tilt are not part of this matrix.
        frustum = new FrustumIntersection(new Matrix4f().scaling(0.93f, 0.93f, 1f)
                .mul(camera.projectionMatrix).mul(camera.viewRotationMatrix), false);
        maskRange = (VanillaMask.radius(options.renderDistance) + 1) * 16.0 * Math.sqrt(2) + 8;
        lookForCave(level, camera.pos);
        select(camera);
        timing.step(Timing.SELECT);
        updateMask(levelRenderer, camera.pos, options.renderDistance, level);
        timing.step(Timing.MASK);
        findHidden(camera.pos);
        timing.step(Timing.HORIZON);
        // Some drivers only let such shaders have the start of a large buffer.
        boolean readable = quads.size() <= mostBufferBytes;
        culled = culling != null && way != Way.SIMPLE && readable;
        meshed = culled && meshes != null && way == Way.BEST;
        buildDraws(camera, options.renderDistance, range);
        timing.step(Timing.DRAWS);
        if (timer != null && timer.nextFrame()) {
            timer.close();
            timer = null;
        }
        if (drawnSections == 0) {
            return;
        }
        mark(null, GpuTimer.PREPARE);
        GpuBuffer counts = timer != null ? timer.counts() : null;
        if (culled) {
            GpuCulling.View view = new GpuCulling.View(camera.viewRotationMatrix, camera.pos, mask, options.renderDistance, range, maskBits.gpu(), quads,
                    look == null ? faces.gpu() : null);
            if (packDraws != null) {
                packDraws.prepareGroups(culling, view, counts);
            } else {
                culling.prepare(List.of(lists), LIST_TRANSLUCENT, drawnQuads, view, counts);
                RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(GpuCulling.INSTANCE_QUADS * 6);
                uploadFrame(camera, options.renderDistance, level, range);
            }
        } else if (packDraws != null) {
            packDraws.upload(camera.viewRotationMatrix, camera.pos);
        } else {
            uploadDraws();
            uploadFrame(camera, options.renderDistance, level, range);
        }
        mark(null, GpuTimer.PREPARED);
        timing.step(Timing.UPLOAD);
        prepared = true;
    }

    /** @param done is told how long the graphics card takes for the LOD, about a second from now */
    void measure(int frames, Consumer<String> done) {
        if (timer == null) {
            timer = new GpuTimer(frames, culled, meshed ? "with mesh shaders" : culled ? "without mesh shaders" : "in the simple way", done);
        }
    }

    private void mark(@Nullable RenderPass pass, int point) {
        if (timer != null) {
            if (pass != null) {
                timer.mark(pass, point);
            } else {
                timer.mark(point);
            }
        }
    }

    private void collectChanges() {
        long now = System.currentTimeMillis();
        for (Long key : changes) {
            changes.remove(key);
            Column column = columns[SectionKey.level(key)].get(columnKey(SectionKey.x(key), SectionKey.z(key)));
            if (column != null && column.changedAt == 0) {
                column.changedAt = now;
            }
            selectAgain = true;
        }
    }

    private void uploadFinished() {
        int bytes = 0;
        Finished next;
        while (bytes < UPLOAD_BYTES_PER_FRAME && (next = finished.poll()) != null) {
            Column column = next.column;
            ColumnMesh mesh = next.mesh;
            column.building = false;
            int start = 0;
            if (mesh.count() > 0) {
                start = allocate(mesh.count());
                if (start < 0) {
                    // No room even after dropping unused meshes: keep the old one and try again later.
                    column.changedAt = System.currentTimeMillis() + 1000;
                    saveMemory();
                    continue;
                }
                int size = mesh.count() * bytesPerQuad;
                if (upload.capacity() < size) {
                    MemoryUtil.memFree(upload);
                    upload = MemoryUtil.memAlloc(size + size / 2);
                }
                upload.clear().order(ByteOrder.nativeOrder());
                upload.asIntBuffer().put(mesh.quads(), 0, size / 4);
                upload.limit(size);
                RenderSystem.getDevice().createCommandEncoder()
                        .writeToBuffer(quads.slice((long) start * bytesPerQuad, size), upload);
                if (corners != null) {
                    upload.clear();
                    upload.put(0, mesh.corners(), 0, mesh.count()).limit(room(mesh.count()));
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(corners.slice(start, room(mesh.count())), upload);
                }
                bytes += size;
            }
            release(column);
            if (next.clusters != null && mesh.count() > 0) {
                column.clusters = next.clusters;
                column.firstCluster = culling.add(next.clusters, start);
            }
            column.sections = mesh.sections();
            column.ground = mesh.ground();
            column.variant = next.variant;
            horizonAgain = true;
            column.start = start;
            column.count = mesh.count();
            column.ready = true;
            selectAgain = true;
        }
    }

    /** The game puts uploads one right after the other, and a picture that follows has to start at a multiple of four bytes. */
    private static int room(int count) {
        return count + 3 & ~3;
    }

    private int allocate(int quadCount) {
        int count = room(quadCount);
        int start = arena.allocate(count);
        while (start < 0 && arena.capacity() < mostQuads) {
            grow((int) Math.min(mostQuads, Math.max(arena.capacity() * (look != null ? 3L : 4L) / 2, arena.capacity() + (long) count)));
            start = arena.allocate(count);
        }
        if (start < 0 && dropUnused(1)) {
            start = arena.allocate(count);
        }
        return start;
    }

    /** Lets all detail levels start a little closer, so that the detail that fits goes where the player is. */
    private void saveMemory() {
        long now = System.currentTimeMillis();
        if (now - lastCoarser > 1000) {
            lastCoarser = now;
            coarser = Math.min(coarser * 1.15, 16);
            selectAgain = true;
        }
    }

    /** Takes that back when there is room again, for instance after the player went somewhere else. */
    private void useMemory(long now) {
        if (coarser > 1 && now - lastCoarser > 5000 && arena.used() < mostQuads * 0.7) {
            lastCoarser = now;
            coarser = Math.max(1, coarser / 1.05);
            selectAgain = true;
        }
    }

    private void grow(int capacity) {
        GpuBuffer larger = null;
        GpuBuffer largerCorners = null;
        try {
            larger = createQuadBuffer(capacity);
            largerCorners = corners != null ? createCornerBuffer(capacity) : null;
        } catch (RuntimeException e) {
            if (larger != null) {
                larger.close();
            }
            LOGGER.warn("No memory for more than {} MB of LOD, distant terrain keeps less detail", (long) arena.capacity() * bytesPerQuad >> 20, e);
            mostQuads = arena.capacity();
            return;
        }
        long used = (long) arena.capacity() * bytesPerQuad;
        RenderSystem.getDevice().createCommandEncoder().copyToBuffer(quads.slice(0, used), larger.slice(0, used));
        quads.close();
        quads = larger;
        if (corners != null) {
            RenderSystem.getDevice().createCommandEncoder().copyToBuffer(corners.slice(0, arena.capacity()), largerCorners.slice(0, arena.capacity()));
            corners.close();
            corners = largerCorners;
        }
        arena.grow(capacity);
    }

    private void release(Column column) {
        if (column.count > 0) {
            arena.release(column.start, room(column.count));
            column.count = 0;
        }
        if (column.clusters != null) {
            culling.remove(column.firstCluster, column.clusters.count());
            column.clusters = null;
        }
        column.sections = new ColumnMesh.Section[0];
        column.ground = NO_GROUND;
        column.ready = false;
    }

    private boolean dropUnused(int selections) {
        boolean dropped = false;
        for (Long2ObjectOpenHashMap<Column> level : columns) {
            var it = level.values().iterator();
            while (it.hasNext()) {
                Column column = it.next();
                if (selection - column.lastNeeded > selections && !column.building) {
                    dropped |= column.count > 0;
                    release(column);
                    it.remove();
                }
            }
        }
        return dropped;
    }

    private void uploadLooks() {
        List<BlockTable.FaceEntry> newFaces = blocks.takeNewFaces();
        atlas.add(blocks.takeNewTiles());
        if (look != null) {
            refreshPackColors();
            return;
        }
        if (!newFaces.isEmpty()) {
            // Blocks count up from 0 and their variants from the middle, so there are two places with something new.
            int variants = LodVoxel.MAX_MODELS * BlockFaces.COUNT;
            int[] from = {Integer.MAX_VALUE, Integer.MAX_VALUE};
            int[] to = {0, 0};
            for (BlockTable.FaceEntry entry : newFaces) {
                int part = entry.index() < variants ? 0 : 1;
                from[part] = Math.min(from[part], entry.index());
                to[part] = Math.max(to[part], entry.index() + 1);
                if (entry.index() >= faceData.length) {
                    faceData = Arrays.copyOf(faceData, Math.max(entry.index() + 1, faceData.length * 2));
                }
                faceData[entry.index()] = entry.data();
            }
            faces.upload(faceData, from[0], to[0]);
            faces.upload(faceData, from[1], to[1]);
        }
        if (!newFaces.isEmpty() || frame % TINT_REFRESH_FRAMES == 1) {
            // Repeated now and then, because some mods change biome colours over time.
            int[] table = tints.table(world.palette());
            if (!Arrays.equals(table, lastTints)) {
                lastTints = table;
                writeInts(biomes, table);
            }
        }
    }

    /** With shader packs the biome colours are part of the meshes, so these are built again when a mod changes a colour. */
    private void refreshPackColors() {
        if (frame % TINT_REFRESH_FRAMES != 1) {
            return;
        }
        int[] table = tints.table(world.palette());
        boolean changed = false;
        for (int i = 0; i < Math.min(table.length, lastTints.length); i++) {
            // White is what a colour was before anything asked for it.
            changed |= table[i] != lastTints[i] && lastTints[i] != -1;
        }
        lastTints = table;
        if (!changed) {
            return;
        }
        ((PackMesher) mesher).forgetColors();
        long now = System.currentTimeMillis();
        for (Long2ObjectOpenHashMap<Column> level : columns) {
            for (Column column : level.values()) {
                if (column.changedAt == 0) {
                    column.changedAt = now;
                }
            }
        }
        selectAgain = true;
    }

    private static void writeInts(GrowingBuffer buffer, int[] data) {
        ByteBuffer out = buffer.staging(data.length * 4);
        out.asIntBuffer().put(data);
        out.position(data.length * 4);
        buffer.upload();
    }

    // --- choice of detail -------------------------------------------------------------------------------------------

    private static long columnKey(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private Column column(int level, int x, int z) {
        long key = columnKey(x, z);
        Column column = columns[level].get(key);
        if (column == null) {
            column = new Column(level, x, z);
            columns[level].put(key, column);
        }
        return column;
    }

    private void select(CameraRenderState view) {
        Vec3 camera = view.pos;
        Minecraft minecraft = Minecraft.getInstance();
        int height = minecraft.getWindow().getHeight();
        pixels = height / (2 * Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2));
        // The projection knows about every zoom, no matter where it comes from. Steps keep a smooth one from asking for
        // another detail in every frame.
        double zoom = Math.abs(view.projectionMatrix.m11()) * height / 2 / pixels;
        zoom = zoom < LEAST_ZOOM ? 1 : Math.pow(2, Math.ceil(Math.log(zoom) / Math.log(2) * 2) / 2);
        boolean zoomChanged = pixels * zoom != zoomedPixels;
        zoomedPixels = pixels * zoom;

        long now = System.currentTimeMillis();
        useMemory(now);
        boolean moved = zoomChanged || camera.distanceToSqr(selectedFrom) > 9 || zoom > 1 && !view.viewRotationMatrix.equals(selectedView, 0.01f);
        if (now - lastSelection < (moved ? SELECT_INTERVAL_MS : selectAgain ? STILL_SELECT_INTERVAL_MS : 500)) {
            return;
        }
        lastSelection = now;
        selectAgain = false;
        selectedFrom = camera;
        selectedView.set(view.viewRotationMatrix);
        selection++;
        selected = new ArrayList<>(selected.size() + 64);
        wishes.clear();
        // Distance at which one block covers as many pixels as a voxel may cover, divided by the pixels at distance 1.
        double detail = SectionKey.SECTION_SIZE / config.getLodSectionPixels() / coarser;
        double range = config.getLodRenderDistanceChunks() * 16.0;
        int top = LEVELS - 1;
        int span = SectionKey.SECTION_SIZE << top;
        int cameraX = Math.floorDiv((int) Math.floor(camera.x), span);
        int cameraZ = Math.floorDiv((int) Math.floor(camera.z), span);
        int reach = (int) Math.ceil(range / span);
        // From near to far: no line of sight ever crosses a later area before an earlier one.
        for (int ring = 0; ring <= reach * 2; ring++) {
            for (int dx = -Math.min(ring, reach); dx <= Math.min(ring, reach); dx++) {
                int dz = ring - Math.abs(dx);
                if (dz > reach) {
                    continue;
                }
                visit(top, cameraX + dx, cameraZ + dz, camera, detail, range, now);
                if (dz > 0) {
                    visit(top, cameraX + dx, cameraZ - dz, camera, detail, range, now);
                }
            }
        }
        findSkirts();
        startBuilds(now);
        if (selection % 64 == 0) {
            dropUnused(KEEP_SELECTIONS);
        }
    }

    private void findSkirts() {
        for (Column column : selected) {
            column.lastDrawn = selection;
        }
        for (Column column : selected) {
            column.skirts = skirt(column, 0, 1) | skirt(column, 0, -1) << 1 | skirt(column, 1, 0) << 2 | skirt(column, -1, 0) << 3;
        }
    }

    /** @return bit 0: finer detail in this direction, bit 4: caves in this direction */
    private int skirt(Column column, int dx, int dz) {
        int x = column.x + dx;
        int z = column.z + dz;
        for (int up = column.level; up < LEVELS; up++, x >>= 1, z >>= 1) {
            Column next = columns[up].get(columnKey(x, z));
            if (next != null && next.lastDrawn == selection) {
                return (next.variant & MeshBuilder.CAVES) != 0 && (column.variant & MeshBuilder.CAVES) == 0 ? 1 << 4 : 0;
            }
        }
        return column.level > 0 ? 1 | 1 << 4 : 0;
    }

    private static double distance(int level, int x, int z, Vec3 camera) {
        double span = SectionKey.SECTION_SIZE << level;
        double dx = Math.max(0, Math.max(x * span - camera.x, camera.x - (x + 1) * span));
        double dz = Math.max(0, Math.max(z * span - camera.z, camera.z - (z + 1) * span));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** @return the number of the quarter of an area that is closest to the camera. The one on the other side is 3 - that. */
    private static int nearestChild(int level, int x, int z, Vec3 camera) {
        double half = SectionKey.SECTION_SIZE << level - 1;
        return (camera.x >= (x * 2 + 1) * half ? 1 : 0) | (camera.z >= (z * 2 + 1) * half ? 2 : 0);
    }

    /** Adds the best available meshes for an area, from near to far. Returns whether the whole area is covered. */
    private boolean visit(int level, int x, int z, Vec3 camera, double detail, double range, long now) {
        long present = world.columnBlocks(level, x, z);
        if (present == 0) {
            return true;
        }
        double distance = distance(level, x, z, camera);
        if (distance > range) {
            return true;
        }
        int span = SectionKey.SECTION_SIZE << level;
        double bottom = (double) world.baseSectionY(level) * span;
        double top = bottom + (double) (64 - Long.numberOfLeadingZeros(present)) * span;
        double seen = Math.hypot(distance, Math.max(0, camera.y - top));
        boolean inView = frustum.testAab((float) (x * (double) span - camera.x), (float) (bottom - camera.y), (float) (z * (double) span - camera.z),
                (float) ((x + 1) * (double) span - camera.x), (float) (top - camera.y), (float) ((z + 1) * (double) span - camera.z));
        // What a zoom does not show keeps the usual detail.
        double scale = inView ? zoomedPixels : pixels;
        if (level == 0 || seen >= detail * scale * (1 << level)) {
            Column column = column(level, x, z);
            want(column, distance, seen, inView, scale, now);
            if (column.ready) {
                add(column);
                return true;
            }
            return level > 0 && addChildren(level, x, z, camera);
        }
        int mark = selected.size();
        boolean complete = true;
        int near = nearestChild(level, x, z, camera);
        for (int i = 0; i < 4; i++) {
            int child = near ^ i;
            complete &= visit(level - 1, x * 2 + (child & 1), z * 2 + (child >> 1), camera, detail, range, now);
        }
        if (complete) {
            return true;
        }
        // Until all finer meshes are there, the coarse one stands in for the whole area.
        Column column = column(level, x, z);
        want(column, distance, seen / 4, inView, scale, now);
        if (!column.ready) {
            return false;
        }
        while (selected.size() > mark) {
            selected.removeLast();
        }
        add(column);
        return true;
    }

    private boolean addChildren(int level, int x, int z, Vec3 camera) {
        int mark = selected.size();
        int near = nearestChild(level, x, z, camera);
        for (int i = 0; i < 4; i++) {
            int childX = x * 2 + ((near ^ i) & 1);
            int childZ = z * 2 + ((near ^ i) >> 1);
            if (world.columnBlocks(level - 1, childX, childZ) == 0) {
                continue;
            }
            Column child = columns[level - 1].get(columnKey(childX, childZ));
            if (child == null || !child.ready) {
                while (selected.size() > mark) {
                    selected.removeLast();
                }
                return false;
            }
            child.distance = distance(level - 1, childX, childZ, camera);
            child.lastNeeded = selection;
            add(child);
        }
        return true;
    }

    private void add(Column column) {
        selected.add(column);
    }

    private void want(Column column, double distance, double seen, boolean inView, double scale, long now) {
        column.distance = distance;
        column.lastNeeded = selection;
        column.wantedVariant = variant(column, distance, scale);
        if (column.building) {
            return;
        }
        double priority = inView ? seen : seen * 2 + 64;
        if (!column.ready) {
            wishes.add(new Wish(column, priority));
        } else if (column.variant != column.wantedVariant) {
            wishes.add(new Wish(column, priority + 64));
        } else if (column.changedAt != 0 && now - column.changedAt > REBUILD_DELAY_MS << column.level) {
            // Large areas change all the time while chunks come in, and it can hardly be seen there.
            wishes.add(new Wish(column, priority + 256));
        }
    }

    private int variant(Column column, double distance, double scale) {
        int caves = inCave && column.level == 0 && distance < CAVE_REACH ? MeshBuilder.CAVES : 0;
        if (look == null) {
            return caves;
        }
        double near = Math.max(scale * (1 << column.level) / PLAIN_PIXELS, maskRange + MASK_MARGIN);
        if (column.ready && (column.variant & MeshBuilder.FAR) == 0) {
            // Going back and forth at the border does not build it again every time.
            near = near * 1.1 + 32;
        }
        return distance >= near ? caves | MeshBuilder.FAR : caves;
    }

    /** Caves without daylight are only worth their many faces when the player is in one. */
    private void lookForCave(ClientLevel level, Vec3 camera) {
        boolean dark = level.dimensionType().hasSkyLight() && level.getBrightness(LightLayer.SKY, BlockPos.containing(camera)) == 0;
        long now = System.currentTimeMillis();
        if (dark == inCave) {
            caveChange = 0;
        } else if (caveChange == 0) {
            caveChange = now;
        } else if (now - caveChange > (dark ? CAVE_ENTER_MS : CAVE_LEAVE_MS)) {
            inCave = dark;
            caveChange = 0;
            selectAgain = true;
        }
    }

    private void startBuilds(long now) {
        int room = workers.threadCount() * 8 - building.get();
        if (room <= 0 || wishes.isEmpty()) {
            selectAgain |= !wishes.isEmpty();
            return;
        }
        wishes.sort(Comparator.comparingDouble(Wish::priority));
        int started = Math.min(room, wishes.size());
        for (int i = 0; i < started; i++) {
            Column column = wishes.get(i).column;
            if (column.changedAt > now) {
                continue;
            }
            int variant = column.wantedVariant;
            column.building = true;
            column.changedAt = 0;
            building.incrementAndGet();
            workers.submitMesh(wishes.get(i).priority, () -> {
                try {
                    if (!closed) {
                        ColumnMesh mesh = mesher.build(column.level, column.x, column.z, variant);
                        Clusters clusters = culling != null ? Clusters.of(mesh, column.level, column.x, column.z, look != null) : null;
                        finished.add(new Finished(column, mesh, clusters, variant));
                    }
                } finally {
                    building.decrementAndGet();
                }
            });
        }
        selectAgain |= started < wishes.size();
    }

    // --- draws ------------------------------------------------------------------------------------------------------

    private void updateMask(LevelRenderer levelRenderer, Vec3 camera, int renderDistance, ClientLevel level) {
        int radius = VanillaMask.radius(renderDistance);
        if (mask == null || !mask.fits(level, radius)) {
            mask = new VanillaMask(level, radius);
        }
        mask.scan(level, levelRenderer, (int) Math.floor(camera.x) >> 4, (int) Math.floor(camera.z) >> 4, radius);
        if ((look == null || culling != null) && mask.takeChanged()) {
            writeInts(maskBits, mask.bits());
        }
    }

    /** Finds out what is behind hills or under the ground. Only needed again when the camera or the terrain changed. */
    private void findHidden(Vec3 camera) {
        if (horizonSelection == selection && !horizonAgain && camera.equals(horizonFrom)) {
            return;
        }
        horizonSelection = selection;
        horizonAgain = false;
        horizonFrom = camera;
        if (!findHidden(camera, false)) {
            findHidden(camera, true);
        }
    }

    /**
     * @param inside the camera is in a cave or a tunnel. One may look out through a hole in the ground, so only ground that is
     *               further away than such a hole hides anything, and nothing close is hidden.
     * @return whether that was right
     */
    private boolean findHidden(Vec3 camera, boolean inside) {
        horizon.reset(camera.x, camera.y, camera.z);
        for (Column column : selected) {
            double span = SectionKey.SECTION_SIZE << column.level;
            column.hiddenBelow = inside && column.distance < CAVE_REACH ? Double.NEGATIVE_INFINITY
                    : horizon.hiddenBelow(column.x * span, column.z * span, span);
            if (column.ground.length == 0 || inside && column.distance < TUNNEL_REACH) {
                continue;
            }
            // From far away the lowest ground of a larger part is exact enough, and that is most of the work.
            int join = column.distance > span * FAR_GROUND * 2 ? ColumnMesh.GROUND_CELLS : column.distance > span * FAR_GROUND ? ColumnMesh.GROUND_CELLS / 2 : 1;
            double cell = span / ColumnMesh.GROUND_CELLS;
            for (int z = 0; z < ColumnMesh.GROUND_CELLS; z += join) {
                for (int x = 0; x < ColumnMesh.GROUND_CELLS; x += join) {
                    short height = lowest(column.ground, x, z, join);
                    if (height != Horizon.NO_GROUND && horizon.add(column.x * span + x * cell, column.z * span + z * cell, cell * join, height) && !inside) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static short lowest(short[] ground, int x, int z, int edge) {
        short lowest = Short.MAX_VALUE;
        for (int dz = 0; dz < edge; dz++) {
            for (int dx = 0; dx < edge; dx++) {
                lowest = (short) Math.min(lowest, ground[(z + dz) * ColumnMesh.GROUND_CELLS + x + dx]);
            }
        }
        return lowest;
    }

    private void buildDraws(CameraRenderState camera, int renderDistance, VanillaMask.Range range) {
        for (IntArrayList list : lists) {
            list.clear();
        }
        drawnSections = 0;
        drawnQuads = 0;
        int most = countSections();
        ByteBuffer data = drawData.staging(most * DRAW_DATA_BYTES);
        if (culled) {
            culling.begin(most);
        }
        VanillaMask.View drawnByGame = mask.new View(camera.pos, renderDistance, range);
        if (packDraws != null) {
            packDraws.clear();
        }
        for (Column column : selected) {
            if (!column.ready || column.sections.length == 0) {
                continue;
            }
            int span = SectionKey.SECTION_SIZE << column.level;
            boolean masked = column.distance < maskRange;
            double minX = (double) column.x * span - camera.pos.x;
            double minZ = (double) column.z * span - camera.pos.z;
            double top = column.sections[column.sections.length - 1].top();
            if (top <= column.hiddenBelow || !frustum.testAab((float) minX, (float) (Math.max(column.sections[0].bottom(), column.hiddenBelow) - camera.pos.y), (float) minZ,
                    (float) (minX + span), (float) (top - camera.pos.y), (float) (minZ + span))) {
                continue;
            }
            for (int s = 0; s < column.sections.length; s++) {
                ColumnMesh.Section section = column.sections[s];
                if (section.top() <= column.hiddenBelow || !frustum.testAab((float) minX, (float) (section.bottom() - camera.pos.y), (float) minZ,
                        (float) (minX + span), (float) (section.top() - camera.pos.y), (float) (minZ + span))) {
                    continue;
                }
                double minY = (double) section.y() * span - camera.pos.y;
                int visible = masked ? 0x3F : visibleFaces(minX, minY, minZ, span);
                int first = column.start + section.first();
                if (packDraws != null) {
                    int towards = visibleFaces(minX, minY, minZ, span);
                    VanillaMask.View cut = masked ? drawnByGame : null;
                    if (culled ? packDraws.addGroups(culling, section, column.clusters.sections()[s], column.firstCluster, column.level, column.x, column.z, towards,
                            column.skirts, cut, column.hiddenBelow)
                            : packDraws.add(section, first, column.level, column.x, column.z, towards, column.skirts, cut)) {
                        drawnSections++;
                        drawnQuads = packDraws.quads();
                    }
                    continue;
                }
                int[] parts = culled ? column.clusters.sections()[s] : section.counts();
                if (culled) {
                    first = column.firstCluster + parts[0];
                }
                if (addSection(first, parts, culled ? 1 : 0, section.counts(), visible, column.skirts, masked)) {
                    if (culled) {
                        culling.section(column.x * span, section.y() * span, column.z * span, column.level, masked ? GpuCulling.MASKED : 0, column.hiddenBelow);
                    } else {
                        data.putInt(column.x * span).putInt(section.y() * span).putInt(column.z * span).putInt(column.level);
                    }
                    drawnSections++;
                }
            }
        }
    }

    /**
     * @param first    the first quad of the section, or its first group of quads for {@link GpuCulling}
     * @param parts    from {@code offset} on, the number of quads or groups of each kind, see {@link ColumnMesh#GROUPS}
     * @param quadsOf  the number of quads of each kind
     * @return whether any of it is drawn
     */
    private boolean addSection(int first, int[] parts, int offset, int[] quadsOf, int visible, int skirts, boolean masked) {
        boolean any = false;
        for (int group = 0; group < ColumnMesh.GROUPS; group++) {
            int count = parts[offset + group];
            if (count > 0) {
                int kind;
                boolean wanted = true;
                if (group < ColumnMesh.TRANSLUCENT_GROUP) {
                    kind = group < BlockFaces.COUNT ? LIST_OPAQUE : LIST_CUTOUT;
                    wanted = (visible >> group % BlockFaces.COUNT & 1) != 0;
                } else if (group < ColumnMesh.DARK_SKIRTS) {
                    kind = LIST_TRANSLUCENT;
                    wanted = group == ColumnMesh.TRANSLUCENT_GROUP || (skirts >> group - ColumnMesh.FLUID_SKIRTS & 1) != 0;
                } else {
                    kind = LIST_OPAQUE;
                    wanted = (skirts >> group - ColumnMesh.DARK_SKIRTS + 4 & 1) != 0;
                }
                if (wanted) {
                    addRun(lists[masked ? MASKED_LIST[kind] : kind], first, count);
                    drawnQuads += quadsOf[group];
                    any = true;
                }
            }
            first += count;
        }
        return any;
    }

    /** Adds to the last run if this one goes on where it ended. */
    private void addRun(IntArrayList list, int first, int count) {
        int last = list.size() - 3;
        if (last >= 0 && list.getInt(last + 2) == drawnSections && list.getInt(last) + list.getInt(last + 1) == first) {
            list.set(last + 1, list.getInt(last + 1) + count);
            return;
        }
        list.add(first);
        list.add(count);
        list.add(drawnSections);
    }

    private int countSections() {
        int count = 0;
        for (Column column : selected) {
            count += column.sections.length;
        }
        return count;
    }

    private static int visibleFaces(double minX, double minY, double minZ, int span) {
        return (minY < 0 ? 1 << BlockFaces.UP : 0)
                | (minY + span > 0 ? 1 << BlockFaces.DOWN : 0)
                | (minZ < 0 ? 1 << BlockFaces.SOUTH : 0)
                | (minZ + span > 0 ? 1 << BlockFaces.NORTH : 0)
                | (minX < 0 ? 1 << BlockFaces.EAST : 0)
                | (minX + span > 0 ? 1 << BlockFaces.WEST : 0);
    }

    private void uploadDraws() {
        drawData.upload();
        int total = 0;
        for (IntArrayList list : lists) {
            total += list.size() / 3;
        }
        ByteBuffer out = commands.staging(total * COMMAND_BYTES);
        int most = 0;
        int start = 0;
        for (int i = 0; i < LISTS; i++) {
            IntArrayList list = lists[i];
            listStart[i] = start;
            int count = list.size() / 3;
            start += count;
            for (int d = 0; d < count; d++) {
                // Opaque from near to far, translucent from far to near.
                int at = (i >= LIST_TRANSLUCENT ? count - 1 - d : d) * 3;
                int quadCount = list.getInt(at + 1);
                most = Math.max(most, quadCount);
                out.putInt(quadCount * 6).putInt(1).putInt(0).putInt(list.getInt(at) * 4).putInt(list.getInt(at + 2));
            }
        }
        commands.upload();
        RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(most * 6);
    }

    private void uploadFrame(CameraRenderState camera, int renderDistance, ClientLevel level, VanillaMask.Range range) {
        CardinalLighting light = level.cardinalLighting();
        ByteBuffer out = frameData.staging(FRAME_BYTES);
        Matrix4fc view = camera.viewRotationMatrix;
        Std140Builder.intoBuffer(out)
                .putMat4f(view)
                .putVec4(light.up(), light.down(), light.south(), light.north())
                .putVec4(light.east(), light.west(), Minecraft.getInstance().options.ambientOcclusion().get() ? ColumnMesher.CORNER_DARKNESS : 0f, 0f)
                .putIVec4((int) Math.floor(camera.pos.x) >> 4, (int) Math.floor(camera.pos.y) >> 4, (int) Math.floor(camera.pos.z) >> 4,
                        range != VanillaMask.Range.CHUNKS ? renderDistance * 16 : -renderDistance)
                .putIVec4(mask.size() - 1, mask.words(), mask.minSectionY(), range == VanillaMask.Range.SPHERE ? 2 : 1)
                .putIVec4(TileAtlas.PER_ROW, atlas.rows(), level.getSeaLevel(), 0);
        out.position(FRAME_BYTES);
        frameData.upload();
    }

    // --- inside the render pass --------------------------------------------------------------------------------------

    void drawOpaque(RenderPass pass, boolean improvedFog) {
        if (!prepared) {
            return;
        }
        if (meshed) {
            meshes.newFrame();
        }
        mark(pass, GpuTimer.SOLID);
        drawOpaqueLists(pass, improvedFog);
        mark(pass, GpuTimer.LOOK_AGAIN);
        if (culled) {
            culling.lookAgain(pass);
        }
        mark(pass, GpuTimer.LOOKED_AGAIN);
        if (culled) {
            drawOpaqueLists(pass, improvedFog);
        }
        mark(pass, GpuTimer.SOLID_DONE);
    }

    private void drawOpaqueLists(RenderPass pass, boolean improvedFog) {
        if (packDraws != null) {
            packDraws.drawOpaque(pass, culled ? culling.quads() : quads, atlas.view(), culled ? culling : null);
            return;
        }
        bind(pass, improvedFog);
        draw(pass, LodPipelines.Kind.OPAQUE, true, improvedFog, LIST_OPAQUE_MASKED);
        draw(pass, LodPipelines.Kind.OPAQUE, false, improvedFog, LIST_OPAQUE);
        draw(pass, LodPipelines.Kind.CUTOUT, true, improvedFog, LIST_CUTOUT_MASKED);
        draw(pass, LodPipelines.Kind.CUTOUT, false, improvedFog, LIST_CUTOUT);
    }

    void drawTranslucent(RenderPass pass, boolean improvedFog) {
        if (prepared) {
            mark(pass, GpuTimer.WATER);
            drawTranslucentLists(pass, improvedFog);
            mark(pass, GpuTimer.WATER_DONE);
        }
    }

    private void drawTranslucentLists(RenderPass pass, boolean improvedFog) {
        if (packDraws != null) {
            packDraws.drawTranslucent(pass, culled ? culling.quads() : quads, atlas.view(), culled ? culling : null);
            return;
        }
        if (lists[LIST_TRANSLUCENT].isEmpty() && lists[LIST_TRANSLUCENT_MASKED].isEmpty()) {
            return;
        }
        bind(pass, improvedFog);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, false, improvedFog, LIST_TRANSLUCENT);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, true, improvedFog, LIST_TRANSLUCENT_MASKED);
    }

    private void bind(RenderPass pass, boolean improvedFog) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setUniform("LodFrame", frameData.gpu().slice(0, FRAME_BYTES));
        pass.setUniform("LodQuads", quads.slice());
        pass.setUniform("LodCorners", corners.slice());
        pass.setUniform("LodFaces", faces.gpu().slice());
        pass.setUniform("LodBiomes", biomes.gpu().slice());
        pass.setUniform("LodMask", maskBits.gpu().slice());
        pass.setUniform("LodAtlas", atlas.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true));
        pass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        if (culled) {
            pass.setUniform("LodVisible", culling.quads().slice());
            pass.setUniform("LodSections", culling.sections().slice());
            pass.setUniform("LodDraws", culling.draws().slice());
        } else {
            pass.setVertexBuffer(0, drawData.gpu().slice());
        }
        pass.setIndexBuffer(indices.getBuffer(), indices.type());
        if (meshed) {
            // The game only knows its own pipelines. One of them has to be bound, so that it notices that it is gone afterwards.
            pass.setPipeline(RenderSystem.getCompiledPipeline(LodPipelines.get(LodPipelines.Kind.OPAQUE, false, improvedFog, true), pass.activeSubpass()));
            meshed = meshes.prepare(pass);
        }
    }

    private void draw(RenderPass pass, LodPipelines.Kind kind, boolean masked, boolean improvedFog, int list) {
        int count = lists[list].size() / 3;
        if (count == 0) {
            return;
        }
        if (meshed) {
            try {
                meshes.draw(pass, culling, list, kind, masked, improvedFog);
                return;
            } catch (RuntimeException | LinkageError e) {
                LOGGER.warn("This graphics card cannot use the mesh shaders of the LOD, so it is drawn without them", e);
                meshes.close();
                meshes = null;
                meshed = false;
            }
        }
        pass.setPipeline(RenderSystem.getCompiledPipeline(LodPipelines.get(kind, masked, improvedFog, culled), pass.activeSubpass()));
        if (culled) {
            pass.drawIndexedIndirect(culling.draw(list), 1);
            return;
        }
        if (RenderSystem.isMultidrawIndirectAvailable()) {
            int most = RenderSystem.getDevice().getDeviceInfo().limits().maxDrawIndirectDrawCount();
            for (int done = 0; done < count; done += most) {
                int part = Math.min(most, count - done);
                GpuBufferSlice slice = commands.gpu().slice((long) (listStart[list] + done) * COMMAND_BYTES, (long) part * COMMAND_BYTES);
                pass.drawIndexedIndirect(slice, part);
            }
            return;
        }
        for (int d = 0; d < count; d++) {
            // Without indirect draws the hardware may not support a first instance either, so the draw data is moved instead.
            int at = (list >= LIST_TRANSLUCENT ? count - 1 - d : d) * 3;
            pass.setVertexBuffer(0, drawData.gpu().slice((long) lists[list].getInt(at + 2) * DRAW_DATA_BYTES, DRAW_DATA_BYTES));
            pass.drawIndexed(lists[list].getInt(at + 1) * 6, 1, 0, lists[list].getInt(at) * 4, 0);
        }
    }

    // --- information ---------------------------------------------------------------------------------------------------

    String describe() {
        int meshes = 0;
        for (Long2ObjectOpenHashMap<Column> level : columns) {
            meshes += level.size();
        }
        return String.format(java.util.Locale.ROOT, "%d areas, %d sections, %.2fM faces in view | %d meshes, %d building, %d/%d MB | %d data steps waiting%s%s | %s",
                selected.size(), drawnSections, drawnQuads / 1.0E6, meshes, building.get(),
                (long) arena.used() * bytesPerQuad >> 20, (long) arena.capacity() * bytesPerQuad >> 20, world.pendingWork(),
                zoomedPixels > pixels ? String.format(java.util.Locale.ROOT, " | zoom %.1f", zoomedPixels / pixels) : "",
                coarser > 1 ? String.format(java.util.Locale.ROOT, " | detail reduced to %.0f%%, video memory is full", 100 / coarser) : "", timing);
    }

    /** @return the number of selected areas per detail level */
    int[] selectedPerLevel() {
        int[] out = new int[LEVELS];
        for (Column column : selected) {
            out[column.level]++;
        }
        return out;
    }

    boolean usesCulling() {
        return culling != null;
    }

    boolean forPack() {
        return look != null;
    }

    /** @return whether nothing is left to be built for the current view */
    boolean settled() {
        return building.get() == 0 && finished.isEmpty() && wishes.isEmpty() && changes.isEmpty() && world.pendingWork() == 0;
    }

    @Override
    public void close() {
        closed = true;
        world.setListener((level, x, z) -> {});
        finished.clear();
        quads.close();
        if (corners != null) {
            corners.close();
        }
        atlas.close();
        if (packDraws != null) {
            packDraws.close();
        }
        faces.close();
        biomes.close();
        maskBits.close();
        if (culling != null) {
            culling.close();
        }
        if (meshes != null) {
            meshes.close();
        }
        if (timer != null) {
            timer.close();
        }
        drawData.close();
        commands.close();
        frameData.close();
        MemoryUtil.memFree(upload);
    }
}
