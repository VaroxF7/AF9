package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenIceCaveBlocks;
import novigen.block.FrostPlumeBlock;
import novigen.block.HangingIceBlock;
import novigen.block.IceEdgedBlock;
import novigen.util.NoiseGenerator;

/**
 * What grows in the ice caves, on every floor, roof and wall made of their blocks: glow crystals on ice, glow sprouts, frost plumes and shrubs on rime and
 * rock, icicle curtains under ice and frostbeards under bare rock, each in patches with empty floor between them; and the torn edges of the ice on the rock beside it. A
 * function of the position and the seed, so it does not matter which chunk comes first. Runs after the materials ({@link NovigenIceCaverns#skin},
 * {@link NovigenCaveBiomes}).
 */
final class NovigenIceDressing {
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

    private NovigenIceDressing(WorldGenLevel level, StructureManager structures, NovigenBiomeSource biomes) {
        this.level = level;
        this.structures = structures;
        this.n = biomes.getTerrainNoise();
        this.seed = biomes.seedValue();
    }

    /** @param surfaceOnly just the edges in the shafts that open at the surface, for the far terrain */
    static void populateChunk(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, StructureManager structures, boolean surfaceOnly) {
        NovigenIceDressing d = new NovigenIceDressing(level, structures, biomes);
        NovigenSections icy = new NovigenSections(level, NovigenIceCaveBlocks::isMaterial);
        int bottom = level.getMinBuildHeight() + 1, top = level.getMaxBuildHeight() - 2;
        // one block over the rim: the edges there depend on this chunk's materials, whichever chunk comes first
        for (int x = chunk.getMinBlockX() - 1; x <= chunk.getMaxBlockX() + 1; x++) {
            for (int z = chunk.getMinBlockZ() - 1; z <= chunk.getMaxBlockZ() + 1; z++) {
                boolean mine = x >> 4 == chunk.x && z >> 4 == chunk.z;
                int ground = NovigenIceCaverns.openGround(biomes, x, z);
                if (surfaceOnly && ground == Integer.MAX_VALUE) continue;
                int y = icy.up(x, bottom, z);
                while (y != NovigenSections.NONE_ABOVE && y <= top) {
                    BlockState s = d.get(x, y, z);
                    if (NovigenIceCaveBlocks.isMaterial(s)) {
                        if (s.getBlock() instanceof IceEdgedBlock edged && NovigenCaveBiomes.isCaveSpace(d.get(x, y + 1, z))) {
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
        return NovigenIceSystem.unit(this.hash, salt);
    }

    private void look(int x, int y, int z) {
        this.patch = this.n.noise3(x / 6.5f + 210.4f, y / 6.5f - 61.7f, z / 6.5f + 5.3f);
        this.field = this.n.noise3(x / 13f - 88.2f, y / 13f + 402.9f, z / 13f + 17.6f);
        this.hash = NovigenIceSystem.hash(this.seed ^ 0x1CE6A7DE5L, x, y, z);
    }

    private void grow(int x, int y, int z, BlockState s) {
        boolean ice = NovigenIceCaveBlocks.isGlacierIce(s);
        if (free(x, y + 1, z)) {
            look(x, y + 1, z);
            floor(x, y + 1, z, s, ice);
        }
        if (free(x, y - 1, z)) {
            look(x, y - 1, z);
            roof(x, y - 1, z, s, ice);
        }
        if (!ice) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int ax = x + d.getStepX(), az = z + d.getStepZ();
            // walls: now and then a crystal in a crystal patch, only inside this chunk
            if ((ax >> 4) != (x >> 4) || (az >> 4) != (z >> 4) || !free(ax, y, az)) continue;
            look(ax, y, az);
            if (this.patch > 0.30f && roll(1) < 0.03f && !structureAt(ax, y, az)) crystal(ax, y, az, d);
        }
    }

    private void floor(int x, int y, int z, BlockState below, boolean ice) {
        boolean rime = NovigenIceCaveBlocks.is(below, NovigenIceCaveBlocks.RIME), lake = NovigenIceCaveBlocks.is(below, NovigenIceCaveBlocks.LAKE_ICE);
        float r = roll(1);
        if (lake) {
            if (r < 0.012f && !structureAt(x, y, z)) put(x, y, z, NovigenIceCaveBlocks.ICE_STUMP);
            return;
        }
        RegistryObject<Block> plant = null;
        if ((ice || rime) && this.patch > 0.17f && r < 0.13f) {
            if (!structureAt(x, y, z)) crystal(x, y, z, Direction.UP);
            return;
        }
        if (this.patch > 0.05f && r < 0.06f) {
            plant = NovigenIceCaveBlocks.GLOW_SPROUT;
        } else if (!ice && this.field < -0.05f && r < 0.24f) {
            if (r < 0.17f) {
                boolean tall = free(x, y + 1, z) && free(x, y + 2, z) && roll(3) < 0.55f;
                BlockState plume = (roll(2) < 0.66f ? NovigenIceCaveBlocks.FROST_PLUME : NovigenIceCaveBlocks.ROSE_PLUME).get().defaultBlockState();
                if (!structureAt(x, y, z)) this.level.setBlock(this.pos.set(x, y, z), plume.setValue(FrostPlumeBlock.TALL, tall), 2);
                return;
            }
            plant = NovigenIceCaveBlocks.FROST_FEATHER;
        } else if (!ice && !rime && r > 0.965f) {
            plant = NovigenIceCaveBlocks.FROZEN_SHRUB;
        } else if ((ice || rime) && r > 0.985f) {
            plant = NovigenIceCaveBlocks.ICE_STUMP;
        }
        if (plant != null && !structureAt(x, y, z)) put(x, y, z, plant);
    }

    private void roof(int x, int y, int z, BlockState above, boolean ice) {
        float r = roll(4);
        boolean rimed = NovigenIceCaveBlocks.is(above, NovigenIceCaveBlocks.RIMED_FROSTROCK), rock = NovigenIceCaveBlocks.is(above, NovigenIceCaveBlocks.FROSTROCK);
        if (ice && this.patch > 0.33f && r > 0.965f) {
            if (!structureAt(x, y, z)) crystal(x, y, z, Direction.DOWN);
        } else if ((ice || rimed) && r < (this.patch > 0.14f ? 0.45f : 0.03f)) {
            hang(x, y, z, NovigenIceCaveBlocks.ICICLE_CURTAIN, 1 + (int) (3f * roll(5) * roll(5) + 0.35f));
        } else if (rock && this.patch > 0.12f && r < 0.42f) {
            hang(x, y, z, NovigenIceCaveBlocks.FROSTBEARD, 1 + (int) (4f * roll(5)));
        }
    }

    /** One of the three sizes: big ones in the middle of a patch, shards at its rim. */
    private void crystal(int x, int y, int z, Direction facing) {
        float size = roll(6) + (this.patch - 0.30f);
        RegistryObject<Block> block = size > 0.42f ? NovigenIceCaveBlocks.GLOW_CRYSTAL : size > 0.12f ? NovigenIceCaveBlocks.SMALL_CRYSTAL : NovigenIceCaveBlocks.CRYSTAL_SHARDS;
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
        return this.structures != null && this.structures.hasAnyStructureAt(this.pos.set(x, y, z));
    }
}
