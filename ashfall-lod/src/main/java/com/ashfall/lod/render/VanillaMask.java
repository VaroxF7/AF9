package com.ashfall.lod.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * Remembers which 16x16x16 sections the game draws itself, so that the LOD leaves exactly those out.
 *
 * <p>The table wraps around, so moving through the world does not shift it. Only a part of the area is checked per frame.
 * A section that was just built is covered by both for a moment, which cannot be seen: the game calls a section ready a
 * little before it is really drawn, and a hole would be seen.
 */
final class VanillaMask {

    private static final int FRAMES_PER_SCAN = 6;
    private static final long SETTLE_MS = 300;

    private final int size;
    private final int words;
    private final int minSectionY;
    private final int[] bits;
    /** Sections that are ready, but not for long enough yet. */
    private final int[] waiting;
    private final long[] waitingSince;
    private int cursor;
    private boolean changed = true;

    VanillaMask(ClientLevel level, int radius) {
        this.size = Math.max(64, Integer.highestOneBit(radius * 2 + 4) * 2);
        this.words = (level.getSectionsCount() + 31) / 32;
        this.minSectionY = level.getMinSectionY();
        this.bits = new int[size * size * words];
        this.waiting = new int[bits.length];
        this.waitingSince = new long[size * size];
    }

    static int radius(int renderDistance) {
        return renderDistance + 3;
    }

    boolean fits(ClientLevel level, int radius) {
        return radius * 2 + 1 < size && minSectionY == level.getMinSectionY() && words == (level.getSectionsCount() + 31) / 32;
    }

    int size() {
        return size;
    }

    int words() {
        return words;
    }

    int minSectionY() {
        return minSectionY;
    }

    int[] bits() {
        return bits;
    }

    boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    private int cell(int chunkX, int chunkZ) {
        return ((chunkZ & size - 1) * size + (chunkX & size - 1)) * words;
    }

    /** Up to where built sections are really drawn. */
    enum Range {
        /** The game itself counts in chunks, also upwards and downwards. */
        CHUNKS,
        /** Sodium: a cylinder as high as it is wide. */
        CYLINDER,
        /** Sodium with "Use Spherical Render Fog": a ball, so the higher the camera, the smaller the circle on the ground. */
        SPHERE
    }

    /** The mask as seen from one place, for use on the CPU. Does the same as {@code drawnByGame} in lod_terrain.fsh. */
    final class View {
        private final Vec3 camera;
        private final int cameraX;
        private final int cameraY;
        private final int cameraZ;
        private final int renderDistance;
        private final Range range;

        View(Vec3 camera, int renderDistance, Range range) {
            this.camera = camera;
            this.cameraX = (int) Math.floor(camera.x) >> 4;
            this.cameraY = (int) Math.floor(camera.y) >> 4;
            this.cameraZ = (int) Math.floor(camera.z) >> 4;
            this.renderDistance = renderDistance;
            this.range = range;
        }

        boolean hides(int x, int y, int z) {
            int awayX = Math.abs(x - cameraX);
            int awayZ = Math.abs(z - cameraZ);
            int height = y - minSectionY;
            if (Math.max(awayX, awayZ) > size - 1 >> 1 || height < 0 || height >= words * 32
                    || (bits[cell(x, z) + (height >> 5)] >> (height & 31) & 1) == 0) {
                return false;
            }
            if (range != Range.CHUNKS) {
                double limit = renderDistance * 16.0 - 0.1;
                double dx = Math.clamp(camera.x, x * 16.0, x * 16.0 + 16) - camera.x;
                double dy = Math.clamp(camera.y, y * 16.0, y * 16.0 + 16) - camera.y;
                double dz = Math.clamp(camera.z, z * 16.0, z * 16.0 + 16) - camera.z;
                double away = dx * dx + dz * dz;
                return range == Range.SPHERE ? away + dy * dy < limit * limit : away < limit * limit && Math.abs(dy) < limit;
            }
            int beyondX = Math.max(awayX - 1, 0);
            int beyondZ = Math.max(awayZ - 1, 0);
            return beyondX * beyondX + beyondZ * beyondZ < renderDistance * renderDistance && Math.abs(y - cameraY) <= renderDistance;
        }
    }

    void clear(int chunkX, int chunkZ) {
        int at = cell(chunkX, chunkZ);
        for (int i = 0; i < words; i++) {
            waiting[at + i] = 0;
            if (bits[at + i] != 0) {
                bits[at + i] = 0;
                changed = true;
            }
        }
    }

    void clearAll() {
        Arrays.fill(bits, 0);
        Arrays.fill(waiting, 0);
        changed = true;
    }

    void scan(ClientLevel level, LevelRenderer renderer, int cameraChunkX, int cameraChunkZ, int radius) {
        // One ring more than what can be drawn is cleared, so nothing is left behind when the camera moves on.
        int reach = Math.min(radius + 1, size / 2 - 1);
        int edge = reach * 2 + 1;
        int total = edge * edge;
        int steps = total / FRAMES_PER_SCAN + 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] fresh = new int[words];
        long now = System.currentTimeMillis();
        for (int i = 0; i < steps; i++) {
            cursor = (cursor + 1) % total;
            int chunkX = cameraChunkX + cursor % edge - reach;
            int chunkZ = cameraChunkZ + cursor / edge - reach;
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                clear(chunkX, chunkZ);
                continue;
            }
            Arrays.fill(fresh, 0);
            LevelChunkSection[] sections = chunk.getSections();
            boolean any = false;
            for (int s = 0; s < sections.length; s++) {
                if (!sections[s].hasOnlyAir()) {
                    pos.set(chunkX << 4, minSectionY + s << 4, chunkZ << 4);
                    if (renderer.isSectionCompiledAndVisible(pos, 0L)) {
                        fresh[s >> 5] |= 1 << s;
                        any = true;
                    }
                }
            }
            if (any) {
                for (int s = 0; s < sections.length; s++) {
                    if (sections[s].hasOnlyAir()) {
                        fresh[s >> 5] |= 1 << s;
                    }
                }
            }
            int at = cell(chunkX, chunkZ);
            boolean settled = now - waitingSince[at / words] > SETTLE_MS;
            boolean news = false;
            for (int w = 0; w < words; w++) {
                int added = fresh[w] & ~bits[at + w];
                news |= (added & ~waiting[at + w]) != 0;
                int shown = settled ? fresh[w] & (bits[at + w] | waiting[at + w]) : fresh[w] & bits[at + w];
                waiting[at + w] = fresh[w] & ~shown;
                if (bits[at + w] != shown) {
                    bits[at + w] = shown;
                    changed = true;
                }
            }
            if (news) {
                waitingSince[at / words] = now;
            }
        }
    }
}
