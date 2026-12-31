package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Big vibrant caverns under mild land: the shaft, the winding passage, the terraced hall and the low room of the glacier caves ({@link TerraIceSystem}) in natural rock, with
 * bodies of flowstone where the glacier caves have ice and a held stream where they have a frozen one. They are closed: all of it lies under
 * {@link TerraIceSystem#ROOF_MARGIN} blocks of rock, so the far terrain knows nothing of them. The way in is any cave that crosses them.
 *
 * <p>The hollows are carved with the other caves; the materials come with the decoration ({@link #skin}), when the rock layers and the ores are in place. What the skin leaves
 * bare is dressed like every other cave ({@link TerraRockCaves}), only wetter. Biome {@code ashfall_terrain:vibrant_caverns}. Written for Terra, no code of another mod.
 */
public final class TerraVibrantCaverns {
    /** share of the cells (in percent) that try to hold a vibrant cavern: one about every 350 blocks where the land suits them */
    private static final int SHARE = 50;
    /** share of the vibrant caverns in other rock than limestone, marble and the like that have flowstone all the same */
    private static final float FLOWSTONE_IN_OTHER_ROCK = 0.35f;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    private static final TerraCaveGrid GRID = new TerraCaveGrid(SHARE, 0f, 3, biomes -> new TerraIceSystem.Land() {
        @Override
        public int ground(int x, int z) {
            return biomes.groundAt(x, z);
        }

        @Override
        public float coldness(int x, int z) {
            return biomes.vibrantLand(x, z);
        }
    });

    private TerraVibrantCaverns() {}

    static TerraIceSystem systemOf(TerraBiomeSource biomes, int gx, int gz) {
        return GRID.systemOf(biomes, gx, gz);
    }

    private static TerraIceSystem systemAt(TerraBiomeSource biomes, int x, int z) {
        return GRID.around(biomes, x, z, s -> s.covers(x, z) ? s : null);
    }

    /** True when a vibrant cavern may reach a column, for others that need the place to themselves. */
    static boolean near(TerraBiomeSource biomes, int x, int z) {
        return systemAt(biomes, x, z) != null;
    }

    /** True in and close around the hollows of a vibrant cavern, for the biome. */
    public static boolean contains(TerraBiomeSource biomes, int x, int y, int z) {
        return GRID.around(biomes, x, z, s -> s.contains(x, y, z) ? s : null) != null;
    }

    /** Carves the vibrant cavern through one column up to {@code highest}, after the noise caves. Its bodies and floors are plain stone until the decoration. */
    public static void carve(TerraColumns.Column col, TerraBiomeSource biomes, int wx, int wz, int minY, int highest) {
        TerraIceSystem.Column c = GRID.around(biomes, wx, wz, s -> s.covers(wx, wz) ? s.column(biomes.getTerrainNoise(), wx, wz) : null);
        if (c == null) return;
        for (int y = Math.max(c.minY, minY + TerraCaveField.FLOOR_MARGIN); y <= Math.min(c.maxY(), highest); y++) {
            byte cell = c.at(y);
            if (cell == TerraIceSystem.NONE) continue;
            BlockState cur = col.get(y);
            if (cell == TerraIceSystem.AIR) {
                if (!cur.isAir() && !cur.is(Blocks.BEDROCK)) col.set(y, CAVE_AIR);
            } else if (c.fixedAt(y) && (cur.isAir() || !cur.getFluidState().isEmpty())) {
                col.set(y, y < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE);
            }
        }
    }

    /** Flowstone, moss, gravel and the stream, in the natural rock of this chunk only: ores stay in sight. */
    static void skin(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes) {
        NoiseGenerator noise = biomes.getTerrainNoise();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                TerraIceSystem s = systemAt(biomes, x, z);
                TerraIceSystem.Column c = s == null ? null : s.column(noise, x, z);
                if (c == null) continue;
                boolean dripped = TerraIceSystem.unit(s.hash, 90) < FLOWSTONE_IN_OTHER_ROCK;
                for (int y = Math.max(c.minY, level.getMinBuildHeight() + TerraCaveField.FLOOR_MARGIN); y < c.maxY(); y++) {
                    byte cell = c.at(y);
                    if (cell <= TerraIceSystem.AIR) continue;
                    boolean open = c.at(y + 1) == TerraIceSystem.AIR, body = c.bodyAt(y);
                    if (!open && !body) continue; // walls and roofs: TerraRockCaves
                    BlockState cur = level.getBlockState(pos.set(x, y, z));
                    TerraRockCaveBlocks.Rock rock = TerraRockCaveBlocks.rockOf(cur);
                    if (rock == null) continue;
                    BlockState now = null;
                    if (body) {
                        if (dripped || rock.carbonate()) now = TerraRockCaves.flowstone(noise, x, y, z, 0f);
                    } else if (cell == TerraIceSystem.LAKE) {
                        now = TerraConfig.rockCavePools && level.getBlockState(pos.set(x, y + 1, z)).isAir() && TerraRockCaves.held(level, pos, x, y, z) ? WATER
                                : rock.gravel();
                    } else if (cell == TerraIceSystem.RIME) {
                        now = Blocks.MOSS_BLOCK.defaultBlockState();
                    } else if (cell == TerraIceSystem.TILL) {
                        now = rock.gravel();
                    }
                    if (now == null || TerraRockCaves.falls(now) && !TerraRockCaves.carries(level.getBlockState(pos.set(x, y - 1, z)))) continue;
                    level.setBlock(pos.set(x, y, z), now, 2);
                }
            }
        }
    }
}
