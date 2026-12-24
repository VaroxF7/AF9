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
 * What grows on the sea floors, a community of its own for every ocean ({@link NovigenSeabed#kind}). The kelp and sea grass of the game are the main plants of
 * all but the polar sea: grass on the lagoon sand between the reefs of the Warm Ocean ({@link NovigenReef}); meadows with slopes of red sea grass and groves of
 * kelp in the Lukewarm Ocean; kelp forests with giant kelp in their heart in the Ocean; dark kelp forests and boulders in the Cold Ocean, soft corals on its
 * crags, sea pens on its plains, tube worms round the vents of its trenches; kelp and sugar kelp in the Breakaway Ocean, algae and brinicles under its floes;
 * and the slow, sparse gardens of feather stars and soft coral of Arctic Serene.
 *
 * <p>Nothing is strewn evenly: plants stand in meadows and groves with a dense heart and a thin rim, animals and accents in small clumps of one kind
 * ({@link Spot#clump}), with bare floor between them. Every plant stands on the floor of its own column, found from the terrain and not from a heightmap (the
 * ice floating above counts as floor there). Placed in real chunks and by SeedGen alike: every column draws its own random numbers and nothing is planted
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

        /** The same thing on the floor of a few columns around. */
        void group(RegistryObject<Block> block, int count, int spread) {
            int cx = this.x, cz = this.z;
            put(block);
            for (int i = 1; i < count; i++) {
                if (at(cx + this.rand.nextInt(spread * 2 + 1) - spread, cz + this.rand.nextInt(spread * 2 + 1) - spread)) put(block);
            }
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
            if (kind < 0 || kind == NovigenSeabed.ARCTIC || reef != null && reef.covers(x, z) || !s.at(x, z) || s.depth < 2) continue;
            reseed(s.rand, level, chunkPos, 5, i);
            if (kind == NovigenSeabed.COLD || kind == NovigenSeabed.OCEAN) boulders(s, kind);
            switch (kind) {
                case NovigenSeabed.WARM -> warm(s);
                case NovigenSeabed.LUKEWARM -> lukewarm(s);
                case NovigenSeabed.OCEAN -> ocean(s, s.shallowsOnly);
                case NovigenSeabed.COLD -> cold(s);
                default -> breakaway(s);
            }
        }
        for (int i = 0; i < 170; i++) {
            reseed(s.rand, level, chunkPos, 1, i);
            int x = minX + s.rand.nextInt(16), z = minZ + s.rand.nextInt(16);
            if (kind(s, x, z) == NovigenSeabed.ARCTIC && s.at(x, z) && s.depth >= 2) arctic(s);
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
        if (!s.clump(cold ? 21 : 34, 30, cold ? 0.62f : 0.35f, 2.0f, cold ? 6.5f : 4.5f)) return;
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

    /** Sea grass meadows on the lagoon sand, clean sand between them, stars and a clam here and there; whips and feather stars on bare rock. */
    private static void warm(Spot s) {
        float meadow = s.patch(38.0f, 1);
        if (!s.rock && s.depth <= 26 && meadow > 0.12f) {
            float dense = NovigenTerrain.smooth(0.12f, 0.34f, meadow);
            if (s.chance(0.12f + 0.72f * dense)) meadowGrass(s, dense, s.patch(60.0f, 2) > 0.45f);
            return;
        }
        if (s.rock) {
            if (s.clump(11, 31, 0.4f, 1.5f, 3.2f) && s.chance(0.25f + 0.5f * s.heart)) {
                s.put(switch ((int) (s.clump % 4)) { case 0 -> NovigenSeaBlocks.FEATHER_STAR; case 1 -> NovigenSeaBlocks.SEA_URCHIN; default -> NovigenSeaBlocks.SEA_WHIP; });
            }
        } else if (s.depth > 5 && s.depth < 34 && s.clump(31, 32, 0.30f, 0.6f, 0.6f)) {
            s.put(NovigenSeaBlocks.GIANT_CLAM);
        } else if (s.depth > 28 && s.clump(17, 33, 0.35f, 1.5f, 3.5f)) {
            if (s.chance(0.2f + 0.5f * s.heart)) s.put(NovigenSeaBlocks.SEA_WHIP);
        } else {
            stars(s, 23, 0.35f);
        }
    }

    /** Meadows on every terrace, some slopes of them red, kelp groves in the channels, golden kelp among them, and whips along the edges. */
    private static void lukewarm(Spot s) {
        if (s.rock) {
            if (s.clump(12, 34, 0.45f, 1.5f, 3.4f) && s.chance(0.25f + 0.5f * s.heart)) {
                s.put(switch ((int) (s.clump % 4)) { case 0 -> NovigenSeaBlocks.FEATHER_STAR; case 1 -> NovigenSeaBlocks.STARFISH; default -> NovigenSeaBlocks.SEA_WHIP; });
            }
            return;
        }
        float grove = s.patch(44.0f, 6);
        if (grove > 0.22f && s.depth >= 6 && s.depth < 46) {
            float dense = 0.8f * NovigenTerrain.smooth(0.22f, 0.5f, grove);
            if (s.patch(70.0f, 16) > 0.55f ? forest(s, 35, dense, 0.45f, 0.9f, NovigenBlocks.GOLDEN_KELP, NovigenBlocks.GOLDEN_KELP_PLANT) : forest(s, 35, dense, 0.45f, 0.9f)) return;
            if (s.chance(0.30f)) meadowGrass(s, 0.3f, false);
            return;
        }
        float meadow = s.patch(46.0f, 4);
        if (meadow > -0.05f && s.depth < 60) {
            float dense = NovigenTerrain.smooth(-0.05f, 0.3f, meadow);
            if (!s.chance(0.10f + 0.70f * dense)) return;
            if (s.patch(90.0f, 5) + s.depth / 70.0f > 0.75f) s.put(NovigenSeaBlocks.RED_SEAGRASS); // red light does not reach the deeper slopes, red plants do
            else meadowGrass(s, dense, s.patch(60.0f, 2) > 0.5f);
            return;
        }
        if (s.clump(19, 36, 0.3f, 1.2f, 2.4f)) {
            if (s.chance(0.35f)) s.put(NovigenSeaBlocks.SEA_URCHIN);
        } else {
            stars(s, 21, 0.35f);
        }
    }

    /** Kelp forests that reach for the surface, giant kelp in the heart of the largest, meadows and clearings of urchins between them, anemones on the rocks. */
    private static void ocean(Spot s, boolean shallowsOnly) {
        float forest = shallowsOnly ? -1.0f : s.patch(72.0f, 7);
        if (forest > 0.02f && s.depth >= 7 && s.depth <= 54) {
            float dense = NovigenTerrain.smooth(0.02f, 0.4f, forest) * (1.0f - NovigenTerrain.smooth(42.0f, 54.0f, s.depth));
            float heart = NovigenTerrain.smooth(0.42f, 0.62f, forest);
            if (heart > 0.0f && s.depth >= 9 && s.chance(0.14f * heart)) {
                kelp(s, NovigenSeaBlocks.GIANT_KELP.get(), NovigenSeaBlocks.GIANT_KELP_PLANT.get(), Math.max(6, s.depth - 2 - s.rand.nextInt(s.chance(0.3f) ? 12 : 3)));
                return;
            }
            if (forest(s, 37, dense * (1.0f - heart), 0.45f, 0.95f)) return;
            if (s.rock) onRocks(s, 38, NovigenSeaBlocks.PLUMOSE_ANEMONE, NovigenSeaBlocks.ROCKWEED, NovigenSeaBlocks.ROCKWEED);
            else if (s.chance(0.22f)) meadowGrass(s, 0.4f, false);
            return;
        }
        // the surf of the rocky coasts is the place of bull kelp
        if (shallowsOnly && s.depth >= 5 && s.depth < 26 && s.patch(40.0f, 20) > 0.1f && forest(s, 48, 0.7f, 0.4f, 0.9f, NovigenBlocks.BULL_KELP, NovigenBlocks.BULL_KELP_PLANT)) return;
        if (s.rock) {
            onRocks(s, 38, NovigenSeaBlocks.PLUMOSE_ANEMONE, NovigenSeaBlocks.SEA_URCHIN, s.depth < 40 ? NovigenSeaBlocks.ROCKWEED : NovigenSeaBlocks.PLUMOSE_ANEMONE);
            return;
        }
        float weed = s.patch(40.0f, 8);
        if (weed > 0.08f && s.depth < 45) {
            float dense = NovigenTerrain.smooth(0.08f, 0.35f, weed);
            if (s.chance(0.08f + 0.62f * dense)) meadowGrass(s, dense, s.patch(61.0f, 9) > 0.45f);
        } else if (forest > -0.35f && s.depth < 60 && s.clump(15, 39, 0.5f, 1.5f, 3.0f)) {
            if (s.chance(0.3f)) s.put(NovigenSeaBlocks.SEA_URCHIN); // grazed bare around the forests
        } else {
            stars(s, 23, 0.35f);
        }
    }

    /** Dark kelp forests wherever light reaches the ground, grass at their edges, gardens of soft coral on crags and boulders, sea pens on the deep plains. */
    private static void cold(Spot s) {
        float forest = s.patch(64.0f, 10);
        if (s.depth >= 6 && s.depth < 58 && forest > -0.12f) {
            float dense = NovigenTerrain.smooth(-0.12f, 0.3f, forest) * (1.0f - NovigenTerrain.smooth(44.0f, 58.0f, s.depth));
            if (forest(s, 40, dense, 0.5f, 1.0f)) return;
            if (s.rock) onRocks(s, 41, NovigenSeaBlocks.ROCKWEED, NovigenSeaBlocks.ROCKWEED, NovigenSeaBlocks.PLUMOSE_ANEMONE);
            else if (s.chance(0.20f * dense)) meadowGrass(s, 0.2f, false);
            return;
        }
        if (s.rock) {
            onRocks(s, 41, NovigenSeaBlocks.DEAD_MANS_FINGERS, NovigenSeaBlocks.PLUMOSE_ANEMONE, s.depth > 34 ? NovigenSeaBlocks.GLASS_SPONGE : NovigenSeaBlocks.SEA_URCHIN);
            return;
        }
        float grass = s.patch(36.0f, 17);
        if (s.depth < 40 && grass > 0.2f) {
            float dense = NovigenTerrain.smooth(0.2f, 0.45f, grass);
            if (s.chance(0.55f * dense)) meadowGrass(s, dense * 0.6f, false);
        } else if (s.depth > 36 && s.clump(27, 42, 0.4f, 2.5f, 6.0f)) {
            if (s.chance(0.06f + 0.22f * s.heart)) s.put(NovigenSeaBlocks.SEA_PEN);
        } else {
            stars(s, 25, 0.35f);
        }
    }

    /** Kelp and the broad blades of sugar kelp on the moraines wherever light falls through the leads. */
    private static void breakaway(Spot s) {
        float weed = s.patch(42.0f, 13);
        if (s.depth >= 5 && s.depth < 48 && weed > 0.0f) {
            float dense = NovigenTerrain.smooth(0.0f, 0.35f, weed);
            if (s.patch(80.0f, 18) > 0.0f) {
                if (forest(s, 43, dense * 0.8f, 0.3f, 0.7f)) return;
                if (s.chance(0.12f)) s.put(NovigenSeaBlocks.SUGAR_KELP);
            } else if (s.clump(8, 44, 0.75f, 2.0f, 4.0f) && s.chance(dense * (0.3f + 0.5f * s.heart))) {
                s.put(NovigenSeaBlocks.SUGAR_KELP);
            }
            return;
        }
        if (s.rock) onRocks(s, 45, NovigenSeaBlocks.PLUMOSE_ANEMONE, NovigenSeaBlocks.DEAD_MANS_FINGERS, NovigenSeaBlocks.SEA_URCHIN);
        else if (s.depth > 40 && s.clump(33, 46, 0.35f, 2.0f, 5.0f)) {
            if (s.chance(0.2f * s.heart)) s.put(NovigenSeaBlocks.SEA_PEN);
        } else stars(s, 22, 0.4f);
    }

    /** Little lives here, and slowly: gardens of feather stars and soft coral on the banks, sea stars by the dozen, bare clay in the basins. */
    private static void arctic(Spot s) {
        float r = s.rand.nextFloat();
        float garden = s.patch(58.0f, 15);
        if (garden > 0.30f && s.depth > 12 && s.depth < 82) {
            if (r < 0.10f) s.put(NovigenSeaBlocks.FEATHER_STAR);
            else if (r < 0.21f) s.group(NovigenSeaBlocks.DEAD_MANS_FINGERS, 1 + s.rand.nextInt(4), 2);
            else if (r < 0.25f) s.put(NovigenSeaBlocks.GLASS_SPONGE);
            else if (r < 0.29f) s.put(NovigenSeaBlocks.PLUMOSE_ANEMONE);
        } else if (s.depth < 30 && garden > -0.05f) {
            if (r < 0.16f) s.put(NovigenSeaBlocks.SUGAR_KELP);
        } else if (r < 0.018f) {
            s.group(NovigenSeaBlocks.STARFISH, 2 + s.rand.nextInt(6), 4);
        } else if (r < 0.030f && s.depth > 60) {
            s.put(NovigenSeaBlocks.SEA_PEN);
        }
    }

    // ------------------------------------------------------------------ vents

    /** Chimneys over the hot springs of the cold trenches, the tallest of them still warm at the tip, with tube worms crowding round their feet. */
    private static void vents(Spot s, int minX, int minZ) {
        int cx = minX + 5 + s.rand.nextInt(6), cz = minZ + 5 + s.rand.nextInt(6);
        if (s.rand.nextInt(5) != 0 || !s.at(cx, cz) || s.depth < 98) return;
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

    /** The sea grass of the game, tall in the heart of a meadow; {@code eelgrass}: a stretch of Novigen's own. */
    private static void meadowGrass(Spot s, float dense, boolean eelgrass) {
        if (s.depth < 24 && s.clump(16, 49, 0.16f, 1.4f, 2.8f)) { // a patch of sea lettuce now and then
            s.put(NovigenBlocks.SEA_LETTUCE);
            return;
        }
        boolean tall = s.depth > 4 && s.chance(0.45f * dense * (s.patch(15.0f, 19) > 0.0f ? 1.0f : 0.3f));
        BlockPos up = s.pos.above();
        if (tall && s.level.getBlockState(up).is(Blocks.WATER)) {
            BlockState grass = (eelgrass ? NovigenBlocks.TALL_EELGRASS.get() : Blocks.TALL_SEAGRASS).defaultBlockState();
            s.level.setBlock(s.pos, grass.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.LOWER), 2);
            s.level.setBlock(up, grass.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.UPPER), 2);
        } else {
            s.put(eelgrass ? NovigenBlocks.EELGRASS.get() : Blocks.SEAGRASS);
        }
    }

    /**
     * One column of a kelp forest, or false where none stands. The stalks crowd together in groves that share a height, from {@code low} to {@code high} of the
     * way to the surface, highest in the middle, with lanes between them to swim through.
     */
    private static boolean forest(Spot s, int salt, float dense, float low, float high, RegistryObject<Block> head, RegistryObject<Block> body) {
        if (dense <= 0.0f || !s.clump(9, salt, 0.35f + 0.6f * dense, 2.5f, 5.5f) || !s.chance((0.10f + 0.36f * s.heart) * (0.4f + 0.6f * dense))) return false;
        float reach = low + (high - low) * ((s.clump >>> 2 & 15) / 15.0f);
        int length = Math.max(2, Math.round((s.depth - 2) * reach * (0.65f + 0.35f * Mth.sqrt(s.heart))) - s.rand.nextInt(4));
        if (head == null) kelp(s, Blocks.KELP, Blocks.KELP_PLANT, length);
        else kelp(s, head.get(), body.get(), Math.min(length, 14));
        return true;
    }

    /** A forest of the kelp of the game, as tall as the water allows. */
    private static boolean forest(Spot s, int salt, float dense, float low, float high) {
        return forest(s, salt, dense, low, high, null, null);
    }

    /** Gardens of one kind each on rock, with bare rock between them. */
    @SafeVarargs
    private static void onRocks(Spot s, int salt, RegistryObject<Block>... kinds) {
        if (s.clump(10, salt, 0.5f, 1.6f, 3.8f) && s.chance(0.2f + 0.65f * s.heart)) s.put(kinds[(int) (s.clump % kinds.length)]);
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
