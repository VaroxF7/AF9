package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import com.ashfall.terrain.block.HangingIceBlock;

/**
 * Lays snow or ice over a rock prefab. It works from the shape alone, so every rock there is, and every one that is added, has its snowy and its frozen form. A block's
 * cover depends on its place in the prefab only.
 */
final class TerraRockCover {

    enum Cover {
        NONE,
        /** caps of snow on everything open to the sky, thin on the edges and deep in the corners; steep rock and what lies under an overhang stays bare */
        SNOW,
        /** rime on the tops, frozen runs of water down the walls, icicles under the overhangs */
        ICE
    }

    /** one more than the prefab's: room for the snow on its highest block */
    final int height;
    final short[] cells;
    private final int width, length, ground;
    private final List<BlockState> palette = new ArrayList<>();

    TerraRockCover(int width, int height, int length, int ground, BlockState[] stones, short[] from) {
        this.width = width;
        this.length = length;
        this.ground = ground;
        this.height = height + 1;
        cells = new short[width * length * this.height];
        for (int c = 0; c < width * length; c++) System.arraycopy(from, c * height, cells, c * this.height, height);
        for (BlockState s : stones) palette.add(s);
    }

    BlockState[] palette() {
        return palette.toArray(BlockState[]::new);
    }

    void lay(Cover cover) {
        if (cover == Cover.NONE) return;
        boolean[] solid = new boolean[cells.length];
        for (int i = 0; i < cells.length; i++) {
            BlockState s = palette.get(cells[i]);
            solid[i] = s != null && !s.isAir() && !TerraPrefab.plant(s);
        }
        BlockState ice = stone("ashfall_terrain:glacier_ice", Blocks.PACKED_ICE), deep = stone("ashfall_terrain:deep_ice", Blocks.BLUE_ICE), rime = stone("ashfall_terrain:rime", Blocks.SNOW_BLOCK);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < length; z++) {
                int c = (x * length + z) * height;
                boolean sky = true;
                for (int y = height - 2; y >= ground; y--) {
                    if (!solid[c + y]) continue;
                    if (cover == Cover.ICE && y > ground + 1 && !solid[c + y - 1]) icicles(solid, c, x, y, z);
                    boolean top = !solid[c + y + 1];
                    if (cover == Cover.ICE) freeze(solid, c, x, y, z, ice, deep);
                    if (top && sky) cap(cover, solid, c, x, y, z, rime);
                    sky = false;
                }
            }
        }
    }

    /** The highest block of a column. */
    private void cap(Cover cover, boolean[] solid, int c, int x, int y, int z, BlockState rime) {
        int beside = 0, over = 0, level = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if ((dx == 0 || dz == 0) && solid(solid, x + dx, y, z + dz)) beside++;
                if (solid(solid, x + dx, y + 1, z + dz)) over++;
                if (!solid(solid, x + dx, y + 2, z + dz) && (solid(solid, x + dx, y, z + dz) || solid(solid, x + dx, y - 1, z + dz))) level++;
            }
        }
        BlockState s = palette.get(cells[c + y]);
        boolean ground = y == this.ground;
        float drift = noise(x, y, z, 5.0f, 1);
        boolean half = s.getBlock() instanceof SlabBlock && s.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        // a tooth of rock, a steep side, or blown clean: snow lies in whole fields on the level parts, not on every step
        if (beside + over < 2 && !ground || level < (drift > 0.6f ? 4 : 6) || drift < 0.27f) return;
        boolean edge = beside < 4;
        if (cover == Cover.ICE) {
            if (half) set(c + y, slab("ashfall_terrain:rime_slab", Blocks.QUARTZ_SLAB, SlabType.BOTTOM));
            else if (drift > 0.42f || over > 2) set(c + y, rime);
            if (!half && over > 2) set(c + y + 1, snow(1 + Math.min(4, over / 2)));
            return;
        }
        if (half) {
            set(c + y, snow(edge ? 5 : 6 + Math.min(1, over / 3)));
            return;
        }
        if (drift > 0.38f || over > 1) set(c + y, Blocks.SNOW_BLOCK.defaultBlockState());
        set(c + y + 1, snow((edge ? 2 : 3) + Math.min(4, over * 2 / 3) + (drift > 0.7f && !edge ? 1 : 0)));
    }

    /** Runs of ice down the walls, some blocks wide and as long as the wall, with stone left between them; blue only in the heart of the widest. */
    private void freeze(boolean[] solid, int c, int x, int y, int z, BlockState ice, BlockState deep) {
        int open = 0;
        for (int i = 0; i < 4; i++) if (!solid(solid, x + (i == 0 ? 1 : i == 1 ? -1 : 0), y, z + (i == 2 ? 1 : i == 3 ? -1 : 0))) open++;
        if (open == 0) return;
        float run = noise(x, 0, z, 6.5f, 2) * 0.85f + noise(x, y, z, 11.0f, 3) * 0.15f;
        if (run < 0.58f) return;
        BlockState s = palette.get(cells[c + y]);
        if (s.getBlock() instanceof SlabBlock) {
            set(c + y, slab("ashfall_terrain:glacier_ice_slab", Blocks.QUARTZ_SLAB, s.getValue(SlabBlock.TYPE)));
        } else {
            set(c + y, run > 0.72f ? deep : ice);
        }
    }

    /** A curtain of icicles under a block, with free air left below its tips. */
    private void icicles(boolean[] solid, int c, int x, int y, int z) {
        BlockState from = palette.get(cells[c + y]);
        if (from.getBlock() instanceof SlabBlock && from.getValue(SlabBlock.TYPE) == SlabType.TOP || noise(x, y, z, 2.6f, 4) < 0.45f) return;
        Block curtain = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("ashfall_terrain", "icicle_curtain"));
        if (!(curtain instanceof HangingIceBlock)) return; // not registered (unit tests)
        int free = 0;
        while (free < HangingIceBlock.MAX_LENGTH && y - 1 - free > ground && !solid[c + y - 1 - free]) free++;
        int length = Math.min(free - 1, 1 + (int) (noise(x, y, z, 1.0f, 5) * 3.99f));
        for (int i = 0; i < length; i++) set(c + y - 1 - i, curtain.defaultBlockState().setValue(HangingIceBlock.PART, HangingIceBlock.Part.of(i, length)));
    }

    private boolean solid(boolean[] solid, int x, int y, int z) {
        return x >= 0 && z >= 0 && x < width && z < length && solid[(x * length + z) * height + y];
    }

    private void set(int at, BlockState state) {
        int i = palette.indexOf(state);
        if (i <= 0) { // the first one is nothing
            i = palette.size();
            palette.add(state);
        }
        cells[at] = (short) i;
    }

    private static BlockState snow(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.max(2, Math.min(7, layers)));
    }

    /** A block of Terra's, or the game's nearest one where Terra's are not registered (unit tests). */
    private static BlockState stone(String id, Block other) {
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        return (block == Blocks.AIR ? other : block).defaultBlockState();
    }

    private static BlockState slab(String id, Block other, SlabType type) {
        return stone(id, other).setValue(SlabBlock.TYPE, type);
    }

    /** Smooth noise from 0 to 1 with patches about {@code size} blocks wide. */
    private static float noise(int x, int y, int z, float size, int salt) {
        float fx = x / size, fy = y / size, fz = z / size;
        int ix = (int) Math.floor(fx), iy = (int) Math.floor(fy), iz = (int) Math.floor(fz);
        float tx = fx - ix, ty = fy - iy, tz = fz - iz;
        float sum = 0.0f;
        for (int i = 0; i < 8; i++) {
            float w = ((i & 1) == 0 ? 1 - tx : tx) * ((i & 2) == 0 ? 1 - ty : ty) * ((i & 4) == 0 ? 1 - tz : tz);
            if (w > 0.0f) sum += w * hash(ix + (i & 1), iy + (i >> 1 & 1), iz + (i >> 2), salt);
        }
        return sum;
    }

    private static float hash(int x, int y, int z, int salt) {
        int h = x * 0x27D4EB2F + y * 0x165667B1 + z * 0x9E3779B1 + salt * 0x85EBCA6B;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) & 0xFFFFFF) / (float) 0x1000000;
    }
}
