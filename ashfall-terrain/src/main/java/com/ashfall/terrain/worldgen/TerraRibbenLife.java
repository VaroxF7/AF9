package com.ashfall.terrain.worldgen;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.block.FrostPlumeBlock;
import com.ashfall.terrain.block.WidePlantBlock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * What grows on the Acidic Plain: groves of small trees with red and orange crowns (Dynamic Trees where that mod is installed), bushes one and two blocks wide in groups, and red grass and fern in patches with bare ground between
 * them. Every plant stands in the turf, soil or moss of the island ({@link TerraAcidicGround}). Placed in real chunks and by SeedGen alike: the rolls are a function of the seed
 * and the column, the kinds follow slow noise.
 */
final class TerraRibbenLife {
    private static final Predicate<BlockState> FREE = BlockState::isAir;

    /** the species of Dynamic Trees, in trees/ashfall_terrain (tools/ribben_trees.py) */
    private static final Identifier RIBBENWOOD = Identifier.fromNamespaceAndPath("ashfall_terrain", "ribbenwood");
    private static final Identifier EMBERWOOD = Identifier.fromNamespaceAndPath("ashfall_terrain", "emberwood");

    private final WorldGenLevel level;
    private final TerraBiomeSource biomes;
    private final NoiseGenerator n;
    private final long seed;
    private final int seaLevel;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private TerraRibbenLife(WorldGenLevel level, TerraBiomeSource biomes, int seaLevel) {
        this.level = level;
        this.biomes = biomes;
        this.n = biomes.getTerrainNoise();
        this.seed = biomes.seedValue();
        this.seaLevel = seaLevel;
    }

