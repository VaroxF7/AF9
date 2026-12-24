package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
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
import novigen.util.NoiseGenerator;

/**
 * What grows on the sea floors, a community of its own for every ocean ({@link NovigenSeabed#kind}): sponges, clams and sea stars between the reefs of
 * the Warm Ocean; red and green sea grass meadows on the terraces of the Lukewarm Ocean; giant kelp forests with urchins and anemones under them in the
 * Ocean; soft corals and sponges on the spires of the Cold Ocean, sea pens on its plains, tube worms round the vents of its trenches; sugar kelp in the
 * Breakaway Ocean, algae and brinicles under its floes; and the slow, sparse gardens of feather stars and soft coral of Arctic Serene.
 *
 * <p>Whole patches share a species, like the flower fields on land, with open floor between them. Every plant stands on the floor of its own column, found
 * from the terrain and not from a heightmap (the ice floating above counts as floor there). Placed in real chunks and by SeedGen alike: every spot draws its
 * own random numbers and nothing is planted outside the chunk, so the order in which chunks are decorated changes nothing.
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
        Spot s = new Spot(level, chunkPos, biomes, seaLevel);
        for (int i = 0; i < 170; i++) {
            reseed(s.rand, level, chunkPos, 1, i);
            if (!s.at(minX + s.rand.nextInt(16), minZ + s.rand.nextInt(16)) || s.depth < 2) continue;
            Holder<Biome> biome = biomes.getBiomeAtBlock(s.x, s.z);
            String id = NovigenColumns.biomeId(biome);
            boolean rockyCoast = id.equals("novigen:rocky_ridges"); // the sounds of a skerry coast are a cool sea too
            if (!rockyCoast && !id.contains("ocean") && !id.equals("novigen:arctic_serene")) continue;
            int kind = rockyCoast ? NovigenSeabed.OCEAN : NovigenSeabed.kindAt(s.noise, s.x, s.z, (float) biomes.climateAt(s.x, s.z)[0]);
            switch (kind) {
                case NovigenSeabed.WARM -> warm(s);
                case NovigenSeabed.LUKEWARM -> lukewarm(s);
                case NovigenSeabed.OCEAN -> ocean(s, rockyCoast);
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

    // ------------------------------------------------------------------ the six communities

    /** Sea grass on the lagoon sand, sponges on the reef's flanks, clams and stars between; thinner in the blue of the deep. */
    private static void warm(Spot s) {
        float grass = s.patch(38.0f, 1);
        if (!s.rock && s.depth <= 24 && grass > 0.15f) {
            if (s.chance(0.55f)) grass(s, s.patch(60.0f, 2) > 0.0f ? NovigenBlocks.EELGRASS : NovigenBlocks.SEA_LETTUCE);
            return;
        }
        float r = s.rand.nextFloat();
        if (s.rock || s.depth > 9 && s.patch(19.0f, 3) > 0.45f) { // reef rock and rubble: sponge gardens
            if (r < 0.16f) s.group(NovigenSeaBlocks.TUBE_SPONGE, 2 + s.rand.nextInt(4), 2);
            else if (r < 0.19f) s.put(NovigenSeaBlocks.BARREL_SPONGE);
            else if (r < 0.30f) s.put(NovigenSeaBlocks.FEATHER_STAR);
            else if (r < 0.40f) s.put(NovigenSeaBlocks.SEA_WHIP);
            else if (r < 0.45f) s.put(NovigenSeaBlocks.SEA_URCHIN);
            return;
        }
        if (r < 0.006f && s.depth > 5 && s.depth < 34) s.put(NovigenSeaBlocks.GIANT_CLAM);
        else if (r < 0.020f) s.group(NovigenSeaBlocks.STARFISH, 1 + s.rand.nextInt(3), 3);
        else if (r < 0.030f && s.depth > 30) s.group(NovigenSeaBlocks.SEA_WHIP, 2 + s.rand.nextInt(4), 3);
    }

    /** Meadows on every terrace, whole slopes of them red, with golden kelp in the channels and whips along the edges. */
    private static void lukewarm(Spot s) {
        float r = s.rand.nextFloat();
        if (s.rock) {
            if (r < 0.10f) s.group(NovigenSeaBlocks.SEA_WHIP, 2 + s.rand.nextInt(4), 2);
            else if (r < 0.15f) s.group(NovigenSeaBlocks.TUBE_SPONGE, 1 + s.rand.nextInt(3), 2);
            else if (r < 0.19f) s.put(NovigenSeaBlocks.FEATHER_STAR);
            else if (r < 0.22f) s.put(NovigenSeaBlocks.STARFISH);
            return;
        }
        float meadow = s.patch(46.0f, 4);
        if (meadow > -0.10f && s.depth < 64) {
            float red = s.patch(130.0f, 5) + s.depth / 60.0f - 0.35f; // green in the shallows, red further down
            if (red > 0.0f) {
                if (r < 0.80f) s.put(NovigenSeaBlocks.RED_SEAGRASS);
            } else if (r < 0.34f) {
                grass(s, NovigenBlocks.TALL_EELGRASS);
            } else if (r < 0.72f) {
                grass(s, NovigenBlocks.EELGRASS);
            }
            return;
        }
        if (s.patch(33.0f, 6) > 0.5f && s.depth < 40) {
            if (r < 0.22f) kelp(s, NovigenBlocks.GOLDEN_KELP, NovigenBlocks.GOLDEN_KELP_PLANT, 3 + s.rand.nextInt(9));
            else if (r < 0.5f) grass(s, NovigenBlocks.SEA_LETTUCE);
        } else if (r < 0.018f) {
            s.group(NovigenSeaBlocks.STARFISH, 1 + s.rand.nextInt(4), 3);
        } else if (r < 0.030f) {
            s.put(NovigenSeaBlocks.SEA_URCHIN);
        }
    }

    /** Forests of giant kelp that reach the surface, clearings of urchins and stars, anemones and weed on the rocks. */
    private static void ocean(Spot s, boolean shallowsOnly) {
        float r = s.rand.nextFloat();
        float forest = s.patch(72.0f, 7);
        if (!shallowsOnly && forest > 0.12f && s.depth >= 9 && s.depth <= 52) {
            float density = NovigenTerrain.smooth(0.12f, 0.5f, forest) * (1.0f - NovigenTerrain.smooth(40.0f, 52.0f, s.depth));
            if (r < 0.15f * density) {
                kelp(s, NovigenSeaBlocks.GIANT_KELP, NovigenSeaBlocks.GIANT_KELP_PLANT, Math.max(6, s.depth - 2 - s.rand.nextInt(s.chance(0.3f) ? 12 : 3)));
            } else if (r < 0.30f) {
                s.put(NovigenSeaBlocks.ROCKWEED);
            } else if (r < 0.42f) {
                grass(s, NovigenBlocks.SEA_LETTUCE);
            } else if (r < 0.45f && s.rock) {
                s.put(NovigenSeaBlocks.PLUMOSE_ANEMONE);
            }
            return;
        }
        if (s.rock) {
            if (r < 0.13f) s.group(NovigenSeaBlocks.PLUMOSE_ANEMONE, 1 + s.rand.nextInt(4), 2);
            else if (r < 0.19f) s.put(NovigenSeaBlocks.SEA_URCHIN);
            else if (r < 0.23f) s.put(NovigenSeaBlocks.STARFISH);
            else if (r < 0.40f && s.depth < 40) s.put(NovigenSeaBlocks.ROCKWEED);
            return;
        }
        float weed = s.patch(38.0f, 8);
        if (weed > 0.1f && s.depth < 45) {
            float pick = s.patch(61.0f, 9);
            if (pick > 0.3f && s.depth >= 5 && s.depth < 26) {
                if (r < 0.17f) kelp(s, NovigenBlocks.BULL_KELP, NovigenBlocks.BULL_KELP_PLANT, 4 + s.rand.nextInt(11));
            } else if (r < 0.45f) {
                grass(s, pick > -0.2f ? NovigenBlocks.EELGRASS : NovigenBlocks.TALL_EELGRASS);
            }
        } else if (forest > -0.35f && forest < 0.0f && s.depth < 60 && r < 0.05f) {
            s.group(NovigenSeaBlocks.SEA_URCHIN, 2 + s.rand.nextInt(4), 3); // grazed bare around the forests
        } else if (r < 0.012f) {
            s.put(NovigenSeaBlocks.STARFISH);
        }
    }

    /** Soft corals, anemones and sponges on the crags, bull kelp in the shallows, glowing sea pens on the dark plains. */
    private static void cold(Spot s) {
        float r = s.rand.nextFloat();
        if (s.depth < 24 && s.patch(40.0f, 10) > 0.05f) {
            if (r < 0.13f && s.depth >= 5) kelp(s, NovigenBlocks.BULL_KELP, NovigenBlocks.BULL_KELP_PLANT, 4 + s.rand.nextInt(12));
            else if (r < 0.34f) s.put(NovigenSeaBlocks.ROCKWEED);
            return;
        }
        if (s.rock) {
            float garden = s.patch(24.0f, 11);
            if (garden < -0.2f) return;
            if (r < 0.15f) s.group(NovigenSeaBlocks.DEAD_MANS_FINGERS, 2 + s.rand.nextInt(4), 2);
            else if (r < 0.24f) s.put(NovigenSeaBlocks.PLUMOSE_ANEMONE);
            else if (r < 0.32f && s.depth > 34) s.group(NovigenSeaBlocks.GLASS_SPONGE, 1 + s.rand.nextInt(3), 2);
            else if (r < 0.36f) s.put(NovigenSeaBlocks.SEA_URCHIN);
            else if (r < 0.39f) s.put(NovigenSeaBlocks.STARFISH);
            return;
        }
        if (s.depth > 36 && s.patch(44.0f, 12) > 0.30f) {
            if (r < 0.10f) s.group(NovigenSeaBlocks.SEA_PEN, 1 + s.rand.nextInt(3), 3);
        } else if (r < 0.014f) {
            s.group(NovigenSeaBlocks.STARFISH, 1 + s.rand.nextInt(3), 3);
        } else if (r < 0.022f && s.depth > 50) {
            s.put(NovigenSeaBlocks.GLASS_SPONGE);
        }
    }

    /** Broad blades of sugar kelp on the moraines wherever light falls through the leads. */
    private static void breakaway(Spot s) {
        float r = s.rand.nextFloat();
        if (s.depth < 48 && s.patch(42.0f, 13) > 0.0f) {
            if (r < 0.40f) s.put(NovigenSeaBlocks.SUGAR_KELP);
            else if (r < 0.50f) s.put(NovigenSeaBlocks.ROCKWEED);
            else if (r < 0.52f) s.put(NovigenSeaBlocks.SEA_URCHIN);
            return;
        }
        if (s.rock && s.patch(22.0f, 14) > -0.1f) {
            if (r < 0.10f) s.group(NovigenSeaBlocks.PLUMOSE_ANEMONE, 1 + s.rand.nextInt(3), 2);
            else if (r < 0.18f) s.group(NovigenSeaBlocks.DEAD_MANS_FINGERS, 1 + s.rand.nextInt(4), 2);
        } else if (r < 0.020f) {
            s.group(NovigenSeaBlocks.STARFISH, 2 + s.rand.nextInt(5), 3);
        } else if (r < 0.034f && s.depth > 40) {
            s.put(NovigenSeaBlocks.SEA_PEN);
        }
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

    // ------------------------------------------------------------------ grass and kelp

    /** A sea grass; the tall one takes two blocks where there is room. */
    private static void grass(Spot s, RegistryObject<Block> block) {
        if (s.depth < 3 && block == NovigenBlocks.TALL_EELGRASS) block = NovigenBlocks.EELGRASS;
        if (block == NovigenBlocks.TALL_EELGRASS) {
            BlockPos up = s.pos.above();
            if (s.level.getBlockState(up).is(Blocks.WATER)) {
                BlockState tall = block.get().defaultBlockState();
                s.level.setBlock(s.pos, tall.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.LOWER), 2);
                s.level.setBlock(up, tall.setValue(TallSeagrassBlock.HALF, DoubleBlockHalf.UPPER), 2);
                return;
            }
            block = NovigenBlocks.EELGRASS;
        }
        s.put(block);
    }

    /** A kelp column of up to {@code length} blocks that stops one block under the surface, head on top. */
    private static void kelp(Spot s, RegistryObject<Block> head, RegistryObject<Block> body, int length) {
        int y = s.pos.getY(), len = Math.min(s.depth - 1, length), placed = 0;
        while (placed < len && s.level.getBlockState(s.pos.set(s.x, y + placed, s.z)).is(Blocks.WATER)
                && s.level.getBlockState(s.pos.set(s.x, y + placed + 1, s.z)).is(Blocks.WATER)) placed++;
        if (placed < 2) {
            s.pos.set(s.x, y, s.z);
            return;
        }
        BlockState stem = body.get().defaultBlockState();
        for (int h = 0; h < placed - 1; h++) s.level.setBlock(s.pos.set(s.x, y + h, s.z), stem, 2);
        s.level.setBlock(s.pos.set(s.x, y + placed - 1, s.z), head.get().defaultBlockState().setValue(KelpBlock.AGE, 17 + s.rand.nextInt(8)), 2);
    }
}
