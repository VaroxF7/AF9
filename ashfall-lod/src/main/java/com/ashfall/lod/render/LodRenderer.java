package com.ashfall.lod.render;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.world.LodWorkers;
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
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    /** Far more than the default settings need. */
    private static final long MOST_BYTES = 768L << 20;
    /** Meshes for shader packs are fourteen times as large per quad and cannot join quads. */
    private static final long MOST_PACK_BYTES = 2048L << 20;
    private static final int UPLOAD_BYTES_PER_FRAME = 16 << 20;
    private static final int PACK_UPLOAD_BYTES_PER_FRAME = 48 << 20;
    private static final long SELECT_INTERVAL_MS = 30;
    private static final long REBUILD_DELAY_MS = 250;
    /** Meshes that were not needed for this many selections are dropped. */
    private static final int KEEP_SELECTIONS = 1000;
    private static final int TINT_REFRESH_FRAMES = 200;

    private static final int LIST_OPAQUE_MASKED = 0;
    private static final int LIST_OPAQUE = 1;
    private static final int LIST_CUTOUT_MASKED = 2;
    private static final int LIST_CUTOUT = 3;
    private static final int LIST_TRANSLUCENT = 4;
    private static final int LIST_TRANSLUCENT_MASKED = 5;
    private static final int LISTS = 6;

    private static final class Column {
        final int level;
        final int x;
        final int z;
        ColumnMesh.Section[] sections = new ColumnMesh.Section[0];
        int start;
        int count;
        boolean ready;
        boolean building;
        /** Time of the first change that the mesh does not show yet, 0 if it is up to date. */
        long changedAt;
        int lastNeeded;
        double distance;
        /** Selection in which it was last chosen to be drawn. */
        int lastDrawn;
        /** Bit per horizontal direction, from {@link BlockFaces#SOUTH} on: the neighbour there is drawn in finer detail. */
        int skirts;

        Column(int level, int x, int z) {
            this.level = level;
            this.x = x;
            this.z = z;
        }
    }

    private record Finished(Column column, ColumnMesh mesh) {}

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

    private final QuadArena arena;
    private GpuBuffer quads;
    /** One byte per quad, see {@link ColumnMesher}. {@code null} for shader packs, whose vertices contain it. */
    private @Nullable GpuBuffer corners;
    private int mostQuads;
    private final int bytesPerQuad;
    private final TileAtlas atlas;
    private int[] faceData = new int[256 * BlockFaces.COUNT];
    private final GrowingBuffer faces = new GrowingBuffer("Ashfall LOD faces", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, 4096);
    private final GrowingBuffer biomes = new GrowingBuffer("Ashfall LOD biome colours", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, 4096);
    private final GrowingBuffer maskBits = new GrowingBuffer("Ashfall LOD mask", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, 4096);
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
    private int frame;
    private int[] lastTints = new int[0];

    /** Triples of first quad, quad count and index of the draw data. */
    private final IntArrayList[] lists = new IntArrayList[LISTS];
    private final int[] listStart = new int[LISTS];
    private int drawnSections;
    private int drawnQuads;
    private boolean prepared;

    /** @param look the wishes of the active shader pack, {@code null} without one */
    LodRenderer(LodWorld world, LodWorkers workers, LodConfig config, Minecraft minecraft, @Nullable ShaderPacks.Look look) {
        this.look = look;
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
        // Caves are most of the geometry of the finest level, too much for the large meshes of shader packs.
        ColumnMesher compact = new ColumnMesher(world, blocks, seaLevel, look == null);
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

    private GpuBuffer createQuadBuffer(int capacity) {
        return RenderSystem.getDevice().createBuffer(() -> "Ashfall LOD quads",
                (look != null ? GpuBuffer.USAGE_VERTEX : GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER) | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, (long) capacity * bytesPerQuad);
    }

    private static GpuBuffer createCornerBuffer(int capacity) {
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
        collectChanges();
        uploadFinished();
        uploadLooks();
        select(camera.pos);
        updateMask(levelRenderer, camera.pos, options.renderDistance, level);
        buildDraws(camera, options.renderDistance, range);
        if (drawnSections == 0) {
            return;
        }
        if (packDraws != null) {
            packDraws.upload(camera.viewRotationMatrix, camera.pos);
        } else {
            uploadDraws();
            uploadFrame(camera, options.renderDistance, level, range);
        }
        prepared = true;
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
        while (bytes < (look != null ? PACK_UPLOAD_BYTES_PER_FRAME : UPLOAD_BYTES_PER_FRAME) && (next = finished.poll()) != null) {
            Column column = next.column;
            ColumnMesh mesh = next.mesh;
            column.building = false;
            int start = 0;
            if (mesh.count() > 0) {
                start = allocate(mesh.count());
                if (start < 0) {
                    // No room even after dropping unused meshes: keep the old one and try again later.
                    column.changedAt = System.currentTimeMillis() + 5000;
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
                    upload.put(0, mesh.corners(), 0, mesh.count()).limit(mesh.count());
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(corners.slice(start, mesh.count()), upload);
                }
                bytes += size;
            }
            release(column);
            column.sections = mesh.sections();
            column.start = start;
            column.count = mesh.count();
            column.ready = true;
            selectAgain = true;
        }
    }

    private int allocate(int count) {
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
            arena.release(column.start, column.count);
            column.count = 0;
        }
        column.sections = new ColumnMesh.Section[0];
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
            for (BlockTable.FaceEntry entry : newFaces) {
                if (entry.index() >= faceData.length) {
                    faceData = Arrays.copyOf(faceData, Math.max(entry.index() + 1, faceData.length * 2));
                }
                faceData[entry.index()] = entry.data();
            }
            writeInts(faces, faceData);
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

    private void select(Vec3 camera) {
        long now = System.currentTimeMillis();
        boolean moved = camera.distanceToSqr(selectedFrom) > 4;
        if (now - lastSelection < SELECT_INTERVAL_MS || !moved && !selectAgain && now - lastSelection < 500) {
            return;
        }
        lastSelection = now;
        selectAgain = false;
        selectedFrom = camera;
        selection++;
        selected = new ArrayList<>(selected.size() + 64);
        wishes.clear();
        Minecraft minecraft = Minecraft.getInstance();
        // Distance at which one block covers as many pixels as a voxel may cover.
        double pixelsPerBlock = minecraft.getWindow().getHeight() / (2 * Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2));
        double detail = pixelsPerBlock * SectionKey.SECTION_SIZE / config.getLodSectionPixels();
        double range = config.getLodRenderDistanceChunks() * 16.0;
        int top = LEVELS - 1;
        int span = SectionKey.SECTION_SIZE << top;
        int minX = Math.floorDiv((int) Math.floor(camera.x - range), span);
        int maxX = Math.floorDiv((int) Math.floor(camera.x + range), span);
        int minZ = Math.floorDiv((int) Math.floor(camera.z - range), span);
        int maxZ = Math.floorDiv((int) Math.floor(camera.z + range), span);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                visit(top, x, z, camera, detail, range, now);
            }
        }
        selected.sort(Comparator.comparingDouble(column -> column.distance));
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
            column.skirts = (isFiner(column.level, column.x, column.z + 1) ? 1 : 0)
                    | (isFiner(column.level, column.x, column.z - 1) ? 2 : 0)
                    | (isFiner(column.level, column.x + 1, column.z) ? 4 : 0)
                    | (isFiner(column.level, column.x - 1, column.z) ? 8 : 0);
        }
    }

    private boolean isFiner(int level, int x, int z) {
        for (int up = level; up < LEVELS; up++, x >>= 1, z >>= 1) {
            Column column = columns[up].get(columnKey(x, z));
            if (column != null && column.lastDrawn == selection) {
                return false;
            }
        }
        return level > 0;
    }

    private static double distance(int level, int x, int z, Vec3 camera) {
        double span = SectionKey.SECTION_SIZE << level;
        double dx = Math.max(0, Math.max(x * span - camera.x, camera.x - (x + 1) * span));
        double dz = Math.max(0, Math.max(z * span - camera.z, camera.z - (z + 1) * span));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Adds the best available meshes for an area. Returns whether the whole area is covered. */
    private boolean visit(int level, int x, int z, Vec3 camera, double detail, double range, long now) {
        long present = world.columnBlocks(level, x, z);
        if (present == 0) {
            return true;
        }
        double distance = distance(level, x, z, camera);
        if (distance > range) {
            return true;
        }
        double top = (double) (world.baseSectionY(level) + 64 - Long.numberOfLeadingZeros(present)) * (SectionKey.SECTION_SIZE << level);
        double seen = Math.hypot(distance, Math.max(0, camera.y - top));
        if (level == 0 || seen >= detail * (1 << level)) {
            Column column = column(level, x, z);
            want(column, distance, seen, now);
            if (column.ready) {
                add(column);
                return true;
            }
            return level > 0 && addChildren(level, x, z, camera);
        }
        int mark = selected.size();
        boolean complete = true;
        for (int i = 0; i < 4; i++) {
            complete &= visit(level - 1, x * 2 + (i & 1), z * 2 + (i >> 1), camera, detail, range, now);
        }
        if (complete) {
            return true;
        }
        // Until all finer meshes are there, the coarse one stands in for the whole area.
        Column column = column(level, x, z);
        if (column.ready) {
            while (selected.size() > mark) {
                selected.removeLast();
            }
            column.distance = distance;
            column.lastNeeded = selection;
            add(column);
            return true;
        }
        want(column, distance, seen / 4, now);
        return false;
    }

    private boolean addChildren(int level, int x, int z, Vec3 camera) {
        int mark = selected.size();
        for (int i = 0; i < 4; i++) {
            int childX = x * 2 + (i & 1);
            int childZ = z * 2 + (i >> 1);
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

    private void want(Column column, double distance, double priority, long now) {
        column.distance = distance;
        column.lastNeeded = selection;
        if (column.building) {
            return;
        }
        if (!column.ready) {
            wishes.add(new Wish(column, priority));
        } else if (column.changedAt != 0 && now - column.changedAt > REBUILD_DELAY_MS) {
            wishes.add(new Wish(column, priority + 256));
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
            column.building = true;
            column.changedAt = 0;
            building.incrementAndGet();
            workers.submitMesh(wishes.get(i).priority, () -> {
                try {
                    if (!closed) {
                        finished.add(new Finished(column, mesher.build(column.level, column.x, column.z)));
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
        if (look == null && mask.takeChanged()) {
            writeInts(maskBits, mask.bits());
        }
    }

    private void buildDraws(CameraRenderState camera, int renderDistance, VanillaMask.Range range) {
        for (IntArrayList list : lists) {
            list.clear();
        }
        drawnSections = 0;
        drawnQuads = 0;
        // A little wider than the view, because view bobbing and damage tilt are not part of this matrix.
        FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.93f, 0.93f, 1f)
                .mul(camera.projectionMatrix).mul(camera.viewRotationMatrix), false);
        ByteBuffer data = drawData.staging(countSections() * DRAW_DATA_BYTES);
        VanillaMask.View drawnByGame = mask.new View(camera.pos, renderDistance, range);
        if (packDraws != null) {
            packDraws.clear();
        }
        double maskRange = (VanillaMask.radius(renderDistance) + 1) * 16.0 * Math.sqrt(2);
        for (Column column : selected) {
            if (!column.ready) {
                continue;
            }
            int span = SectionKey.SECTION_SIZE << column.level;
            boolean masked = column.distance < maskRange + 8;
            double minX = (double) column.x * span - camera.pos.x;
            double minZ = (double) column.z * span - camera.pos.z;
            for (ColumnMesh.Section section : column.sections) {
                double minY = (double) section.y() * span - camera.pos.y;
                if (!frustum.testAab((float) minX, (float) minY, (float) minZ, (float) (minX + span), (float) (minY + span), (float) (minZ + span))) {
                    continue;
                }
                int visible = masked ? 0x3F : visibleFaces(minX, minY, minZ, span);
                int first = column.start + section.first();
                if (packDraws != null) {
                    if (packDraws.add(section, first, column.level, column.x, column.z, visibleFaces(minX, minY, minZ, span), column.skirts,
                            masked ? drawnByGame : null)) {
                        drawnSections++;
                        drawnQuads = packDraws.quads();
                    }
                    continue;
                }
                int[] counts = section.counts();
                boolean any = addRuns(lists[masked ? LIST_OPAQUE_MASKED : LIST_OPAQUE], first, counts, 0, visible);
                for (int i = 0; i < BlockFaces.COUNT; i++) {
                    first += counts[i];
                }
                any |= addRuns(lists[masked ? LIST_CUTOUT_MASKED : LIST_CUTOUT], first, counts, BlockFaces.COUNT, visible);
                for (int i = 0; i < BlockFaces.COUNT; i++) {
                    first += counts[BlockFaces.COUNT + i];
                }
                int translucent = counts[ColumnMesh.TRANSLUCENT_GROUP];
                if (translucent > 0) {
                    addRun(lists[masked ? LIST_TRANSLUCENT_MASKED : LIST_TRANSLUCENT], first, translucent);
                    any = true;
                }
                first += translucent;
                for (int side = 0; side < 4; side++) {
                    int count = counts[ColumnMesh.FLUID_SKIRTS + side];
                    if (count > 0 && (column.skirts >> side & 1) != 0) {
                        addRun(lists[masked ? LIST_TRANSLUCENT_MASKED : LIST_TRANSLUCENT], first, count);
                        any = true;
                    }
                    first += count;
                }
                for (int side = 0; side < 4; side++) {
                    int count = counts[ColumnMesh.DARK_SKIRTS + side];
                    if (count > 0 && (column.skirts >> side & 1) != 0) {
                        addRun(lists[masked ? LIST_OPAQUE_MASKED : LIST_OPAQUE], first, count);
                        any = true;
                    }
                    first += count;
                }
                if (any) {
                    data.putInt(column.x * span).putInt(section.y() * span).putInt(column.z * span).putInt(column.level);
                    drawnSections++;
                }
            }
        }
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

    private boolean addRuns(IntArrayList list, int first, int[] counts, int group, int visible) {
        int runStart = first;
        int run = 0;
        boolean any = false;
        for (int face = 0; face < BlockFaces.COUNT; face++) {
            int count = counts[group + face];
            if ((visible >> face & 1) != 0) {
                run += count;
            } else if (count > 0) {
                if (run > 0) {
                    addRun(list, runStart, run);
                    any = true;
                }
                runStart = first + count;
                run = 0;
            }
            first += count;
        }
        if (run > 0) {
            addRun(list, runStart, run);
            any = true;
        }
        return any;
    }

    private void addRun(IntArrayList list, int first, int count) {
        list.add(first);
        list.add(count);
        list.add(drawnSections);
        drawnQuads += count;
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
        if (packDraws != null) {
            packDraws.drawOpaque(pass, quads, atlas.view());
            return;
        }
        bind(pass);
        draw(pass, LodPipelines.Kind.OPAQUE, true, improvedFog, LIST_OPAQUE_MASKED);
        draw(pass, LodPipelines.Kind.OPAQUE, false, improvedFog, LIST_OPAQUE);
        draw(pass, LodPipelines.Kind.CUTOUT, true, improvedFog, LIST_CUTOUT_MASKED);
        draw(pass, LodPipelines.Kind.CUTOUT, false, improvedFog, LIST_CUTOUT);
    }

    void drawTranslucent(RenderPass pass, boolean improvedFog) {
        if (prepared && packDraws != null) {
            packDraws.drawTranslucent(pass, quads, atlas.view());
            return;
        }
        if (!prepared || lists[LIST_TRANSLUCENT].isEmpty() && lists[LIST_TRANSLUCENT_MASKED].isEmpty()) {
            return;
        }
        bind(pass);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, false, improvedFog, LIST_TRANSLUCENT);
        draw(pass, LodPipelines.Kind.TRANSLUCENT, true, improvedFog, LIST_TRANSLUCENT_MASKED);
    }

    private void bind(RenderPass pass) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setUniform("LodFrame", frameData.gpu().slice(0, FRAME_BYTES));
        pass.setUniform("LodQuads", quads.slice());
        pass.setUniform("LodCorners", corners.slice());
        pass.setUniform("LodFaces", faces.gpu().slice());
        pass.setUniform("LodBiomes", biomes.gpu().slice());
        pass.setUniform("LodMask", maskBits.gpu().slice());
        pass.setUniform("LodAtlas", atlas.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true));
        pass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setVertexBuffer(0, drawData.gpu().slice());
        pass.setIndexBuffer(indices.getBuffer(), indices.type());
    }

    private void draw(RenderPass pass, LodPipelines.Kind kind, boolean masked, boolean improvedFog, int list) {
        int count = lists[list].size() / 3;
        if (count == 0) {
            return;
        }
        pass.setPipeline(RenderSystem.getCompiledPipeline(LodPipelines.get(kind, masked, improvedFog), pass.activeSubpass()));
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
        return String.format(java.util.Locale.ROOT, "%d areas, %d sections, %.2fM quads drawn | %d meshes, %d building, %d/%d MB | %d data steps waiting",
                selected.size(), drawnSections, drawnQuads / 1.0E6, meshes, building.get(),
                (long) arena.used() * bytesPerQuad >> 20, (long) arena.capacity() * bytesPerQuad >> 20, world.pendingWork());
    }

    /** @return the number of selected areas per detail level */
    int[] selectedPerLevel() {
        int[] out = new int[LEVELS];
        for (Column column : selected) {
            out[column.level]++;
        }
        return out;
    }

    /** @return whether nothing is left to be built for the current view */
    boolean forPack() {
        return look != null;
    }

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
        drawData.close();
        commands.close();
        frameData.close();
        MemoryUtil.memFree(upload);
    }
}
