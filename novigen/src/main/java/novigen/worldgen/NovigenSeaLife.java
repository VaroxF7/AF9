package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenBlocks;
import novigen.NovigenSeaBlocks;
import novigen.block.HangingIceBlock;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;

/**
 * What grows on the sea floors, little of it and in clear groups, as in the seas of block games (docs/novigen-oceans.md): most of the ground is bare, every
 * ocean has two or three kinds of plants, and a place shows one of them at a time. Warm: sea grass round the reefs ({@link NovigenReef}). Lukewarm: large
 * meadows, some of red grass or eelgrass, and thin groves. Ocean: kelp groves with lanes in them. Cold: the tallest kelp, at the foot of the cliffs, and
 * boulders. Breakaway: the same with less of everything, algae and brinicles under its floes. Arctic Serene: bare gravel, gardens on a few rocks.
 *
 * <p>Plants stand in patches with a clear border ({@link Spot#patch}), small things in clumps of one kind ({@link Spot#clump}). Every plant stands on the floor
 * of its own column, found from the terrain and not from a heightmap (the ice floating above counts as floor there). Placed in real chunks and by SeedGen
 * alike: every column draws its own random numbers and nothing is planted
 * outside the chunk, so the order in which chunks are decorated changes nothing.
 */
public final class NovigenSeaLife {

    private NovigenSeaLife() {}

    /** One column of sea floor that is being planted. */
    private static final class Spot {
        final WorldGenLevel level;
        final NovigenBiomeSource biomes;
        final NoiseGenerator noise;
        final RandomSource rand;
        final int seaLevel, minX, minZ;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x, z, depth;
        /** a rocky coast, where no forests grow */
        boolean shallowsOnly;
        BlockState bed;
        /** Bare rock, against sand, gravel and mud. */
        boolean rock;

        Spot(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, int seaLevel) {
            this.level = level;
            this.minX = chunk.getMinBlockX();
            this.minZ = chunk.getMinBlockZ();
            this.biomes = biomes;
            this.noise = biomes.getTerrainNoise();
            this.seaLevel = seaLevel;
            this.rand = new XoroshiroRandomSource(0L);
        }

        /** Moves to a column of this chunk; false when there is no open water over a firm floor. {@link #pos} is then the first block over the floor. */
        boolean at(int x, int z) {
            if (x < this.minX || x > this.minX + 15 || z < this.minZ || z > this.minZ + 15) return false;
            this.x = x;
            this.z = z;
            int y = this.biomes.heightAt(x, z, this.seaLevel) + 1;
            if (y >= this.seaLevel) return false;
            this.pos.set(x, y, z);
            if (!this.level.getBlockState(this.pos).is(Blocks.WATER)) return false;
            for (int k = 0; k < 26; k++) { // through the opening of a sea cave down to its floor
                this.bed = this.level.getBlockState(this.pos.set(x, y - 1, z));
                if (!this.bed.is(Blocks.WATER)) break;
                y--;
            }
            if (!this.bed.isFaceSturdy(this.level, this.pos, Direction.UP) || this.bed.is(Blocks.MAGMA_BLOCK)) return false;
            this.pos.set(x, y, z);
            this.depth = this.seaLevel - y + 1;
            this.rock = !(this.bed.is(Blocks.SAND) || this.bed.is(Blocks.GRAVEL) || this.bed.is(Blocks.CLAY) || this.bed.is(Blocks.MUD) || this.bed.is(Blocks.DIRT)
                    || this.bed == NovigenSeabed.silt() || this.bed == NovigenArcticGround.till());
            return true;
        }

        /** Drifting patches, about -1.2 to 1.2; each plant has its own {@code salt}. */
        float patch(float size, int salt) {
            return this.noise.noise2(this.x / size + salt * 17.3f, this.z / size - salt * 11.9f)
                    + 0.3f * this.noise.noise2(this.x / (size * 0.27f) - salt * 5.1f, this.z / (size * 0.27f) + salt * 7.7f);
        }

        /** The clump a column lies in: a number that is the same all over it (0: none), and how near its middle the column is, 0 to 1. */
        long clump;
        float heart;

