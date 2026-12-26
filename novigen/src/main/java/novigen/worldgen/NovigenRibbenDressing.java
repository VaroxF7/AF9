package novigen.worldgen;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenRibbenBlocks;
import novigen.block.FrostPlumeBlock;
import novigen.block.HangingIceBlock;
import novigen.util.NoiseGenerator;

/**
 * The look of the Ribben caves: dark rock, eaten in large areas ({@link #material}), moss floors here and there, and what grows on them: red grass and ember fern, cups that glow,
 * finger bushes, the big bushes two blocks wide, tendrils from the roofs, and crystals: small ones on every face, and shards some blocks long that push out of the walls. Between the
 * patches the floors stay empty. Everything a chunk places lies in the chunk, and where follows from the seed and the position.
 */
final class NovigenRibbenDressing {
    static final int FLOOR = 0, WALL = 1, CEILING = 2;
    private static final Predicate<BlockState> FREE = BlockState::isAir; // cave air, but a section of nothing else says plain air

    private final WorldGenLevel level;
    private final ChunkPos chunk;
    private final ChunkAccess access;
    private final List<BoundingBox> built;
    private final NoiseGenerator n;
    private final Holder<Biome> biome;
    private final long seed;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private float patch, field;
    private long hash;

    private NovigenRibbenDressing(WorldGenLevel level, ChunkPos chunk, ChunkAccess access, NovigenBiomeSource biomes, Holder<Biome> biome) {
        this.level = level;
        this.chunk = chunk;
        this.access = access;
        this.built = NovigenRibbenCaverns.pieces(level, chunk);
        this.n = biomes.getTerrainNoise();
        this.seed = biomes.seedValue();
        this.biome = biome;
    }

    /** The block a face of a cave gets, {@code k} blocks behind the face (1 = the face itself); null leaves the rock bare. */
    static BlockState material(NoiseGenerator n, int face, int k, int x, int y, int z) {
        if (!NovigenRibbenBlocks.CORRODED_ROCK.isPresent()) return null; // unit tests
        float eaten = n.noise3(x / 24.0f + 71.3f, y / 17.0f - 305.0f, z / 24.0f + 18.9f) + 0.25f * n.noise3(x / 6.0f - 9.0f, y / 6.0f + 44.0f, z / 6.0f + 3.0f);
        if (face == FLOOR && k == 1 && mossy(n, x, y, z)) return NovigenRibbenBlocks.MOSS.get().defaultBlockState();
        float vein = n.noise3(x / 11.0f - 150.0f, y / 14.0f + 8.0f, z / 11.0f + 260.0f);
        if (eaten > 0.12f && vein > 0.42f) return NovigenRibbenBlocks.SOAKED_ROCK.get().defaultBlockState();
        return eaten > -0.10f ? NovigenRibbenBlocks.CORRODED_ROCK.get().defaultBlockState() : null;
    }

    private static boolean mossy(NoiseGenerator n, int x, int y, int z) {
        return n.noise3(x / 15.0f + 33.0f, y / 22.0f + 190.0f, z / 15.0f - 77.0f) + 0.22f * n.noise3(x / 4.5f + 3.0f, y / 4.5f, z / 4.5f - 8.0f) > 0.24f;
    }

