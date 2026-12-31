package com.ashfall.lod.seedgen;

import java.util.Arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * Sky and block light of a square of finished chunks, by the game's rules: light loses at least one level per block, or
 * the block's own dampening, and stops at faces that slabs, stairs and similar blocks close.
 */
final class SeedLight {

    private static final Direction[] DIRECTIONS = Direction.values();
    /** Marks blocks whose shape, not only their dampening, decides whether light passes. */
    private static final int SHAPED = 0x40;

    interface Chunks {
        ChunkAccess get(int chunkX, int chunkZ);
    }

    private final Chunks chunks;
    private final int minX;
    private final int minZ;
    private final int width;
    private final int minY;
    private final int height;
    private final boolean hasSky;
    private final byte[] opacity;
    private final byte[] sky;
    private final byte[] block;
    private int[] queue = new int[1 << 16];
    private int queueEnd;

    SeedLight(Chunks chunks, int minChunkX, int minChunkZ, int sizeChunks, boolean hasSky) {
        this.chunks = chunks;
        this.minX = minChunkX << 4;
        this.minZ = minChunkZ << 4;
        this.width = sizeChunks << 4;
        this.hasSky = hasSky;
        this.minY = chunks.get(minChunkX, minChunkZ).getMinY();
        int top = minY;
        for (int cz = 0; cz < sizeChunks; cz++) {
            for (int cx = 0; cx < sizeChunks; cx++) {
                ChunkAccess chunk = chunks.get(minChunkX + cx, minChunkZ + cz);
                int highest = chunk.getHighestFilledSectionIndex();
                top = Math.max(top, minY + (highest + 1) * 16);
            }
        }
        this.height = top - minY + 1;
        int volume = width * width * height;
        this.opacity = new byte[volume];
        this.sky = new byte[volume];
        this.block = new byte[volume];
        readBlocks(minChunkX, minChunkZ, sizeChunks);
        spread(block);
        if (hasSky) {
            seedSky();
            spread(sky);
        }
    }

    /** Block light in the low four bits, sky light in the next four. */
    int light(int x, int y, int z) {
        int lx = x - minX;
        int lz = z - minZ;
        int ly = y - minY;
        if (lx < 0 || lz < 0 || lx >= width || lz >= width || ly < 0) {
            return 0;
        }
        if (ly >= height) {
            return hasSky ? 15 << 4 : 0;
        }
        int i = index(lx, ly, lz);
        return block[i] | sky[i] << 4;
    }

    private int index(int lx, int ly, int lz) {
        return (ly * width + lz) * width + lx;
    }

    private void readBlocks(int minChunkX, int minChunkZ, int sizeChunks) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState last = null;
        byte lastOpacity = 0;
        boolean lastGlows = false;
        for (int cz = 0; cz < sizeChunks; cz++) {
            for (int cx = 0; cx < sizeChunks; cx++) {
                ChunkAccess chunk = chunks.get(minChunkX + cx, minChunkZ + cz);
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length && s * 16 < height; s++) {
                    LevelChunkSection section = sections[s];
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    BlockState first = section.getBlockState(0, 0, 0);
                    if (first.getLightDampening() == 15 && !glows(first) && !section.maybeHas(state -> state != first)) {
                        // Nothing but rock, as most sections far below the ground.
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                int row = index(cx << 4, s * 16 + y, (cz << 4) + z);
                                Arrays.fill(opacity, row, row + 16, opacityOf(first));
                            }
                        }
                        continue;
                    }
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            int row = index(cx << 4, s * 16 + y, (cz << 4) + z);
                            for (int x = 0; x < 16; x++) {
                                BlockState state = section.getBlockState(x, y, z);
                                if (state != last) {
                                    last = state;
                                    lastOpacity = opacityOf(state);
                                    lastGlows = glows(state);
                                }
                                opacity[row + x] = lastOpacity;
                                if (lastGlows) {
                                    pos.set(minX + (cx << 4) + x, minY + s * 16 + y, minZ + (cz << 4) + z);
                                    int emission = state.getLightEmission(chunk, pos);
                                    if (emission > 0) {
                                        block[row + x] = (byte) emission;
                                        push(row + x);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static byte opacityOf(BlockState state) {
        if (state.isAir()) {
            return 0;
        }
        int value = state.getLightDampening();
        return (byte) (state.canOcclude() && state.useShapeForLightOcclusion() ? value | SHAPED : value);
    }

    private static boolean glows(BlockState state) {
        return !state.isAir() && (state.hasDynamicLightEmission() || state.getLightEmission() > 0);
    }

    private void seedSky() {
        int[] lowest = new int[width * width];
        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                int y = height - 1;
                sky[index(x, y, z)] = 15;
                while (y > 0) {
                    int from = index(x, y, z);
                    int to = from - width * width;
                    if ((opacity[to] & 15) != 0 || closed(from, to, Direction.DOWN)) {
                        break;
                    }
                    sky[to] = 15;
                    y--;
                }
                lowest[z * width + x] = y;
            }
        }
        for (int z = 0; z < width; z++) {
            for (int x = 0; x < width; x++) {
                int own = lowest[z * width + x];
                int until = own;
                if (x > 0) until = Math.max(until, lowest[z * width + x - 1]);
                if (x < width - 1) until = Math.max(until, lowest[z * width + x + 1]);
                if (z > 0) until = Math.max(until, lowest[(z - 1) * width + x]);
                if (z < width - 1) until = Math.max(until, lowest[(z + 1) * width + x]);
                for (int y = own; y <= until; y++) {
                    push(index(x, y, z));
                }
            }
        }
    }

    private void push(int cell) {
        if (queueEnd == queue.length) {
            queue = Arrays.copyOf(queue, queue.length * 2);
        }
        queue[queueEnd++] = cell;
    }

    private void spread(byte[] levels) {
        int area = width * width;
        for (int head = 0; head < queueEnd; head++) {
            int from = queue[head];
            int level = levels[from];
            if (level <= 1) {
                continue;
            }
            int x = from % width;
            int z = from / width % width;
            int y = from / area;
            for (Direction direction : DIRECTIONS) {
                int nx = x + direction.getStepX();
                int ny = y + direction.getStepY();
                int nz = z + direction.getStepZ();
                if (nx < 0 || nz < 0 || ny < 0 || nx >= width || nz >= width || ny >= height) {
                    continue;
                }
                int to = index(nx, ny, nz);
                int next = level - Math.max(1, opacity[to] & 15);
                if (next > levels[to] && !closed(from, to, direction)) {
                    levels[to] = (byte) next;
                    push(to);
                }
            }
        }
        queueEnd = 0;
    }

    private boolean closed(int from, int to, Direction direction) {
        if (((opacity[from] | opacity[to]) & SHAPED) == 0) {
            return false;
        }
        return Shapes.faceShapeOccludes(
                LightEngine.getOcclusionShape(state(from), direction),
                LightEngine.getOcclusionShape(state(to), direction.getOpposite()));
    }

    private BlockState state(int cell) {
        int x = minX + cell % width;
        int z = minZ + cell / width % width;
        int y = minY + cell / (width * width);
        return chunks.get(x >> 4, z >> 4).getBlockState(new BlockPos(x, y, z));
    }
}