        /**
         * Finds the clump of one kind of thing at this column. Clumps lie at random in cells of {@code size} blocks, {@code share} of which have one, and are
         * {@code min} to {@code max} blocks from the middle to the rim.
         */
        boolean clump(int size, int salt, float share, float min, float max) {
            this.clump = 0L;
            this.heart = 0.0f;
            int cx = Math.floorDiv(this.x, size), cz = Math.floorDiv(this.z, size);
            for (int i = cx - 1; i <= cx + 1; i++) {
                for (int j = cz - 1; j <= cz + 1; j++) {
                    long h = RandomSupport.mixStafford13(this.level.getSeed() ^ ChunkPos.asLong(i, j) * 0x9E3779B97F4A7C15L ^ (long) salt << 44);
                    if ((h & 1023) >= share * 1024.0f) continue;
                    float dx = i * size + (h >>> 10 & 255) * size / 256.0f - this.x, dz = j * size + (h >>> 18 & 255) * size / 256.0f - this.z;
                    float radius = min + (max - min) * (h >>> 26 & 255) / 255.0f;
                    float in = 1.0f - Mth.sqrt(dx * dx + dz * dz) / radius;
                    if (in <= this.heart) continue;
                    this.heart = in;
                    this.clump = h >>> 34 | 1L << 30;
                }
            }
            return this.clump != 0L;
        }

        void put(Block block) {
            this.level.setBlock(this.pos, block.defaultBlockState(), 2);
        }

        boolean chance(float share) {
            return this.rand.nextFloat() < share;
        }

        void put(RegistryObject<Block> block) {
            this.level.setBlock(this.pos, block.get().defaultBlockState(), 2);
        }
    }

    /** The random numbers of one spot (or one kind of thing) of a chunk: the same however many the spots before it have drawn. */
    static void reseed(RandomSource rand, WorldGenLevel level, ChunkPos chunk, int salt, int spot) {
        rand.setSeed(RandomSupport.mixStafford13(level.getSeed() ^ chunk.toLong() * 0x9E3779B97F4A7C15L ^ (long) salt << 40) + spot);
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel) {
        if (NovigenBlocks.state(NovigenBlocks.EELGRASS) == null) return; // registry not available (unit tests)
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NovigenReef.Plan reef = NovigenConfig.enableReefLife ? NovigenReef.populateChunk(level, chunkPos, biomes, seaLevel) : null;
        Spot s = new Spot(level, chunkPos, biomes, seaLevel);
        for (int i = 0; i < 256; i++) {
            int x = minX + (i & 15), z = minZ + (i >> 4);
            int kind = kind(s, x, z);
            if (kind < 0 || reef != null && reef.covers(x, z) || !s.at(x, z) || s.depth < 2) continue;
            reseed(s.rand, level, chunkPos, 5, i);
            if (kind == NovigenSeabed.COLD || kind == NovigenSeabed.OCEAN) boulders(s, kind);
            switch (kind) {
                case NovigenSeabed.WARM -> warm(s);
                case NovigenSeabed.LUKEWARM -> lukewarm(s);
                case NovigenSeabed.OCEAN -> ocean(s, s.shallowsOnly);
                case NovigenSeabed.COLD -> cold(s);
                case NovigenSeabed.BREAKAWAY -> breakaway(s);
                default -> arctic(s);
            }
        }
        reseed(s.rand, level, chunkPos, 2, 0);
        vents(s, minX, minZ);
        reseed(s.rand, level, chunkPos, 3, 0);
        underIce(s, minX, minZ);
    }

    /** The ocean a column belongs to, or -1 on land. */
    private static int kind(Spot s, int x, int z) {
        String id = NovigenColumns.biomeId(s.biomes.getBiomeAtBlock(x, z));
        s.shallowsOnly = id.equals("novigen:rocky_ridges"); // the sounds of a skerry coast are a cool sea too
        if (s.shallowsOnly) return NovigenSeabed.OCEAN;
        if (!id.contains("ocean") && !id.equals("novigen:arctic_serene")) return -1;
        return NovigenSeabed.kindAt(s.noise, x, z, (float) s.biomes.climateAt(x, z)[0]);
    }