    static void populateChunk(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes) {
        Holder<Biome> biome = biomes.ribbenCaves().orElse(null);
        ChunkAccess access = biome == null || !NovigenRibbenBlocks.GRASS.isPresent() ? null : NovigenSections.chunkAt(level, chunk.x, chunk.z);
        if (access == null) return;
        NovigenRibbenDressing d = new NovigenRibbenDressing(level, chunk, access, biomes, biome);
        LevelChunkSection[] sections = access.getSections();
        boolean[] here = new boolean[sections.length];
        boolean any = false;
        for (int i = 0; i < sections.length; i++) any |= here[i] = sections[i].getBiomes().maybeHas(h -> h == biome) && sections[i].maybeHas(FREE);
        if (!any) return;
        // the long shards first, then the wide plants, then all that needs only one block
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < sections.length; i++) {
                if (!here[i]) continue;
                int from = Math.max(access.getMinBuildHeight() + 5, access.getMinBuildHeight() + (i << 4));
                for (int y = from; y < access.getMinBuildHeight() + (i << 4) + 16; y++) {
                    for (int k = 0; k < 256; k++) d.cell(pass, chunk.getMinBlockX() + (k & 15), y, chunk.getMinBlockZ() + (k >> 4));
                }
            }
        }
    }

    private BlockState get(int x, int y, int z) {
        return this.level.getBlockState(this.pos.set(x, y, z));
    }

    private boolean mine(int x, int z) {
        return x >> 4 == this.chunk.x && z >> 4 == this.chunk.z;
    }

    private boolean free(int x, int y, int z) {
        return mine(x, z) && get(x, y, z).isAir();
    }

    private float roll(int salt) {
        return NovigenIceSystem.unit(this.hash, salt);
    }

    private boolean structureAt(int x, int y, int z) {
        return NovigenRibbenCaverns.inside(this.built, x, y, z);
    }

    private static boolean rock(BlockState s) {
        return NovigenCaveBiomes.isRock(s) || NovigenRibbenBlocks.isMaterial(s);
    }

    private void cell(int pass, int x, int y, int z) {
        if (!get(x, y, z).isAir()) return;
        BlockState below = get(x, y - 1, z), above = get(x, y + 1, z);
        boolean floor = rock(below), roof = rock(above);
        if (this.access.getNoiseBiome(x >> 2, y >> 2, z >> 2) != this.biome) return;
        this.hash = NovigenIceSystem.hash(this.seed ^ 0x5249424245L, x, y, z);
        if (pass == 0) {
            if (roll(1) < 0.0045f) shard(x, y, z);
            return;
        }
        if (pass == 1 && !floor) return;
        this.patch = this.n.noise3(x / 7.0f + 510.4f, y / 7.0f - 61.7f, z / 7.0f + 5.3f);
        this.field = this.n.noise3(x / 16.0f - 388.2f, y / 16.0f + 402.9f, z / 16.0f + 17.6f);
        if (pass == 1) {
            wide(x, y, z, below);
            return;
        }
        if (floor) floor(x, y, z, below);
        else if (roof) roof(x, y, z, above);
        else wall(x, y, z);
    }

    // ------------------------------------------------------------------ shards out of the walls

    /** A tapering shard of crystal, 3 to 7 blocks long, from any face of the rock into the cave, thicker at its foot. */
    private void shard(int x, int y, int z) {
        Direction foot = null;
        int first = (int) (roll(2) * 6.0f);
        for (int i = 0; i < 6 && foot == null; i++) {
            Direction d = Direction.from3DDataValue((first + i) % 6);
            int ax = x + d.getStepX(), az = z + d.getStepZ();
            if (mine(ax, az) && NovigenCaveBiomes.isRock(get(ax, y + d.getStepY(), az)) || mine(ax, az) && NovigenRibbenBlocks.isMaterial(get(ax, y + d.getStepY(), az))
                    && !NovigenRibbenBlocks.is(get(ax, y + d.getStepY(), az), NovigenRibbenBlocks.CRYSTAL)) foot = d;
        }
        if (foot == null || structureAt(x, y, z)) return;
        float dx = -foot.getStepX() + (roll(3) - 0.5f) * 1.3f, dy = -foot.getStepY() + (roll(4) - 0.4f) * 1.3f, dz = -foot.getStepZ() + (roll(5) - 0.5f) * 1.3f;
        float s = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        int length = 3 + (int) (roll(6) * 4.99f);
        BlockState crystal = NovigenRibbenBlocks.CRYSTAL.get().defaultBlockState(), heart = NovigenRibbenBlocks.SOLID.get().defaultBlockState();
        boolean thick = length > 4;
        for (int i = -1; i < length; i++) {
            int px = Math.round(x + dx / s * i), py = Math.round(y + dy / s * i), pz = Math.round(z + dz / s * i);
            if (!mine(px, pz) || structureAt(px, py, pz)) return;
            BlockState now = get(px, py, pz);
            if (i >= 0 && !now.isAir() && !now.is(crystal.getBlock())) return;
            if (i < 0 && !rock(now)) continue;
            this.level.setBlock(this.pos.set(px, py, pz), i < 2 && thick ? heart : crystal, 2);
            if (!thick || i > length / 2) continue;
            for (Direction d : Direction.values()) { // the thicker foot
                if (d.getAxis() == foot.getAxis() || roll(20 + i * 6 + d.ordinal()) < 0.35f || !free(px + d.getStepX(), py + d.getStepY(), pz + d.getStepZ())) continue;
                this.level.setBlock(this.pos.set(px + d.getStepX(), py + d.getStepY(), pz + d.getStepZ()), crystal, 2);
            }
        }
    }

    // ------------------------------------------------------------------ plants

    /** A bush two blocks wide in the middle of a patch of plants; each patch has its own kind. */
    private void wide(int x, int y, int z, BlockState below) {
        boolean moss = NovigenRibbenBlocks.is(below, NovigenRibbenBlocks.MOSS);
        if (roll(7) > (moss ? 0.085f : this.field > 0.24f ? 0.05f : 0.0f) || (x & 15) == 15 || (z & 15) == 15 || structureAt(x, y, z) || structureAt(x + 1, y + 1, z + 1)) return;
        float kind = this.n.noise3(x / 30.0f + 19.0f, y / 30.0f, z / 30.0f - 240.0f) + (roll(8) - 0.5f) * 0.2f;
        RegistryObject<Block> plant = kind < -0.16f ? NovigenRibbenBlocks.GIANT_FINGERS : kind < 0.16f ? NovigenRibbenBlocks.GIANT_TRUMPETS : kind < 0.34f ? NovigenRibbenBlocks.PARASOLS
                : NovigenRibbenBlocks.RIBBONS;
        NovigenRibbenLife.put(this.level, new BlockPos(x, y, z), plant, FREE);
    }

    private void floor(int x, int y, int z, BlockState below) {
        if (NovigenRibbenBlocks.is(below, NovigenRibbenBlocks.CRYSTAL) || NovigenRibbenBlocks.is(below, NovigenRibbenBlocks.SOLID)) return;
        float r = roll(1);
        boolean moss = NovigenRibbenBlocks.is(below, NovigenRibbenBlocks.MOSS), shore = false;
        for (Direction d : Direction.Plane.HORIZONTAL) shore |= NovigenRibbenBlocks.is(get(x + d.getStepX(), y - 1, z + d.getStepZ()), NovigenRibbenBlocks.LIQUID_BLOCK);
        if (shore && !moss && this.field > -0.25f) this.level.setBlock(this.pos.set(x, y - 1, z), NovigenRibbenBlocks.CRUST.get().defaultBlockState(), 2);
        if (this.patch > 0.30f && !moss) {
            if (r < 0.20f && !structureAt(x, y, z)) crystal(x, y, z, Direction.UP);
            return;
        }
        RegistryObject<Block> plant = null;
        if (moss || this.field > 0.16f) {
            boolean ferny = this.n.noise3(x / 21.0f - 60.0f, y / 21.0f, z / 21.0f + 88.0f) > 0.05f;
            if (r < (moss ? 0.34f : 0.17f)) {
                if (structureAt(x, y, z)) return;
                boolean tall = roll(3) < 0.45f && free(x, y + 1, z) && free(x, y + 2, z);
                this.level.setBlock(this.pos.set(x, y, z), (ferny ? NovigenRibbenBlocks.FERN : NovigenRibbenBlocks.GRASS).get().defaultBlockState().setValue(FrostPlumeBlock.TALL, tall), 2);
                return;
            }
            if (r > 0.955f) plant = NovigenRibbenBlocks.FINGERS;
            else if (r > 0.90f) plant = NovigenRibbenBlocks.CUPS;
            else if (!moss && r > 0.80f) plant = NovigenRibbenBlocks.MOSS_CARPET;
        } else if (r < 0.012f) {
            plant = NovigenRibbenBlocks.CUPS;
        }
        if (plant != null && !structureAt(x, y, z)) this.level.setBlock(this.pos.set(x, y, z), plant.get().defaultBlockState(), 2);
    }

    private void roof(int x, int y, int z, BlockState above) {
        if (NovigenRibbenBlocks.is(above, NovigenRibbenBlocks.CRYSTAL) || NovigenRibbenBlocks.is(above, NovigenRibbenBlocks.SOLID)) return;
        float r = roll(4);
        if (this.patch > 0.30f) {
            if (r < 0.12f && !structureAt(x, y, z)) crystal(x, y, z, Direction.DOWN);
        } else if (this.patch > 0.08f && this.field > -0.05f && r < 0.30f) {
            hang(x, y, z, 1 + (int) (5.0f * roll(5) * (0.5f + this.patch)));
        }
    }

    private void wall(int x, int y, int z) {
        if (this.patch < 0.33f || roll(1) > 0.10f) return;
        int first = (int) (roll(2) * 4.0f);
        for (int i = 0; i < 4; i++) {
            Direction d = Direction.from2DDataValue((first + i) & 3);
            BlockState s = get(x + d.getStepX(), y, z + d.getStepZ());
            // the wall may lie in the next chunk: rock there stays rock
            if (!rock(s) || NovigenRibbenBlocks.is(s, NovigenRibbenBlocks.CRYSTAL) || structureAt(x, y, z)) continue;
            crystal(x, y, z, d.getOpposite());
            return;
        }
    }

    /** One of the three sizes: big ones in the middle of a patch, splinters at its rim. */
    private void crystal(int x, int y, int z, Direction facing) {
        float size = roll(6) + 1.4f * (this.patch - 0.30f);
        RegistryObject<Block> block = size > 0.66f ? NovigenRibbenBlocks.CLUSTER : size > 0.30f ? NovigenRibbenBlocks.SMALL_SHARDS : NovigenRibbenBlocks.SPLINTERS;
        this.level.setBlock(this.pos.set(x, y, z), block.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, facing), 2);
    }

    /** Tendrils down from a roof; they leave three blocks of air over the floor, or stay one block short. */
    private void hang(int x, int y, int z, int length) {
        int room = 0;
        while (room < length + 3 && free(x, y - room, z)) room++;
        length = Math.min(length, Math.max(1, room - 3));
        if (room < 2 || structureAt(x, y, z)) return;
        for (int i = 0; i < length; i++) {
            this.level.setBlock(this.pos.set(x, y - i, z), NovigenRibbenBlocks.TENDRILS.get().defaultBlockState().setValue(HangingIceBlock.PART, HangingIceBlock.Part.of(i, length)), 2);
        }
    }

    /** The torn edges of the moss floors on the rock beside them, once the slabs lie. */
    static void fringes(WorldGenLevel level, ChunkPos chunk) {
        if (!NovigenRibbenBlocks.MOSS_FRINGE.isPresent()) return;
        NovigenCaveLife.fringes(level, chunk, s -> NovigenRibbenBlocks.is(s, NovigenRibbenBlocks.MOSS), (novigen.block.MossFringeBlock) NovigenRibbenBlocks.MOSS_FRINGE.get());
    }
}
