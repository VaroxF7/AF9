package me.cortex.voxy.forge.bc;

// Noviux: port of Better Clouds 1.20.1 (Qendolin, MPL-2.0, https://github.com/Qendolin/better-clouds) cloud generator, buffer, sampler and meshes
// to Forge 1.20.1 / Mojang names. Local use only. Simplified: only the non persistent buffer path, no telemetry/debug/DH/Iris compat.

import me.cortex.voxy.common.Logger;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.lwjgl.opengl.GL15C.*;
import static org.lwjgl.opengl.GL20C.glEnableVertexAttribArray;
import static org.lwjgl.opengl.GL20C.glVertexAttribPointer;
import static org.lwjgl.opengl.GL30C.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL30C.glGenVertexArrays;
import static org.lwjgl.opengl.GL33C.glVertexAttribDivisor;

public class BcGenerator implements AutoCloseable {
    /** the settings the generator depends on (copied per task so the generator thread never sees changes mid run) */
    public static final class Config {
        public float distance = 4;//multiplier of the render distance, not used here: blockDistance is set directly
        public int blockDistance = 768;
        /** grid points closer than this (blocks) belong to an inner ring and are skipped */
        public int innerDistance = 0;
        public float randomPlacement = 1.0f;
        public float fuzziness = 1.0f;
        public boolean shuffle = false;
        public float yRange = 64f;
        public float sparsity = 0f;
        public float spacing = 5.25f;
        public float sizeXZ = 16f;
        public float sizeY = 8f;
        public float travelSpeed = 0.03f;
        public int chunkSize = 32;
        public float samplingScale = 1;

        public Config() {}
        public Config(Config o) {
            this.distance = o.distance; this.blockDistance = o.blockDistance; this.innerDistance = o.innerDistance; this.randomPlacement = o.randomPlacement; this.fuzziness = o.fuzziness;
            this.shuffle = o.shuffle; this.yRange = o.yRange; this.sparsity = o.sparsity; this.spacing = o.spacing; this.sizeXZ = o.sizeXZ;
            this.sizeY = o.sizeY; this.travelSpeed = o.travelSpeed; this.chunkSize = o.chunkSize; this.samplingScale = o.samplingScale;
        }
        public int blockDistance() { return this.blockDistance; }
    }

    // ---------------------------------------------------------------- meshes
    // Use TRIANGLE_STRIP: position, normal
    public static final float[] FANCY_MESH = new float[]{
            -.5f, -.5f, -.5f, 0.0f, -1.f, 0.0f,
            +.5f, -.5f, -.5f, 0.0f, -1.f, 0.0f,
            -.5f, -.5f, +.5f, 0.0f, -1.f, 0.0f,
            +.5f, -.5f, +.5f, 0.0f, -1.f, 0.0f,
            +.5f, +.5f, +.5f, 0.0f, 0.0f, +1.f,
            +.5f, -.5f, -.5f, +1.f, 0.0f, 0.0f,
            +.5f, +.5f, -.5f, +1.f, 0.0f, 0.0f,
            -.5f, -.5f, -.5f, 0.0f, 0.0f, -1.f,
            -.5f, +.5f, -.5f, 0.0f, 0.0f, -1.f,
            -.5f, -.5f, +.5f, -1.f, 0.0f, 0.0f,
            -.5f, +.5f, +.5f, -1.f, 0.0f, 0.0f,
            +.5f, +.5f, +.5f, 0.0f, 0.0f, +1.f,
            -.5f, +.5f, -.5f, 0.0f, +1.f, 0.0f,
            +.5f, +.5f, -.5f, 0.0f, +1.f, 0.0f,
    };
    public static final int FANCY_MESH_VERTEX_SIZE = 6;
    public static final int FANCY_MESH_VERTEX_COUNT = FANCY_MESH.length / FANCY_MESH_VERTEX_SIZE;
    public static final float[] FAST_MESH = new float[]{
            -.5f, 0.0f, -.5f,
            +.5f, 0.0f, -.5f,
            -.5f, 0.0f, +.5f,
            +.5f, 0.0f, +.5f
    };
    public static final int FAST_MESH_VERTEX_COUNT = FAST_MESH.length / 3;
    // Use TRIANGLES, front faces are inside (sky box cube for the shading pass)
    public static final float[] CUBE_MESH = new float[]{
            -1, +1, -1, -1, -1, -1, +1, -1, -1, -1, +1, -1, +1, -1, -1, +1, +1, -1,
            -1, +1, -1, +1, +1, -1, +1, +1, +1, -1, +1, -1, +1, +1, +1, -1, +1, +1,
            +1, +1, +1, +1, -1, +1, -1, -1, +1, +1, +1, +1, -1, -1, +1, -1, +1, +1,
            -1, +1, +1, -1, -1, +1, -1, -1, -1, -1, +1, +1, -1, -1, -1, -1, +1, -1,
            +1, -1, -1, -1, -1, -1, -1, -1, +1, +1, -1, -1, -1, -1, +1, +1, -1, +1,
            +1, +1, -1, +1, -1, -1, +1, -1, +1, +1, +1, -1, +1, -1, +1, +1, +1, +1
    };
    public static final int CUBE_MESH_VERTEX_COUNT = CUBE_MESH.length / 3;