    /** Heaps of boulders and lone rocks on soft ground: rounded, up to 6 blocks high, of the rock of the ocean's own walls. The spot ends up on top of them. */
    private static void boulders(Spot s, int kind) {
        if (s.rock || s.depth < 8 || s.depth > 90) return;
        boolean cold = kind == NovigenSeabed.COLD;
        if (!s.clump(cold ? 39 : 58, 30, cold ? 0.55f : 0.30f, 2.5f, cold ? 6.5f : 4.5f)) return;
        float lump = s.noise.noise2(s.x / 3.6f + 9.0f, s.z / 3.6f - 5.0f);
        int high = Math.round(Mth.sqrt(s.heart) * (1.5f + (s.clump & 3)) + lump * 1.5f);
        high = Math.min(high, s.depth - 6);
        if (high <= 0) return;
        int y = s.pos.getY();
        for (int k = -1; k < high; k++) s.level.setBlock(s.pos.set(s.x, y + k, s.z), NovigenSeabed.rock(s.noise, kind, s.x, y + k, s.z), 2);
        s.pos.set(s.x, y + high, s.z);
        s.depth -= high;
        s.rock = true;
    }

    // ------------------------------------------------------------------ the six communities

    /** Sea grass round the mounds of reef rock and in a few meadows, a clam now and then; the rest is clean sand. The corals are {@link NovigenReef}'s. */
    private static void warm(Spot s) {
        if (s.rock) {
            if (s.depth > 22 && s.patch(110.0f, 31) > 0.25f && s.clump(15, 33, 0.5f, 1.5f, 3.2f) && s.chance(0.5f * s.heart)) s.put(NovigenSeaBlocks.SEA_WHIP);
            return;
        }
        float reef = NovigenOcean.reefRock(s.noise, NovigenSeabed.WARM, s.x, s.z);
        float meadow = s.patch(38.0f, 1) + 0.45f * NovigenTerrain.smooth(0.02f, 0.14f, reef);
        if (s.depth <= 40 && meadow > 0.34f) meadowGrass(s, 0.50f * NovigenTerrain.smooth(0.34f, 0.60f, meadow), 0.35f, null);
        else if (s.depth > 7 && s.depth < 34 && s.clump(47, 32, 0.30f, 0.6f, 0.6f)) s.put(NovigenSeaBlocks.GIANT_CLAM);
    }

    /** Large meadows with frayed rims on the terraces, on some of the deeper ones red grass, and few, thin groves of kelp. */
    private static void lukewarm(Spot s) {
        if (s.rock) return;
        float grove = s.patch(52.0f, 6) - 0.42f;
        if (s.depth < 50 && grove > 0.0f) {
            boolean golden = s.patch(170.0f, 16) > 0.42f;
            if (golden ? forest(s, 35, grove, 0.13f, 12, NovigenBlocks.GOLDEN_KELP, NovigenBlocks.GOLDEN_KELP_PLANT) : forest(s, 35, grove, 0.13f, 18)) return;
        }
        float meadow = s.patch(66.0f, 4);
        if (meadow > -0.02f) {
            boolean red = s.depth > 30 && s.patch(120.0f, 5) > 0.40f; // red light does not reach the deeper terraces, red plants grow there
            boolean eelgrass = s.depth < 24 && s.patch(150.0f, 2) > 0.45f;
            meadowGrass(s, 0.46f * NovigenTerrain.smooth(-0.02f, 0.26f, meadow), 0.30f, red ? NovigenSeaBlocks.RED_SEAGRASS : eelgrass ? NovigenBlocks.EELGRASS : null);
        } else {
            stars(s, 41, 0.3f);
        }
    }

