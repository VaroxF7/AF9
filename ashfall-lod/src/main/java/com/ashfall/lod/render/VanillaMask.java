package com.ashfall.lod.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Arrays;

/**
 * Remembers which 16x16x16 sections the game draws itself, so that the LOD leaves exactly those out.
 *
 * <p>The table wraps around, so moving through the world does not shift it. Only a part of the area is checked per frame;
 * a section that was just built is covered by both for a few frames, which cannot be seen.
 */
final class VanillaMask {

    private static final int FRAMES_PER_SCAN = 6;

    private final int size;
    private final int words;
    private final int minSectionY;
    private final int[] bits;
    private int cursor;
    private boolean changed = true;

    VanillaMask(ClientLevel level, int radius) {
        this.size = Math.max(64, Integer.highestOneBit(radius * 2 + 4) * 2);
        this.words = (level.getSectionsCount() + 31) / 32;
        this.minSectionY = level.getMinSectionY();
        this.bits = new int[size * size * words];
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

    void clear(int chunkX, int chunkZ) {
        int at = cell(chunkX, chunkZ);
        for (int i = 0; i < words; i++) {
            if (bits[at + i] != 0) {
                bits[at + i] = 0;
                changed = true;
            }
        }
    }

    void clearAll() {
        Arrays.fill(bits, 0);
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
            for (int w = 0; w < words; w++) {
                if (bits[at + w] != fresh[w]) {
                    bits[at + w] = fresh[w];
                    changed = true;
                }
            }
        }
    }
}