    static void populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, int seaLevel) {
        if (TerraBlocks.state(TerraRibbenBlocks.GRASS) == null) return; // registry not available (unit tests)
        TerraRibbenLife life = new TerraRibbenLife(level, biomes, seaLevel);
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        life.trees(chunk);
        life.bushes(minX, minZ);
        life.cover(minX, minZ);
    }

    private float roll(long hash, int salt) {
        return TerraIceSystem.unit(hash, salt);
    }

    private long hash(int x, int z, int salt) {
        return TerraIceSystem.hash(this.seed ^ 0x52424CL, x, salt, z);
    }

    /** The height of the first block over the ground where that is land of the island, else {@link Integer#MIN_VALUE}. */
    private int over(int x, int z) {
        int y = this.biomes.heightAt(x, z, this.seaLevel);
        if (y <= this.seaLevel) return Integer.MIN_VALUE;
        return this.level.getBlockState(this.pos.set(x, y + 1, z)).isAir() ? y + 1 : Integer.MIN_VALUE;
    }

    private BlockState ground(int x, int y, int z) {
        return this.level.getBlockState(this.pos.set(x, y - 1, z));
    }

    private static boolean soil(BlockState s) {
        return TerraRibbenBlocks.is(s, TerraRibbenBlocks.TURF) || TerraRibbenBlocks.is(s, TerraRibbenBlocks.MOSS) || TerraRibbenBlocks.is(s, TerraRibbenBlocks.SOIL);
    }

    // ------------------------------------------------------------------ trees

    /** Where a tree would like to stand, how far its branches may go sideways, and who gives way when two are too near to each other. */
    private record Spot(int x, int z, long hash, boolean ember, int reach, float rank) {}

    /** The one spot of a square of 8 x 8 blocks, or null: many in a grove, a lone one now and then elsewhere. */
    private Spot spot(int squareX, int squareZ) {
        long h = hash(squareX, squareZ, 1);
        int x = squareX * 8 + (int) (roll(h, 1) * 8.0f), z = squareZ * 8 + (int) (roll(h, 2) * 8.0f);
        float grove = this.n.noise2(x / 71.0f + 19.0f, z / 71.0f - 63.0f) + 0.3f * this.n.noise2(x / 19.0f, z / 19.0f + 8.0f);
        if (roll(h, 3) > (grove > 0.18f ? 0.80f : 0.045f)) return null;
        boolean ember = this.n.noise2(x / 96.0f - 57.0f, z / 96.0f + 14.0f) + (roll(h, 4) - 0.5f) * 0.5f > 0.12f;
        return new Spot(x, z, h, ember, ember ? 2 + (int) (roll(h, 5) * 2.0f) : 3 + (int) (roll(h, 5) * 3.0f), roll(h, 10));
    }

    /** Branches of two trees must not meet (Dynamic Trees would take them for one tree), so of two spots that near only the higher in rank is used. */
    private boolean hasRoom(Spot spot, int squareX, int squareZ) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Spot other = dx == 0 && dz == 0 ? null : spot(squareX + dx, squareZ + dz);
                if (other != null && other.rank >= spot.rank && Math.max(Math.abs(other.x - spot.x), Math.abs(other.z - spot.z)) < spot.reach + other.reach + 2) return false;
            }
        }
        return true;
    }

    private void trees(ChunkPos chunk) {
        boolean dynamic = TerraDynamicTrees.isAvailable();
        for (int i = 0; i < 4; i++) {
            int squareX = chunk.x() * 2 + (i & 1), squareZ = chunk.z() * 2 + (i >> 1);
            Spot spot = spot(squareX, squareZ);
            if (spot == null || !hasRoom(spot, squareX, squareZ)) continue;
            int y = over(spot.x, spot.z);
            if (y == Integer.MIN_VALUE) continue;
            BlockState ground = ground(spot.x, y, spot.z);
            if (!soil(ground)) continue;
            if (dynamic) {
                Direction facing = Direction.from2DDataValue((int) (roll(spot.hash, 6) * 4.0f));
                TerraDynamicTrees.tryPlaceSpecies(this.level, chunk, spot.ember ? EMBERWOOD : RIBBENWOOD, new BlockPos(spot.x, y, spot.z), ground, facing, spot.reach);
            } else {
                tree(spot.x, y, spot.z, spot.hash, spot.ember);
            }
        }
    }

    /** The tree of a game without Dynamic Trees: a pale trunk that bends once, and one or two flat cushions of leaves on it. */
    private void tree(int x, int y, int z, long h, boolean ember) {
        int height = 3 + (int) (roll(h, 5) * (ember ? 3.0f : 4.6f));
        for (int k = 0; k <= height; k++) if (!this.level.getBlockState(this.pos.set(x, y + k, z)).isAir()) return;
        BlockState log = TerraRibbenBlocks.LOG.get().defaultBlockState();
        BlockState leaf = (ember ? TerraRibbenBlocks.EMBER_LEAVES : TerraRibbenBlocks.LEAVES).get().defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        Direction bend = Direction.from2DDataValue((int) (roll(h, 6) * 4.0f));
        int bendAt = height > 3 ? 1 + (int) (roll(h, 7) * (height - 2)) : height;
        int tx = x, tz = z;
        for (int k = 0; k < height; k++) {
            this.level.setBlock(this.pos.set(tx, y + k, tz), log, 2);
            if (k == bendAt) {
                tx += bend.getStepX();
                tz += bend.getStepZ();
                this.level.setBlock(this.pos.set(tx, y + k, tz), log, 2);
            }
        }
        // the crown sits on the last log
        float wide = (ember ? 2.3f : 2.6f) + roll(h, 8) * 1.1f;
        cushion(tx, y + height, tz, wide, ember ? 1.9f : 1.35f, leaf, h, 20);
        if (height >= 5) {
            Direction side = Direction.from2DDataValue((int) (roll(h, 9) * 4.0f));
            cushion(tx + side.getStepX() * 2, y + height - 2, tz + side.getStepZ() * 2, wide * 0.62f, 1.0f, leaf, h, 40);
        }
    }

    /** Leaves in a flattened ball with a ragged rim, only into air. */
    private void cushion(int cx, int cy, int cz, float wide, float high, BlockState leaf, long h, int salt) {
        int r = (int) Math.ceil(wide), up = (int) Math.ceil(high);
        for (int dy = -1; dy <= up; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    float v = dy < 0 ? dy * 1.45f / high : dy / high;
                    float d = (dx * dx + dz * dz) / (wide * wide) + v * v;
                    if (d > 1.0f || d > 0.62f && roll(h, salt + (dx + 5) * 121 + (dz + 5) * 11 + dy) < 0.30f) continue;
                    if (this.level.getBlockState(this.pos.set(cx + dx, cy + dy, cz + dz)).isAir()) this.level.setBlock(this.pos, leaf, 2);
                }
            }
        }
    }

    // ------------------------------------------------------------------ bushes

    /** Which bush grows in a place: each kind has ground of its own, so they stand in groups of one kind. */
    private static RegistryObject<Block> kind(float a, boolean wide) {
        if (a < -0.22f) return wide ? TerraRibbenBlocks.GIANT_FINGERS : TerraRibbenBlocks.FINGERS;
        if (a < 0.10f) return wide ? TerraRibbenBlocks.PARASOLS : TerraRibbenBlocks.FINGERS;
        if (a < 0.38f) return wide ? TerraRibbenBlocks.GIANT_TRUMPETS : TerraRibbenBlocks.CUPS;
        return wide ? TerraRibbenBlocks.RIBBONS : TerraRibbenBlocks.CUPS;
    }

    private void bushes(int minX, int minZ) {
        for (int i = 0; i < 26; i++) {
            long h = hash(minX + i, minZ, 2);
            boolean wide = i < 9;
            int x = minX + (int) (roll(h, 1) * (wide ? 15.0f : 16.0f)), z = minZ + (int) (roll(h, 2) * (wide ? 15.0f : 16.0f));
            float thicket = this.n.noise2(x / 27.0f + 83.0f, z / 27.0f + 45.0f);
            if (roll(h, 3) > (thicket > 0.14f ? 0.80f : 0.07f)) continue;
            int y = over(x, z);
            if (y == Integer.MIN_VALUE || !soil(ground(x, y, z))) continue;
            RegistryObject<Block> plant = kind(this.n.noise2(x / 44.0f - 9.0f, z / 44.0f + 71.0f) + (roll(h, 4) - 0.5f) * 0.12f, wide);
            if (wide) {
                if (!put(this.level, new BlockPos(x, y, z), plant, FREE)) continue;
            } else {
                this.level.setBlock(this.pos.set(x, y, z), plant.get().defaultBlockState(), 2);
            }
        }
    }

    /** Puts a plant two blocks wide with its north-west corner at {@code root}, when all of it has room and ground. */
    static boolean put(WorldGenLevel level, BlockPos root, RegistryObject<Block> plant, Predicate<BlockState> free) {
        WidePlantBlock block = (WidePlantBlock) plant.get();
        for (int i = 0; i < 4; i++) { // the ground first: fits() asks a shape of it that a world in memory does not keep
            if (!TerraRibbenBlocks.isGround(level.getBlockState(root.offset(i & 1, -1, i >> 1)))) return false;
        }
        if (!block.fits(level, root, free)) return false;
        block.place(level, root, 2);
        return true;
    }

    // ------------------------------------------------------------------ grass, fern, small crystals

    private void cover(int minX, int minZ) {
        for (int i = 0; i < 256; i++) {
            int x = minX + (i & 15), z = minZ + (i >> 4);
            long h = hash(x, z, 3);
            float r = roll(h, 1);
            if (r > 0.62f) continue;
            float meadow = this.n.noise2(x / 21.0f - 35.0f, z / 21.0f + 57.0f) + 0.35f * this.n.noise2(x / 6.0f + 5.0f, z / 6.0f - 7.0f);
            float ferny = this.n.noise2(x / 38.0f + 121.0f, z / 38.0f - 17.0f);
            if (meadow < -0.12f && r > 0.02f) continue;
            int y = over(x, z);
            if (y == Integer.MIN_VALUE) continue;
            BlockState ground = ground(x, y, z);
            if (TerraRibbenBlocks.is(ground, TerraRibbenBlocks.PALESTONE)) {
                if (r < 0.03f && this.n.noise2(x / 9.0f + 3.0f, z / 9.0f) > 0.3f) crystal(x, y, z, r / 0.03f);
                continue;
            }
            if (!soil(ground) || TerraRibbenBlocks.is(ground, TerraRibbenBlocks.SOIL) && r > 0.12f) continue;
            float share = 0.16f + 0.46f * TerraTerrain.smooth(-0.12f, 0.55f, meadow);
            if (r > share) continue;
            RegistryObject<Block> plant = ferny > 0.12f ? TerraRibbenBlocks.FERN : TerraRibbenBlocks.GRASS;
            boolean tall = meadow > 0.30f && roll(h, 2) < 0.4f && this.level.getBlockState(this.pos.set(x, y + 1, z)).isAir();
            this.level.setBlock(this.pos.set(x, y, z), plant.get().defaultBlockState().setValue(FrostPlumeBlock.TALL, tall), 2);
        }
    }

    private void crystal(int x, int y, int z, float size) {
        BlockState s = (size < 0.2f ? TerraRibbenBlocks.CLUSTER : size < 0.55f ? TerraRibbenBlocks.SMALL_SHARDS : TerraRibbenBlocks.SPLINTERS).get().defaultBlockState();
        this.level.setBlock(this.pos.set(x, y, z), s.setValue(AmethystClusterBlock.FACING, Direction.UP), 2);
    }
}