    /** Groves of kelp with clear borders and lanes between the stalks, in some of them giant kelp, and scattered sea grass on the open gravel. */
    private static void ocean(Spot s, boolean shallowsOnly) {
        if (s.rock) {
            if (s.depth < 24 && s.clump(17, 49, 0.45f, 1.6f, 3.4f) && s.chance(0.6f * s.heart)) s.put(NovigenBlocks.SEA_LETTUCE);
            return;
        }
        float grove = shallowsOnly ? -1.0f : s.patch(50.0f, 7) - 0.10f;
        if (s.depth >= 7 && s.depth < 56 && grove > 0.0f) {
            boolean giant = s.depth >= 16 && s.patch(170.0f, 9) > 0.30f;
            if (giant && grove > 0.16f && s.clump(6, 38, 0.6f, 0.6f, 0.6f)) {
                kelp(s, NovigenSeaBlocks.GIANT_KELP.get(), NovigenSeaBlocks.GIANT_KELP_PLANT.get(), Math.min(30, s.depth - 4) - s.rand.nextInt(9));
                return;
            }
            if (forest(s, 39, grove, giant ? 0.09f : 0.22f, 20)) return;
        }
        float meadow = s.patch(36.0f, 8);
        if (s.depth < 60 && meadow > -0.05f) meadowGrass(s, 0.30f * NovigenTerrain.smooth(-0.05f, 0.30f, meadow), 0.30f, null);
    }

    /** The tallest kelp stands at the foot of the cliffs and on the ledges; a little grass on the gravel, anemones on the boulders, sea pens on the deep plains. */
    private static void cold(Spot s) {
        if (s.rock) {
            if (s.clump(17, 41, 0.45f, 1.6f, 3.4f) && s.chance(0.55f * s.heart)) {
                s.put(s.depth < 26 ? NovigenSeaBlocks.ROCKWEED : s.depth < 62 ? NovigenSeaBlocks.PLUMOSE_ANEMONE : NovigenSeaBlocks.GLASS_SPONGE);
            }
            return;
        }
        float grove = s.patch(58.0f, 10) - 0.34f;
        if (s.depth >= 7 && s.depth < 66 && grove > -0.34f) {
            if (nearWall(s)) grove += 0.34f;
            if (grove > 0.0f && forest(s, 40, grove, 0.20f, 28)) return;
        }
        float meadow = s.patch(36.0f, 17);
        if (s.depth < 50 && meadow > 0.05f) meadowGrass(s, 0.28f * NovigenTerrain.smooth(0.05f, 0.35f, meadow), 0.20f, null);
        else if (s.depth > 44 && s.clump(39, 42, 0.4f, 2.5f, 6.0f) && s.chance(0.05f + 0.2f * s.heart)) s.put(NovigenSeaBlocks.SEA_PEN);
    }

