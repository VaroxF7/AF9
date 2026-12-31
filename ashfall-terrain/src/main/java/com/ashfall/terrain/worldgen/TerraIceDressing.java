package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraIceCaveBlocks;
import com.ashfall.terrain.block.FrostPlumeBlock;
import com.ashfall.terrain.block.HangingIceBlock;
import com.ashfall.terrain.block.IceEdgedBlock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * What grows in the ice caves, on every floor, roof and wall made of their blocks: glow crystals on ice, glow sprouts, frost plumes and shrubs on rime and
 * rock, icicle curtains under ice and frostbeards under bare rock, each in patches with empty floor between them; and the torn edges of the ice on the rock beside it. With Immersive
 * Weathering also its icicles, frost on bare rock, and frozen ground with frosty grass and ferns. A
 * function of the position and the seed, so it does not matter which chunk comes first. Runs after the materials ({@link TerraIceCaverns#skin},
 * {@link TerraCaveBiomes}).
 */
final class TerraIceDressing {
    /** nothing grows this close under the ground in a shaft that opens there: the far terrain, which shows the shaft, does not know it */
    private static final int BARE_UNDER_GROUND = 40;

    private final WorldGenLevel level;
    private final StructureManager structures;
    private final NoiseGenerator n;
    private final long seed;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** noise of the patches at the current cell (small and wide) and its hash */
    private float patch, field;
    private long hash;

    private TerraIceDressing(WorldGenLevel level, StructureManager structures, TerraBiomeSource biomes) {
        this.level = level;
        this.structures = structures;
        this.n = biomes.getTerrainNoise();
        this.seed = biomes.seedValue();
    }

    /** Immersive Weathering's blocks, each air when the mod is not there. Looked up at the first use, when the registries are filled. */
    static final class Weathering {
        static final BlockState ICICLE = block("icicle"), FROST = block("frost"), PERMAFROST = block("permafrost"), FROSTY_GRASS = block("frosty_grass"),
                FROSTY_FERN = block("frosty_fern");

        private Weathering() {}

        private static BlockState block(String path) {
            return TerraColumns.iw(path, Blocks.AIR.defaultBlockState());
        }

        /** What this class puts into cave air: a neighbour chunk still sees open space there. */
        static boolean isGrowth(BlockState s) {
            Block b = s.getBlock();
            return b == ICICLE.getBlock() || b == FROST.getBlock() || b == FROSTY_GRASS.getBlock() || b == FROSTY_FERN.getBlock();
        }
    }

    /** @param surfaceOnly just the edges in the shafts that open at the surface, for the far terrain */
    static void populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, StructureManager structures, boolean surfaceOnly) {
        TerraIceDressing d = new TerraIceDressing(level, structures, biomes);
        TerraSections icy = new TerraSections(level, TerraIceCaveBlocks::isMaterial);
        int bottom = level.getMinY() + 1, top = (level.getMaxY() + 1) - 2;
        // one block over the rim: the edges there depend on this chunk's materials, whichever chunk comes first
        for (int x = chunk.getMinBlockX() - 1; x <= chunk.getMaxBlockX() + 1; x++) {
            for (int z = chunk.getMinBlockZ() - 1; z <= chunk.getMaxBlockZ() + 1; z++) {
                boolean mine = x >> 4 == chunk.x() && z >> 4 == chunk.z();
                int ground = TerraIceCaverns.openGround(biomes, x, z);
                if (surfaceOnly && ground == Integer.MAX_VALUE) continue;
                int y = icy.up(x, bottom, z);
                while (y != TerraSections.NONE_ABOVE && y <= top) {
                    BlockState s = d.get(x, y, z);
                    if (TerraIceCaveBlocks.isMaterial(s)) {
                        if (s.getBlock() instanceof IceEdgedBlock edged && TerraCaveBiomes.isCaveSpace(d.get(x, y + 1, z))) {
                            level.setBlock(d.pos.set(x, y, z), edged.withEdges(level, new BlockPos(x, y, z)), 2);
                        }
                        if (mine && !surfaceOnly && y < ground - BARE_UNDER_GROUND) d.grow(x, y, z, s);
                    }
                    y = icy.up(x, y + 1, z);
                }
            }
        }
    }

    private BlockState get(int x, int y, int z) {
        return this.level.getBlockState(this.pos.set(x, y, z));
    }

    private boolean free(int x, int y, int z) {
        return get(x, y, z).is(Blocks.CAVE_AIR);
    }

    /** a value 0..1 of the current cell */
    private float roll(int salt) {
        return TerraIceSystem.unit(this.hash, salt);
    }

    private void look(int x, int y, int z) {
        this.patch = this.n.noise3(x / 6.5f + 210.4f, y / 6.5f - 61.7f, z / 6.5f + 5.3f);
        this.field = this.n.noise3(x / 13f - 88.2f, y / 13f + 402.9f, z / 13f + 17.6f);
        this.hash = TerraIceSystem.hash(this.seed ^ 0x1CE6A7DE5L, x, y, z);
    }

    private void grow(int x, int y, int z, BlockState s) {
        boolean ice = TerraIceCaveBlocks.isGlacierIce(s);
        if (free(x, y + 1, z)) {
            look(x, y + 1, z);
            floor(x, y + 1, z, s, ice);
        }
        if (free(x, y - 1, z)) {
            look(x, y - 1, z);
            roof(x, y - 1, z, s, ice);
        }
        if (!ice) {
            if (TerraIceCaveBlocks.is(s, TerraIceCaveBlocks.FROSTROCK)) frostWalls(x, y, z);
            return;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int ax = x + d.getStepX(), az = z + d.getStepZ();
            // walls: now and then a crystal in a crystal patch, only inside this chunk
            if ((ax >> 4) != (x >> 4) || (az >> 4) != (z >> 4) || !free(ax, y, az)) continue;
            look(ax, y, az);
            if (this.patch > 0.30f && roll(1) < 0.03f && !structureAt(ax, y, az)) crystal(ax, y, az, d);
        }
    }

    private void floor(int x, int y, int z, BlockState below, boolean ice) {
        boolean rime = TerraIceCaveBlocks.is(below, TerraIceCaveBlocks.RIME), lake = TerraIceCaveBlocks.is(below, TerraIceCaveBlocks.LAKE_ICE);
        float r = roll(1);
        if (lake) {
            if (r < 0.012f && !structureAt(x, y, z)) put(x, y, z, TerraIceCaveBlocks.ICE_STUMP);
            return;
        }
        RegistryObject<Block> plant = null;
        if ((ice || rime) && this.patch > 0.17f && r < 0.13f) {
            if (!structureAt(x, y, z)) crystal(x, y, z, Direction.UP);
            return;
        }
        if (!ice && !rime && this.field > 0.16f && frozenGround(x, y, z, r)) return;
        if (this.patch > 0.05f && r < 0.06f) {
            plant = TerraIceCaveBlocks.GLOW_SPROUT;
        } else if (!ice && this.field < -0.05f && r < 0.24f) {
            if (r < 0.17f) {
                boolean tall = free(x, y + 1, z) && free(x, y + 2, z) && roll(3) < 0.55f;
                BlockState plume = (roll(2) < 0.66f ? TerraIceCaveBlocks.FROST_PLUME : TerraIceCaveBlocks.ROSE_PLUME).get().defaultBlockState();
                if (!structureAt(x, y, z)) this.level.setBlock(this.pos.set(x, y, z), plume.setValue(FrostPlumeBlock.TALL, tall), 2);
                return;
            }
            plant = TerraIceCaveBlocks.FROST_FEATHER;
        } else if (!ice && !rime && r > 0.965f) {
            plant = TerraIceCaveBlocks.FROZEN_SHRUB;
        } else if ((ice || rime) && r > 0.972f && r <= 0.985f && !Weathering.ICICLE.isAir()) {
            if (!structureAt(x, y, z)) icicle(x, y, z, Direction.UP, 1 + (int) (2.2f * roll(7)));
            return;
        } else if ((ice || rime) && r > 0.985f) {
            plant = TerraIceCaveBlocks.ICE_STUMP;
        }
        if (plant != null && !structureAt(x, y, z)) put(x, y, z, plant);
    }

    private void roof(int x, int y, int z, BlockState above, boolean ice) {
        float r = roll(4);
        boolean rimed = TerraIceCaveBlocks.is(above, TerraIceCaveBlocks.RIMED_FROSTROCK), rock = TerraIceCaveBlocks.is(above, TerraIceCaveBlocks.FROSTROCK);
        if (ice && this.patch > 0.33f && r > 0.965f) {
            if (!structureAt(x, y, z)) crystal(x, y, z, Direction.DOWN);
        } else if ((ice || rimed) && this.patch > 0.10f && r > 0.80f && r < 0.92f && !Weathering.ICICLE.isAir()) {
            if (!structureAt(x, y, z)) icicle(x, y, z, Direction.DOWN, 1 + (int) (4.5f * roll(7) * (0.4f + this.patch)));
        } else if ((ice || rimed) && r < (this.patch > 0.14f ? 0.45f : 0.03f)) {
            hang(x, y, z, TerraIceCaveBlocks.ICICLE_CURTAIN, 1 + (int) (3f * roll(5) * roll(5) + 0.35f));
        } else if (rock && this.patch > 0.12f && r < 0.42f) {
            hang(x, y, z, TerraIceCaveBlocks.FROSTBEARD, 1 + (int) (4f * roll(5)));
        } else if (rock) {
            frost(x, y, z, Direction.UP);
        }
    }

    /** Immersive Weathering's frozen ground in place of rock or till, with its frosty plants, which stand on nothing else here. */
    private boolean frozenGround(int x, int y, int z, float r) {
        if (Weathering.PERMAFROST.isAir() || TerraCaveBiomes.isCaveSpace(get(x, y - 2, z)) || structureAt(x, y, z)) return false; // it falls when it thaws
        this.level.setBlock(this.pos.set(x, y - 1, z), Weathering.PERMAFROST, 2);
        if (r < 0.30f) {
            BlockState plant = r < 0.20f ? Weathering.FROSTY_GRASS : Weathering.FROSTY_FERN;
            if (!plant.isAir()) this.level.setBlock(this.pos.set(x, y, z), plant, 2);
        }
        return true;
    }

    /** One of Immersive Weathering's icicles, from its foot to its tip; it leaves two blocks of air before whatever is opposite. */
    private void icicle(int x, int y, int z, Direction tip, int length) {
        int room = 0, step = tip.getStepY();
        while (room < length + 2 && free(x, y + step * room, z)) room++;
        length = Math.min(length, room - 2);
        for (int i = 0; i < length; i++) {
            int left = length - 1 - i;
            SpeleothemThickness part = left == 0 ? SpeleothemThickness.TIP : left == 1 ? SpeleothemThickness.FRUSTUM : i == 0 ? SpeleothemThickness.BASE : SpeleothemThickness.MIDDLE;
            this.level.setBlock(this.pos.set(x, y + step * i, z), Weathering.ICICLE.setValue(PointedDripstoneBlock.TIP_DIRECTION, tip)
                    .setValue(PointedDripstoneBlock.THICKNESS, part), 2);
        }
    }

    /** Frost on the sides of a block of bare rock. Over the rim of the chunk only where nothing can stand or hang, so that the neighbour's growths are not in its way. */
    private void frostWalls(int x, int y, int z) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int ax = x + d.getStepX(), az = z + d.getStepZ();
            boolean mine = (ax >> 4) == (x >> 4) && (az >> 4) == (z >> 4);
            if (!mine && !(free(ax, y - 1, az) && free(ax, y + 1, az))) continue;
            look(ax, y, az);
            frost(ax, y, az, d.getOpposite());
        }
    }

    /** Immersive Weathering's frost in the current cell, on the face towards the rock, in patches. */
    private void frost(int x, int y, int z, Direction rock) {
        if (Weathering.FROST.isAir() || this.field < 0.10f || roll(8) > 0.25f + 2.5f * (this.field - 0.10f)) return;
        BlockState there = get(x, y, z);
        BlockState s = there.is(Weathering.FROST.getBlock()) ? there : there.is(Blocks.CAVE_AIR) ? Weathering.FROST : null;
        if (s == null || structureAt(x, y, z)) return;
        this.level.setBlock(this.pos.set(x, y, z), s.setValue(MultifaceBlock.getFaceProperty(rock), true), 2);
    }

    /** One of the three sizes: big ones in the middle of a patch, shards at its rim. */
    private void crystal(int x, int y, int z, Direction facing) {
        float size = roll(6) + (this.patch - 0.30f);
        RegistryObject<Block> block = size > 0.42f ? TerraIceCaveBlocks.GLOW_CRYSTAL : size > 0.12f ? TerraIceCaveBlocks.SMALL_CRYSTAL : TerraIceCaveBlocks.CRYSTAL_SHARDS;
        this.level.setBlock(this.pos.set(x, y, z), block.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, facing), 2);
    }

    /** A curtain down from a roof; it leaves three blocks of air over the floor, or stays one block short. */
    private void hang(int x, int y, int z, RegistryObject<Block> block, int length) {
        int room = 0;
        while (room < length + 3 && free(x, y - room, z)) room++;
        length = Math.min(length, Math.max(1, room - 3));
        if (room < 2 || structureAt(x, y, z)) return;
        for (int i = 0; i < length; i++) {
            this.level.setBlock(this.pos.set(x, y - i, z), block.get().defaultBlockState().setValue(HangingIceBlock.PART, HangingIceBlock.Part.of(i, length)), 2);
        }
    }

    private void put(int x, int y, int z, RegistryObject<Block> block) {
        this.level.setBlock(this.pos.set(x, y, z), block.get().defaultBlockState(), 2);
    }

    private boolean structureAt(int x, int y, int z) {
        return this.structures != null && GameStructures.anyAt(this.structures, this.pos.set(x, y, z));
    }
}