    // ---------------------------------------------------------------- noise
    private static final class Sampler {
        private final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(1337));
        private final PerlinSimplexNoise noise = new PerlinSimplexNoise(random, List.of(-1, 0, 1, 2));
        private final SimplexNoise bigNoise = new SimplexNoise(random);

        float randomOffsetX(int x, int z) { return hashToFloat(x, z, 'X'); }
        float randomOffsetZ(int x, int z) { return hashToFloat(x, z, 'Z'); }

        private static float hashToFloat(int... values) {
            int hash = hash(values);
            hash &= 0x007FFFFF;
            hash |= 0x3F800000;
            return Float.intBitsToFloat(hash) - 1;
        }

        private static int hash(int... values) {
            int hash = 0;
            for (int value : values) {
                hash += value;
                hash += hash << 10;
                hash ^= hash >> 6;
            }
            hash += hash << 3;
            hash ^= hash >> 11;
            hash += hash << 15;
            return hash;
        }

        synchronized float sample(int x, int z, float cloudiness, float fuzziness, float scale) {
            double value = noise.getValue(x / scale / 128f, z / scale / 128f, false);
            value = value / 2 + 0.5;
            value = (value - (1 - cloudiness)) / cloudiness;
            value *= smoothstep(-0.6 * cloudiness - 0.3, -0.6 * cloudiness, bigNoise.getValue(x / 1024f, z / 1024f));
            float random = hashToFloat(x, z);
            if (random > value + (1 - fuzziness)) return 0;
            return (float) value;
        }

