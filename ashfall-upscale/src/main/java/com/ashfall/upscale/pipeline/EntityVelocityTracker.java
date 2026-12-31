package com.ashfall.upscale.pipeline;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic entity velocity tracking registry for moving mobs, players, and projectiles.
 *
 * <p>Tracks previous-frame and current-frame world-space positions and bounding boxes,
 * computes per-entity motion deltas ({@code prevPos - currPos}) with teleport rejection,
 * and packs an SSBO-compatible std430 buffer consumed by {@code motion_vectors.comp}
 * so fast-moving entities do not ghost under FSR/DLSS temporal accumulation.
 */
public final class EntityVelocityTracker {

    /** Maximum number of dynamic moving entities uploaded per frame (matches shader clamp). */
    public static final int MAX_GPU_ENTITIES = 64;

    /** Header size (uint count + 3 uint pad = 16 bytes) + 48 bytes per std430 EntityVelocityEntry. */
    public static final int HEADER_BYTES = 16;
    public static final int ENTRY_BYTES = 48;

    /** Movements larger than this squared distance in a single frame are treated as teleports. */
    public static final double TELEPORT_THRESHOLD_SQ = 64.0 * 64.0;

    /** Minimum squared displacement to be considered moving (avoids cluttering GPU buffer with static mobs). */
    public static final double MOTION_EPSILON_SQ = 1e-8;

    private final ConcurrentHashMap<Integer, TrackedEntity> entities = new ConcurrentHashMap<>();
    private long currentFrame = 0L;

    public record EntityMotion(
            int entityId,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ,
            float deltaToPrevX, float deltaToPrevY, float deltaToPrevZ,
            boolean teleported
    ) {
        public float speedSq() {
            return deltaToPrevX * deltaToPrevX
                    + deltaToPrevY * deltaToPrevY
                    + deltaToPrevZ * deltaToPrevZ;
        }
    }

    private static final class TrackedEntity {
        double prevX, prevY, prevZ;
        double currX, currY, currZ;
        float minX, minY, minZ;
        float maxX, maxY, maxZ;
        boolean teleported;
        long lastSeenFrame;
    }

    /** Advances internal frame counter; call once at the beginning of each rendered frame. */
    public void beginFrame(long frameIndex) {
        this.currentFrame = frameIndex;
    }

    /**
     * Records an entity for the current frame: its interpolated world position, and its bounding box
     * relative to the camera.
     */
    public void recordEntity(
            int entityId,
            double currX, double currY, double currZ,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ
    ) {
        entities.compute(entityId, (id, existing) -> {
            if (existing == null) {
                TrackedEntity e = new TrackedEntity();
                e.prevX = currX;
                e.prevY = currY;
                e.prevZ = currZ;
                e.currX = currX;
                e.currY = currY;
                e.currZ = currZ;
                e.minX = minX;
                e.minY = minY;
                e.minZ = minZ;
                e.maxX = maxX;
                e.maxY = maxY;
                e.maxZ = maxZ;
                e.teleported = false;
                e.lastSeenFrame = currentFrame;
                return e;
            }
            if (existing.lastSeenFrame != currentFrame) {
                existing.prevX = existing.currX;
                existing.prevY = existing.currY;
                existing.prevZ = existing.currZ;
            }
            double dx = currX - existing.prevX;
            double dy = currY - existing.prevY;
            double dz = currZ - existing.prevZ;
            double distSq = dx * dx + dy * dy + dz * dz;
            existing.teleported = distSq > TELEPORT_THRESHOLD_SQ;
            if (existing.teleported) {
                existing.prevX = currX;
                existing.prevY = currY;
                existing.prevZ = currZ;
            }
            existing.currX = currX;
            existing.currY = currY;
            existing.currZ = currZ;
            existing.minX = minX;
            existing.minY = minY;
            existing.minZ = minZ;
            existing.maxX = maxX;
            existing.maxY = maxY;
            existing.maxZ = maxZ;
            existing.lastSeenFrame = currentFrame;
            return existing;
        });
    }

    /** Removes entities that have not been observed for more than {@code maxStaleFrames} frames. */
    public int pruneStale(long maxStaleFrames) {
        int removed = 0;
        for (Map.Entry<Integer, TrackedEntity> entry : entities.entrySet()) {
            if (currentFrame - entry.getValue().lastSeenFrame > maxStaleFrames) {
                if (entities.remove(entry.getKey(), entry.getValue())) {
                    removed++;
                }
            }
        }
        return removed;
    }

    /** Clears all tracked entities (call on dimension change / world unload). */
    public void clear() {
        entities.clear();
    }

    public int trackedCount() {
        return entities.size();
    }

    /**
     * Returns all actively moving entities for the current frame (non-teleported, non-zero velocity).
     */
    public List<EntityMotion> collectMovingEntities() {
        List<EntityMotion> result = new ArrayList<>();
        for (Map.Entry<Integer, TrackedEntity> entry : entities.entrySet()) {
            TrackedEntity e = entry.getValue();
            if (e.lastSeenFrame != currentFrame || e.teleported) {
                continue;
            }
            double vx = e.prevX - e.currX;
            double vy = e.prevY - e.currY;
            double vz = e.prevZ - e.currZ;
            if (vx * vx + vy * vy + vz * vz < MOTION_EPSILON_SQ) {
                continue;
            }
            result.add(new EntityMotion(
                    entry.getKey(),
                    e.minX, e.minY, e.minZ,
                    e.maxX, e.maxY, e.maxZ,
                    (float) vx, (float) vy, (float) vz,
                    false
            ));
        }
        // Bounds are camera relative: keep the entities closest to the camera, they cover the most pixels
        if (result.size() > MAX_GPU_ENTITIES) {
            result.sort(Comparator.comparingDouble(m -> m.minX() * m.minX() + m.minY() * m.minY() + m.minZ() * m.minZ()));
            return result.subList(0, MAX_GPU_ENTITIES);
        }
        return result;
    }

    /**
     * Packs moving entities into the exact std430 SSBO layout expected by {@code motion_vectors.comp}:
     * <pre>
     * uint entityCount; uint _pad[3];
     * EntityVelocityEntry {
     *   vec4 boundsMinAndId;    // xyz = min, w = intBitsToFloat(entityId)
     *   vec4 boundsMaxAndFlags; // xyz = max, w = intBitsToFloat(1)
     *   vec4 velocityWorld;     // xyz = prevPos - currPos, w = 0
     * }
     * </pre>
     */
    public ByteBuffer packStd430Buffer(ByteBuffer target) {
        List<EntityMotion> moving = collectMovingEntities();
        int required = HEADER_BYTES + moving.size() * ENTRY_BYTES;
        ByteBuffer buf = (target != null && target.capacity() >= required)
                ? target
                : ByteBuffer.allocateDirect(Math.max(required, HEADER_BYTES + ENTRY_BYTES)).order(ByteOrder.LITTLE_ENDIAN);
        buf.order(ByteOrder.LITTLE_ENDIAN);
        buf.clear();

        buf.putInt(moving.size());
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(0);

        for (EntityMotion m : moving) {
            buf.putFloat(m.minX());
            buf.putFloat(m.minY());
            buf.putFloat(m.minZ());
            buf.putInt(m.entityId());

            buf.putFloat(m.maxX());
            buf.putFloat(m.maxY());
            buf.putFloat(m.maxZ());
            buf.putInt(1); // active flag

            buf.putFloat(m.deltaToPrevX());
            buf.putFloat(m.deltaToPrevY());
            buf.putFloat(m.deltaToPrevZ());
            buf.putFloat(0.0f);
        }
        buf.flip();
        return buf;
    }
}