    /** Whether a cliff or a mound rises near a column. */
    private static boolean nearWall(Spot s) {
        int high = s.seaLevel - s.depth + 7;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (s.biomes.heightAt(s.x + d.getStepX() * 8, s.z + d.getStepZ() * 8, s.seaLevel) >= high) return true;
        }
        return false;
    }

    /** The cold floor with fewer plants on it: thin kelp in some places, the broad blades of sugar kelp in others. */
    private static void breakaway(Spot s) {
        if (s.rock) return;
        float weed = s.patch(48.0f, 13) - 0.34f;
        if (s.depth >= 5 && s.depth < 52 && weed > 0.0f) {
            if (s.patch(130.0f, 18) > 0.0f) forest(s, 43, weed, 0.13f, 16);
            else if (s.clump(8, 44, 0.6f, 2.0f, 4.0f) && s.chance(0.35f * s.heart)) s.put(NovigenSeaBlocks.SUGAR_KELP);
        } else {
            stars(s, 43, 0.3f);
        }
    }

    /** Bare gravel. Only on the rock backs stands a garden of feather stars and soft coral here and there, and a few sea stars lie about. */
    private static void arctic(Spot s) {
        if (!s.rock) {
            stars(s, 43, 0.35f);
        } else if (s.depth < 60 && s.clump(29, 48, 0.4f, 2.5f, 5.0f) && s.chance(0.45f * s.heart)) {
            s.put((s.clump & 1) == 0 ? NovigenSeaBlocks.FEATHER_STAR : NovigenSeaBlocks.DEAD_MANS_FINGERS);
        }
    }

    // ------------------------------------------------------------------ vents

    /** Chimneys over the hot springs of the cold trenches, the tallest of them still warm at the tip, with tube worms crowding round their feet. */
    private static void vents(Spot s, int minX, int minZ) {
        int cx = minX + 5 + s.rand.nextInt(6), cz = minZ + 5 + s.rand.nextInt(6);
        if (s.rand.nextInt(9) != 0 || !s.at(cx, cz) || s.depth < 76) return;
        if (NovigenSeabed.kind((float) s.biomes.climateAt(cx, cz)[0]) != NovigenSeabed.COLD) return;
        RandomSource rand = s.rand;
        int count = 2 + rand.nextInt(4);
        BlockState wall = NovigenSeabed.chimney(), tip = Blocks.MAGMA_BLOCK.defaultBlockState();
        for (int i = 0; i < count; i++) {
            int x = i == 0 ? cx : cx + rand.nextInt(9) - 4, z = i == 0 ? cz : cz + rand.nextInt(9) - 4;
            if (!s.at(x, z)) continue;
            int height = (i == 0 ? 5 : 2) + rand.nextInt(5), base = s.pos.getY();
            for (int h = 0; h < height; h++) {
                boolean top = h == height - 1;
                s.level.setBlock(s.pos.set(x, base + h, z), top && height > 3 ? tip : wall, 2);
                if (top) break;
                // thick at the foot, with a ledge here and there
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (rand.nextFloat() > (h < height / 3 ? 0.85f : 0.16f)) continue;
                    s.pos.set(x + d.getStepX(), base + h, z + d.getStepZ());
                    if (s.level.getBlockState(s.pos).is(Blocks.WATER) && (h > 0 || s.level.getBlockState(s.pos.below()).isFaceSturdy(s.level, s.pos.below(), Direction.UP))) {
                        s.level.setBlock(s.pos, wall, 2);
                    }
                }
            }
        }
        for (int i = 0; i < 46; i++) {
            int dx = rand.nextInt(13) - 6, dz = rand.nextInt(13) - 6;
            if (dx * dx + dz * dz > 38 || !s.at(cx + dx, cz + dz)) continue;
            if (!s.level.getBlockState(s.pos).is(Blocks.WATER)) continue;
            s.put(rand.nextInt(6) == 0 ? NovigenSeaBlocks.SEA_URCHIN : NovigenSeaBlocks.TUBE_WORMS);
        }
    }

    // ------------------------------------------------------------------ under the ice

    /** Strands of algae on the underside of the floes where light comes through, and brinicles growing down from the thick ones. */
    private static void underIce(Spot s, int minX, int minZ) {
        if (!NovigenIce.icy(s.biomes.getBiomeAtBlock(minX + 8, minZ + 8))) return;
        for (int i = 0; i < 70; i++) {
            int x = minX + s.rand.nextInt(16), z = minZ + s.rand.nextInt(16), length = 1 + s.rand.nextInt(4);
            float r = s.rand.nextFloat();
            // the ice's underside: down from the water line
            int y = s.seaLevel;
            s.pos.set(x, y, z);
            if (!ice(s.level.getBlockState(s.pos))) continue;
            while (y > s.seaLevel - 30 && ice(s.level.getBlockState(s.pos.set(x, y - 1, z)))) y--;
            float patch = s.noise.noise2(x / 14.0f + 71.0f, z / 14.0f - 33.0f);
            boolean brine = r < 0.045f && y < s.seaLevel;
            if (!brine && (patch < 0.12f || y < s.seaLevel - 5)) continue;
            Block block = (brine ? NovigenSeaBlocks.BRINICLE : NovigenSeaBlocks.ICE_ALGAE).get();
            if (!brine) length = Math.min(length, 1 + (int) ((patch - 0.12f) * 5.0f));
            int room = 0;
            while (room <= length && s.level.getBlockState(s.pos.set(x, y - 1 - room, z)).is(Blocks.WATER)) room++;
            length = Math.min(length, room - 1);
            for (int k = 0; k < length; k++) {
                s.level.setBlock(s.pos.set(x, y - 1 - k, z), block.defaultBlockState().setValue(HangingIceBlock.PART, HangingIceBlock.Part.of(k, length)), 2);
            }
        }
    }

    private static boolean ice(BlockState b) {
        return b.is(Blocks.PACKED_ICE) || b.is(Blocks.ICE) || b.is(Blocks.BLUE_ICE);
    }

    // ------------------------------------------------------------------ meadows, groves and gardens

    /** One column of a meadow: the sea grass of the game on a {@code share} of them, {@code tall} of it two blocks high, or a kind of Novigen's own. */
    private static void meadowGrass(Spot s, float share, float tall, RegistryObject<Block> own) {
        if (!s.chance(share)) return;
        BlockPos up = s.pos.above();
        boolean eelgrass = own == NovigenBlocks.EELGRASS;
        if (s.depth > 4 && (own == null || eelgrass) && s.chance(tall) && s.level.getBlockState(up).is(Blocks.WATER)) {
            BlockState grass = (eelgrass ? NovigenBlocks.TALL_EELGRASS.get() : Blocks.TALL_SEAGRASS).defaultBlockState();
            s.level.setBlock(s.pos, grass.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.LOWER), 2);
            s.level.setBlock(up, grass.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.UPPER), 2);
        } else {
            s.put(own == null ? Blocks.SEAGRASS : own.get());
        }
    }

    /**
     * One column of a grove, or false where no stalk stands: {@code in} is how far inside the grove the column lies (0 at its rim), {@code share} the part of the
     * columns with a stalk. No two stalks beside each other have the same height, from a few blocks up to {@code high}, and none comes near the surface of deep water.
     */
    private static boolean forest(Spot s, int salt, float in, float share, int high, RegistryObject<Block> head, RegistryObject<Block> body) {
        // the lanes to swim through: winding, without a stalk
        if (Math.abs(s.noise.noise2(s.x / 26.0f + salt, s.z / 26.0f - salt)) < 0.11f) return false;
        if (!s.chance(share * NovigenTerrain.smooth(0.0f, 0.09f, in))) return false;
        int most = Math.min(high, s.depth < 14 ? s.depth - 2 : s.depth - 4), low = Math.min(3, most);
        int length = low + Math.round((most - low) * s.rand.nextFloat() * (0.55f + 0.45f * NovigenTerrain.smooth(0.0f, 0.3f, in)));
        kelp(s, head == null ? Blocks.KELP : head.get(), body == null ? Blocks.KELP_PLANT : body.get(), length);
        return true;
    }

    private static boolean forest(Spot s, int salt, float in, float share, int high) {
        return forest(s, salt, in, share, high, null, null);
    }

    /** A few sea stars close together, now and then. */
    private static void stars(Spot s, int size, float share) {
        if (s.clump(size, 47, share, 1.2f, 2.6f) && s.chance(0.22f)) s.put(NovigenSeaBlocks.STARFISH);
    }

    /** A kelp column of up to {@code length} blocks that stops one block under the surface, head on top. */
    private static void kelp(Spot s, Block head, Block body, int length) {
        int y = s.pos.getY(), len = Math.min(s.depth - 1, length), placed = 0;
        while (placed < len && s.level.getBlockState(s.pos.set(s.x, y + placed, s.z)).is(Blocks.WATER)
                && s.level.getBlockState(s.pos.set(s.x, y + placed + 1, s.z)).is(Blocks.WATER)) placed++;
        if (placed < 2) {
            s.pos.set(s.x, y, s.z);
            return;
        }
        BlockState stem = body.defaultBlockState();
        for (int h = 0; h < placed - 1; h++) s.level.setBlock(s.pos.set(s.x, y + h, s.z), stem, 2);
        s.level.setBlock(s.pos.set(s.x, y + placed - 1, s.z), head.defaultBlockState().setValue(KelpBlock.AGE, 17 + s.rand.nextInt(8)), 2);
    }
}