        private static double smoothstep(double edge0, double edge1, double x) {
            x = Math.min(Math.max((x - edge0) / (edge1 - edge0), 0.0f), 1.0f);
            return x * x * (3 - 2 * x);
        }
    }

    // ---------------------------------------------------------------- GL buffer
    public static final class Buffer implements AutoCloseable {
        private final int size;
        private final boolean fancy;
        private final int vaoId;
        private final int drawBufferId;
        private final int meshId;
        private final int instanceVertexCount;
        private final FloatBuffer writeBuffer;
        private int swapCount = 0;

        public Buffer(int size, boolean fancy) {
            this.size = size;
            this.fancy = fancy;
            this.vaoId = glGenVertexArrays();
            glBindVertexArray(this.vaoId);

            this.meshId = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, this.meshId);
            float[] mesh = fancy ? FANCY_MESH : FAST_MESH;
            this.instanceVertexCount = fancy ? FANCY_MESH_VERTEX_COUNT : FAST_MESH_VERTEX_COUNT;
            glBufferData(GL_ARRAY_BUFFER, mesh, GL_STATIC_DRAW);
            if (fancy) {
                glEnableVertexAttribArray(1);
                glEnableVertexAttribArray(2);
                glVertexAttribPointer(1, 3, GL_FLOAT, false, FANCY_MESH_VERTEX_SIZE * Float.BYTES, 0);
                glVertexAttribPointer(2, 3, GL_FLOAT, false, FANCY_MESH_VERTEX_SIZE * Float.BYTES, 3 * Float.BYTES);
            } else {
                glEnableVertexAttribArray(1);
                glVertexAttribPointer(1, 3, GL_FLOAT, false, 0, 0);
            }

            long vboSize = (long) size * size * 3 * Float.BYTES;
            this.writeBuffer = MemoryUtil.memAllocFloat((int) (vboSize / Float.BYTES));
            this.drawBufferId = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, this.drawBufferId);
            glBufferData(GL_ARRAY_BUFFER, vboSize, GL_DYNAMIC_DRAW);

            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 3 * Float.BYTES, 0);
            glVertexAttribDivisor(0, 1);
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
        }

        public boolean hasChanged(int size, boolean fancy) { return size != this.size || fancy != this.fancy; }
        public int instanceVertexCount() { return this.instanceVertexCount; }
        public int swapCount() { return this.swapCount; }
        public void bind() { glBindVertexArray(this.vaoId); }
        public void unbind() { glBindVertexArray(0); }

        @Override
        public void close() {
            glDeleteVertexArrays(this.vaoId);
            glDeleteBuffers(this.drawBufferId);
            glDeleteBuffers(this.meshId);
            MemoryUtil.memFree(this.writeBuffer);
        }

        void clear() { this.writeBuffer.clear(); }

        void put(float x, float y, float z) {
            this.writeBuffer.put(x);
            this.writeBuffer.put(y);
            this.writeBuffer.put(z);
        }

        /** uploads what the generator wrote (render thread, only when no task is writing into the buffer) */
        void swap() {
            glBindBuffer(GL_ARRAY_BUFFER, this.drawBufferId);
            this.writeBuffer.flip();
            glBufferSubData(GL_ARRAY_BUFFER, 0, this.writeBuffer);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            this.swapCount++;
        }
    }

    // ---------------------------------------------------------------- generator
    private double originX;
    private double originZ;
    private float prevTime = Float.POSITIVE_INFINITY;

    private Buffer buffer;
    private final Sampler sampler = new Sampler();

    private Task queuedTask;
    private Task runningTask;
    private Task completedTask;
    private Task swappedTask;

    public synchronized boolean canGenerate() { return this.queuedTask != null; }
    public synchronized boolean canSwap() { return this.completedTask != null && this.completedTask != this.swappedTask; }
    public synchronized boolean canRender() { return this.completedTask != null; }
    public synchronized boolean generating() { return this.runningTask != null; }

    public synchronized List<ChunkIndex> chunks() {
        if (this.swappedTask == null) return List.of();
        return this.swappedTask.chunks;
    }

    public Buffer buffer() { return this.buffer; }

    public synchronized int instanceVertexCount() {
        if (this.swappedTask == null) return 0;
        return this.swappedTask.buffer.instanceVertexCount();
    }

    public double originX() { return this.originX; }
    public double originZ() { return this.originZ; }

    public synchronized double renderOriginX(double cameraX) {
        if (this.swappedTask == null) return 0;
        return this.swappedTask.chunkX * this.swappedTask.options.chunkSize - cameraX + this.originX;
    }

    public synchronized double renderOriginZ(double cameraZ) {
        if (this.swappedTask == null) return 0;
        return this.swappedTask.chunkZ * this.swappedTask.options.chunkSize - cameraZ + this.originZ;
    }

    public synchronized Config config() {
        if (this.swappedTask == null) return null;
        return this.swappedTask.options;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (this.runningTask != null) this.runningTask.cancel();
            this.runningTask = null;
        }
        if (this.buffer != null) this.buffer.close();
    }

    public void bind() { this.buffer.bind(); }
    public void unbind() { this.buffer.unbind(); }

    public synchronized void reallocateIfStale(Config options, boolean fancy) {
        int bufferSize = calcBufferSize(options);
        if (this.buffer.hasChanged(bufferSize, fancy)) {
            if (this.runningTask != null) this.runningTask.cancel();
            this.buffer.close();
            this.buffer = new Buffer(bufferSize, fancy);
            clear();
        }
    }

    private static int calcBufferSize(Config options) {
        int distance = options.blockDistance();
        int size = Mth.floor(distance / options.spacing) + Mth.ceil(distance / options.spacing);
        if (size <= 0) return 8 * 16;
        return size;
    }

    public synchronized void clear() {
        this.queuedTask = null;
        if (this.runningTask != null) this.runningTask.cancel();
        this.runningTask = null;
        this.completedTask = null;
        this.swappedTask = null;
    }

    public synchronized void allocate(Config options, boolean fancy) {
        int bufferSize = calcBufferSize(options);
        if (this.buffer != null) this.buffer.close();
        this.buffer = new Buffer(bufferSize, fancy);
        clear();
    }

    public synchronized void update(Vector3d camera, float time, Config options, float cloudiness) {
        float timeDelta = Mth.clamp(time - this.prevTime, 0, 200);
        this.prevTime = time;

        this.originX -= timeDelta * options.travelSpeed;
        this.originZ = 0;
        double worldOriginX = camera.x - this.originX;
        double worldOriginZ = camera.z - this.originZ;

        int chunkX = (int) Math.floor(worldOriginX / options.chunkSize);
        int chunkZ = (int) Math.floor(worldOriginZ / options.chunkSize);

        boolean updateGeometry;
        if (this.queuedTask != null || this.runningTask != null || this.completedTask != null) {
            Task prevTask = this.queuedTask == null ? (this.runningTask == null ? this.completedTask : this.runningTask) : this.queuedTask;
            boolean chunkChanged = prevTask.chunkX != chunkX || prevTask.chunkZ != chunkZ;
            Config p = prevTask.options;
            boolean optionsChanged = options.fuzziness != p.fuzziness || options.chunkSize != p.chunkSize || options.yRange != p.yRange
                    || options.sparsity != p.sparsity || options.spacing != p.spacing || options.randomPlacement != p.randomPlacement
                    || options.blockDistance != p.blockDistance || options.innerDistance != p.innerDistance || options.samplingScale != p.samplingScale || options.shuffle != p.shuffle;
            boolean cloudinessChanged = Math.ceil(cloudiness * 100) != Math.ceil(prevTask.cloudiness * 100);
            boolean bufferCleared = this.buffer.swapCount() == 0 && this.queuedTask == null && this.runningTask == null && (this.completedTask == null || this.completedTask == this.swappedTask);
            updateGeometry = chunkChanged || optionsChanged || cloudinessChanged || bufferCleared;
        } else {
            updateGeometry = true;
        }
        if (updateGeometry) {
            this.queuedTask = new Task(chunkX, chunkZ, new Config(options), cloudiness, this.buffer, this.sampler);
        }
    }

    public synchronized void generate() {
        if (this.queuedTask == null) return;
        if (this.runningTask != null) this.runningTask.cancel();
        this.runningTask = this.queuedTask;
        this.queuedTask = null;

        final Task boundTask = this.runningTask;
        CompletableFuture.runAsync(this.runningTask::run)
                .whenComplete((unused, throwable) -> {
                    synchronized (this) {
                        if (throwable != null) {
                            Logger.error("Better Clouds generator task failed", throwable);
                        }
                        if (boundTask == this.runningTask) {
                            if (boundTask.completed.get()) this.completedTask = this.runningTask;
                            this.runningTask = null;
                        }
                    }
                });
    }

    public synchronized void swap() {
        if (this.completedTask == null || this.swappedTask == this.completedTask) return;
        this.completedTask.buffer.swap();
        this.swappedTask = this.completedTask;
    }

    private static class Task {
        private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
        private final int id = NEXT_ID.getAndIncrement();
        private final int chunkX, chunkZ;
        private final Config options;
        private final float cloudiness;
        private final Buffer buffer;
        private final Sampler sampler;
        private final AtomicBoolean ran = new AtomicBoolean();
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicBoolean completed = new AtomicBoolean();
        private final List<ChunkIndex> chunks = new ArrayList<>();
        private int cloudCount;

        Task(int chunkX, int chunkZ, Config options, float cloudiness, Buffer buffer, Sampler sampler) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.options = options;
            this.cloudiness = cloudiness;
            this.buffer = buffer;
            this.sampler = sampler;
        }

        void cancel() {
            synchronized (this) {
                if (this.completed.get()) return;
                if (this.cancelled.getAndSet(true)) return;
                if (!this.ran.get()) return;
                try {
                    this.wait(2000);
                } catch (InterruptedException ignored) {}
            }
        }

        void run() {
            synchronized (this) {
                if (this.ran.getAndSet(true) || this.cancelled.get()) return;
            }
            int distance = this.options.blockDistance();
            double spacing = this.options.spacing;

            int gridMin = -Mth.floor(distance / spacing);
            int gridMax = Mth.ceil(distance / spacing);
            int gridVisibilityRadiusSquared = Mth.ceil((distance + this.options.sizeXZ) / spacing);
            gridVisibilityRadiusSquared = gridVisibilityRadiusSquared * gridVisibilityRadiusSquared;
            int gridInnerRadius = (int) Math.floor(this.options.innerDistance / spacing);
            int gridInnerRadiusSquared = gridInnerRadius * gridInnerRadius;

            int chunkMin = roundToMultiple(gridMin, this.options.chunkSize);
            int chunkMax = roundToMultiple(gridMax, this.options.chunkSize);
            int chunkLength = chunkMax - chunkMin;
            int chunkCount = chunkLength / this.options.chunkSize;

            int gridOriginX = Mth.floor((this.chunkX * this.options.chunkSize) / spacing);
            int gridOriginZ = Mth.floor((this.chunkZ * this.options.chunkSize) / spacing);

            int[][][] chunkGridPoints = new int[chunkCount * chunkCount][][];
            for (int chunkX = chunkMin; chunkX < chunkMax; chunkX += this.options.chunkSize) {
                for (int chunkZ = chunkMin; chunkZ < chunkMax; chunkZ += this.options.chunkSize) {
                    int chunkGridMinX = Math.max(chunkX, gridMin);
                    int chunkGridMinZ = Math.max(chunkZ, gridMin);
                    int chunkGridMaxX = Math.min(chunkX + this.options.chunkSize, gridMax);
                    int chunkGridMaxZ = Math.min(chunkZ + this.options.chunkSize, gridMax);
                    int chunkGridLengthX = chunkGridMaxX - chunkGridMinX;
                    int chunkGridLengthZ = chunkGridMaxZ - chunkGridMinZ;
                    int chunkIndex = (chunkX - chunkMin) / this.options.chunkSize + chunkCount * ((chunkZ - chunkMin) / this.options.chunkSize);
                    chunkGridPoints[chunkIndex] = new int[Math.max(0, chunkGridLengthX * chunkGridLengthZ)][];

                    for (int gridX = chunkGridMinX; gridX < chunkGridMaxX; gridX++) {
                        for (int gridZ = chunkGridMinZ; gridZ < chunkGridMaxZ; gridZ++) {
                            if (this.options.sparsity > 0 && hashToFloat(11, gridX + gridOriginX, gridZ + gridOriginZ) < this.options.sparsity) continue;
                            if (gridX * gridX + gridZ * gridZ >= gridVisibilityRadiusSquared) continue;//outside the visible range
                            if (gridX * gridX + gridZ * gridZ < gridInnerRadiusSquared) continue;//belongs to the inner ring
                            int pointIndex = (gridX - chunkGridMinX) + chunkGridLengthX * (gridZ - chunkGridMinZ);
                            chunkGridPoints[chunkIndex][pointIndex] = new int[]{gridX, gridZ};
                        }
                    }
                }
            }

            if (this.options.shuffle) {
                for (int[][] gridPoints : chunkGridPoints) {
                    if (gridPoints == null || gridPoints.length == 0) continue;
                    for (int s = 0; s < gridPoints.length; s++) {
                        int[] tmp = gridPoints[s];
                        if (tmp == null) continue;
                        int d = hash(13, tmp[0] + gridOriginX, tmp[1] + gridOriginZ) % gridPoints.length;
                        if (d < 0) d = -d;
                        gridPoints[s] = gridPoints[d];
                        gridPoints[d] = tmp;
                    }
                }
            }

            this.buffer.clear();

            for (int[][] gridPoints : chunkGridPoints) {
                if (gridPoints == null) continue;
                int chunkCloudIndex = this.cloudCount;
                float[] bounds = null;
                for (int[] point : gridPoints) {
                    if (point == null) continue;
                    int gridX = point[0], gridZ = point[1];

                    int sampleX = Mth.floor((gridX + gridOriginX) * spacing);
                    int sampleZ = Mth.floor((gridZ + gridOriginZ) * spacing);
                    float value = this.sampler.sample(sampleX, sampleZ, this.cloudiness, this.options.fuzziness, this.options.samplingScale);
                    if (value <= 0) continue;

                    float x = (float) (sampleX - this.chunkX * this.options.chunkSize + this.sampler.randomOffsetX(sampleX, sampleZ) * this.options.randomPlacement * spacing);
                    float y = this.options.yRange * value * value;
                    float z = (float) (sampleZ - this.chunkZ * this.options.chunkSize + this.sampler.randomOffsetZ(sampleX, sampleZ) * this.options.randomPlacement * spacing);

                    if (bounds == null) {
                        bounds = new float[]{x, y, z, x, y, z};
                    } else {
                        if (x < bounds[0]) bounds[0] = x;
                        if (y < bounds[1]) bounds[1] = y;
                        if (z < bounds[2]) bounds[2] = z;
                        if (x > bounds[3]) bounds[3] = x;
                        if (y > bounds[4]) bounds[4] = y;
                        if (z > bounds[5]) bounds[5] = z;
                    }
                    this.buffer.put(x, y, z);
                    this.cloudCount++;
                }

                if (chunkCloudIndex != this.cloudCount && bounds != null) {
                    //local to the task's chunk origin (the renderer adds renderOriginX/Z, which already contains the chunk offset)
                    AABB boundingBox = new AABB(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
                    this.chunks.add(new ChunkIndex(chunkCloudIndex, this.cloudCount - chunkCloudIndex, boundingBox));
                }

                if (this.cancelled.get()) {
                    synchronized (this) {
                        this.notifyAll();
                        return;
                    }
                }
            }
            this.completed.set(true);
        }

        private static int roundToMultiple(int n, int base) {
            if (n >= 0) return (n + base - 1) / base * base;
            return (n - base + 1) / base * base;
        }

        private static float hashToFloat(int prime, int... values) {
            int hash = hash(prime, values);
            hash &= 0x007FFFFF;
            hash |= 0x3F800000;
            return Float.intBitsToFloat(hash) - 1;
        }

        private static int hash(int prime, int... values) {
            int hash = prime;
            for (int value : values) {
                hash += value;
                hash += hash << 10;
                hash ^= hash >> 6;
            }
            hash += hash << 3;
            hash ^= hash >> 11;
            hash += hash << 15;
            return hash;
        }
    }

    public static final class ChunkIndex {
        private final int start;
        private final int count;
        private final AABB bounds;

        public ChunkIndex(int start, int count, AABB bounds) {
            this.start = start;
            this.count = count;
            this.bounds = bounds;
        }

        public AABB bounds() { return this.bounds; }
        public int start() { return this.start; }
        public int count() { return this.count; }
    }
}
