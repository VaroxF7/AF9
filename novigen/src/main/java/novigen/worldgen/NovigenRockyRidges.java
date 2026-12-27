package novigen.worldgen;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegistryObject;

import novigen.NovigenCaveSlabs;
import novigen.NovigenRocks;
import novigen.util.NoiseGenerator;

/**
 * The ground of Rocky Ridges, the skerry coast of cool and cold seas (after the Stockholm and Turku archipelagos): bare, glacially smoothed
 * pink-grey granite whalebacks ({@link NovigenTerrain#rockyRidgeRelief}) that run straight into the sea, with
 * <ul>
 * <li>bands at the water's edge only: a broken black band right at the water line (basalt, the "sea tar" lichen) and a dark wet band one
 * block up (phyllite);</li>
 * <li>in the wash zone the cleanest pink rock (TFC granite, a muted pink-grey; vanilla granite is too orange). Always the plain natural granite and
 * its slab, never the smooth (polished) granite form, which reads as a crafted block (Janne, 2026-12-17);</li>
 * <li>above it weathered rock, mostly warm grey (rhyolite) with pink granite, pale sun-bleached patches and grey lichen-aged gneiss that grows
 * with height, thin quartzite veins, and rough granite with fallen cobble on the steep lee steps;</li>
 * <li>thin soil in the low ground between the whalebacks and in hollows and clefts (grass, podzol, coarse dirt, moss), so heather and pines
 * stand there and the crowns, the lee steps and the wash zone stay bare;</li>
 * <li>sand and gravel only in a few sheltered coves at the water;</li>
 * <li>half slabs of the same rock on the one-block steps of the gentle ramps, so a dome reads as one smooth shell (never on the steep lee side,
 * whose steps stay as fresh fracture faces).</li>
 * </ul>
 * Everything is a pure function of the position, the height field and the noise, and it runs inside {@link NovigenColumns#paintSurface}, so the
 * real chunks and Noviux SeedGen paint the same blocks. Written for Novigen; no code or data of other mods.
 */
public final class NovigenRockyRidges {

    private NovigenRockyRidges() {}

    public static final String ID = "novigen:rocky_ridges";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(NovigenColumns.biomeId(biome));
    }

    /** The rocks and their slabs: Novigen's TFC rocks in the game, vanilla stand-ins where the registry is not there (unit tests). */
    static final class Palette {
        final BlockState granite, gneiss, rhyolite, quartzite, cobble, phyllite, basalt;
        final Map<Block, BlockState> slabs = new IdentityHashMap<>();
        final boolean tfc;

        Palette() {
            BlockState g = NovigenRocks.raw("granite");
            this.tfc = g != null;
            if (tfc) {
                granite = g;
                gneiss = orElse(NovigenRocks.raw("gneiss"), Blocks.ANDESITE.defaultBlockState());
                rhyolite = orElse(NovigenRocks.raw("rhyolite"), Blocks.STONE.defaultBlockState());
                quartzite = orElse(NovigenRocks.raw("quartzite"), Blocks.DIORITE.defaultBlockState());
                cobble = form("granite_cobble", Blocks.COBBLESTONE.defaultBlockState());
                phyllite = orElse(NovigenRocks.raw("phyllite"), Blocks.TUFF.defaultBlockState());
                basalt = orElse(NovigenRocks.raw("basalt"), Blocks.SMOOTH_BASALT.defaultBlockState());
                for (BlockState rock : new BlockState[] {granite, gneiss, rhyolite, quartzite, phyllite, basalt}) {
                    Block slab = NovigenCaveSlabs.slabOf(rock.getBlock());
                    if (slab != null) slabs.put(rock.getBlock(), slab.defaultBlockState());
                }
                slab(cobble, "granite_cobble_slab");
            } else {
                granite = Blocks.GRANITE.defaultBlockState();
                gneiss = Blocks.ANDESITE.defaultBlockState();
                rhyolite = Blocks.STONE.defaultBlockState();
                quartzite = Blocks.DIORITE.defaultBlockState();
                cobble = Blocks.COBBLESTONE.defaultBlockState();
                phyllite = Blocks.TUFF.defaultBlockState();
                basalt = Blocks.SMOOTH_BASALT.defaultBlockState();
                slabs.put(Blocks.GRANITE, Blocks.GRANITE_SLAB.defaultBlockState());
                slabs.put(Blocks.ANDESITE, Blocks.ANDESITE_SLAB.defaultBlockState());
                slabs.put(Blocks.STONE, Blocks.STONE_SLAB.defaultBlockState());
                slabs.put(Blocks.DIORITE, Blocks.DIORITE_SLAB.defaultBlockState());
                slabs.put(Blocks.COBBLESTONE, Blocks.COBBLESTONE_SLAB.defaultBlockState());
            }
        }

        private static BlockState orElse(BlockState s, BlockState fallback) {
            return s != null ? s : fallback;
        }

        private static BlockState form(String id, BlockState fallback) {
            try {
                RegistryObject<Block> ro = NovigenRocks.BLOCKS.get(id);
                return ro != null && ro.isPresent() ? ro.get().defaultBlockState() : fallback;
            } catch (RuntimeException | LinkageError e) {
                return fallback;
            }
        }

        private void slab(BlockState full, String slabId) {
            BlockState s = form(slabId, null);
            if (s != null) slabs.put(full.getBlock(), s);
        }

        /** The bottom slab of a rock, or null when it has none. */
        BlockState slabOf(BlockState rock) {
            return slabs.get(rock.getBlock());
        }
    }

    private static volatile Palette palette;

    static Palette palette() {
        Palette p = palette;
        if (p == null) {
            p = new Palette();
            palette = p;
        }
        return p;
    }

    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState PODZOL = Blocks.PODZOL.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState MOSS = Blocks.MOSS_BLOCK.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();

    /** Soil collects where this score (hollow depth, height above the water, noise, minus steepness) is above the value; moss rims a little below it. */
    static final float SOIL_MIN = 0.45f;
    static final float MOSS_MIN = 0.37f;
    /** A slab lip only on ramps gentler than this (blocks of rise per block over a 7 block span): the steep lee steps stay bare. */
    static final float SLAB_MAX_GRADIENT = 0.6f;

    /**
     * Paints the top of a Rocky Ridges column that stands out of the water ({@code topY >= seaLevel}, the ground block at {@code topY}).
     *
     */
    static void paint(NovigenColumns.Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY,
            int seaLevel, int minY) {
        Palette p = palette();
        int above = topY - seaLevel;
        float hf = biomes.heightFAt(wx, wz, seaLevel);
        // hollow (+) or crown (-): the four columns three blocks out against this one
        float around = (biomes.heightFAt(wx - 3, wz, seaLevel) + biomes.heightFAt(wx + 3, wz, seaLevel)
                + biomes.heightFAt(wx, wz - 3, seaLevel) + biomes.heightFAt(wx, wz + 3, seaLevel)) * 0.25f;
        float hollow = around - hf;
        // the same at eight blocks: the crown of a whaleback (bare) against the low ground between them (soil and pines)
        float around8 = (biomes.heightFAt(wx - 8, wz, seaLevel) + biomes.heightFAt(wx + 8, wz, seaLevel)
                + biomes.heightFAt(wx, wz - 8, seaLevel) + biomes.heightFAt(wx, wz + 8, seaLevel)) * 0.25f;
        float hollow8 = around8 - hf;
        int waterNear = waterNear(biomes, wx, wz, seaLevel);
        // the slope from the raw heights (not the surface pass's maxDiff, which is one block off over every chunk edge and drew the chunk grid
        // into the soil and rock patterns)
        int maxDiff = localStep(biomes, wx, wz, seaLevel);
        float local = noise.noise2(wx / 7.0f + 513.0f, wz / 7.0f - 291.0f); // patches of 4 to 12 blocks
        float region = noise.noise2(wx / 96.0f - 177.0f, wz / 96.0f + 233.0f); // zones of 60 to 130 blocks

        BlockState top;
        BlockState under;
        boolean rock = true;
        float cove = noise.noise2(wx / 38.0f + 71.0f, wz / 38.0f - 19.0f) + hollow * 0.3f;
        if (above <= 1 && maxDiff <= 1 && waterNear <= 2 && cove > 0.5f) {
            // a sheltered cove at the water between the knobs: a little sand and shingle
            top = local > 0.2f ? GRAVEL : SAND;
            under = top;
            rock = false;
        } else if (above <= 1 && waterNear <= 2 - above) {
            // the water's edge only (a gentle ramp would otherwise turn every block at the water line dark): a broken black band right at the
            // water (sea tar lichen) with the wet rock in its gaps, and one block up the dark wet band with flecks of black and of clean rock
            top = above == 0 ? (local > -0.35f ? p.basalt : p.phyllite) : (local > 0.55f ? p.basalt : (local < -0.45f ? p.granite : p.phyllite));
            under = p.granite;
        } else if (waterNear <= 2) {
            // the wash zone just back from the edge: bare, washed clean, the palest pink of the coast
            top = p.granite;
            under = p.granite;
        } else {
            // soil gathers in the low ground between the whalebacks and in hollows and clefts, the crowns and the steep lee steps stay bare
            // (a level stretch of low ground is a wet meadow in patches, not a bare rock pavement)
            float lowFlat = above <= 2 && maxDiff == 0 && gradient(biomes, wx, wz, seaLevel) < 0.2f ? 0.35f : 0.0f;
            float soilScore = hollow * 0.6f + Math.max(-1.2f, Math.min(1.2f, hollow8 * 0.35f)) + smooth(0.5f, 5.0f, above) * 0.3f + 0.05f + lowFlat
                    + noise.noise2(wx / 11.0f - 41.0f, wz / 11.0f + 77.0f) * 0.35f - (maxDiff >= 2 ? 0.8f : 0.0f);
            if (soilScore > SOIL_MIN) {
                // a soil pocket in a hollow or cleft: grass with podzol, coarse dirt and moss, one block of dirt over the rock
                float s = noise.noise2(wx / 5.3f + 9.0f, wz / 5.3f - 4.0f);
                top = s > 0.65f ? COARSE_DIRT : (s > 0.35f ? PODZOL : (s < -0.45f ? MOSS : GRASS)); // mostly grass, a little needle litter
                under = DIRT;
                rock = false;
            } else if (soilScore > MOSS_MIN && maxDiff <= 1) {
                // the damp rim of a hollow: moss straight on the rock
                top = MOSS;
                under = p.granite;
                rock = false;
            } else {
                top = rockAt(p, noise, wx, wz, above, maxDiff, local, region);
                under = p.granite;
            }
        }

        // the steep lee steps show rock down their whole face, the rest gets a skin of three blocks
        int depth = rock && maxDiff >= 2 ? Math.min(14, 3 + maxDiff * 2) : 3;
        int painted = 0;
        for (int y = topY; y >= Math.max(minY + 1, topY - depth); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            BlockState out;
            if (painted == 0) out = top;
            else if (painted == 1) out = under;
            else out = rock ? rockAt(p, noise, wx, wz, y - seaLevel, maxDiff, local, region) : p.granite;
            col.set(y, out);
            painted++;
        }

        if (rock && painted > 0) slabLip(col, biomes, p, top, wx, wz, topY, hf, seaLevel);
    }

    /** The bare rock block at a height above the water: veins, rough lee steps, the clean washed band, grey lichen-aged patches higher up, granite. */
    private static BlockState rockAt(Palette p, NoiseGenerator noise, int wx, int wz, int above, int maxDiff, float local, float region) {
        if (Math.abs(noise.noise2(wx / 29.0f + 61.0f, wz / 29.0f - 7.0f)) < 0.012f) return p.quartzite; // thin pale veins (about 3%)
        if (maxDiff >= 2) return local > 0.45f ? p.cobble : p.granite; // plucked lee steps: rough granite and fallen blocks
        if (above <= 1) return p.granite; // freshly uplifted, wave-washed: the cleanest pink rock
        if (above <= 3 && local < -0.1f) return p.granite; // the washed pink thins out going up
        float grey = region * 0.6f + local * 0.4f + (above - 4) * 0.03f;
        if (grey > 0.3f) return region > 0.0f ? p.gneiss : p.rhyolite;
        if (local < -0.4f) return p.granite;
        // weathered rock in patches of 5 to 20 blocks: mostly warm grey (rhyolite), pink granite and some sun-bleached pale rock (quartzite), so
        // above the wash zone the coast reads grey with a pink cast, as in the reference photo, and the clean pink stays at the water
        float weather = noise.noise2(wx / 17.0f - 211.0f, wz / 17.0f + 157.0f);
        if (weather > -0.05f) return p.rhyolite;
        if (weather < -0.4f) return p.quartzite;
        return p.granite;
    }

    /**
     * A half slab of the same rock on the low side of a one-block step, where the slope as a whole is gentle (a stoss ramp): one neighbour is
     * exactly one block higher, none is two or more higher or lower (a cliff or a lee step), and the unrounded ground lies at or above the middle
     * of the block, so on a ramp the half step falls where the real surface is.
     */
    private static void slabLip(NovigenColumns.Column col, NovigenBiomeSource biomes, Palette p, BlockState top, int wx, int wz, int topY, float hf,
            int seaLevel) {
        if (topY < seaLevel || !col.get(topY + 1).isAir()) return;
        float off = hf - topY;
        if (off < -0.2f || off > 0.75f) return; // a structure's foundation or a clamped height: not this column's own ground
        BlockState slab = p.slabOf(col.get(topY)); // always the slab of the block it lies on, whatever was painted
        if (slab == null) return;
        int[] nb = {
                NovigenColumns.rawHeight(biomes, wx - 1, wz, seaLevel), NovigenColumns.rawHeight(biomes, wx + 1, wz, seaLevel),
                NovigenColumns.rawHeight(biomes, wx, wz - 1, seaLevel), NovigenColumns.rawHeight(biomes, wx, wz + 1, seaLevel)};
        boolean step = false;
        for (int h : nb) {
            int d = h - topY;
            if (d >= 2 || d <= -2) return;
            if (d == 1) step = true;
        }
        if (!step) return;
        if (gradient(biomes, wx, wz, seaLevel) >= SLAB_MAX_GRADIENT) return;
        col.set(topY + 1, slab);
    }

    /** Mountain slab lip: the Rocky Ridges slab shaping on mountain rock faces (any rock with a cave slab), on the gentler parts of the slope. */
    static final float MOUNTAIN_SLAB_MAX_GRADIENT = 1.1f;

    static void mountainSlabLip(NovigenColumns.Column col, NovigenBiomeSource biomes, int wx, int wz, int topY, int seaLevel) {
        if (topY < seaLevel || !col.get(topY + 1).isAir()) return;
        Block slabBlock = NovigenCaveSlabs.slabOf(col.get(topY).getBlock());
        if (slabBlock == null) return;
        float off = biomes.heightFAt(wx, wz, seaLevel) - topY;
        if (off < -0.2f || off > 0.75f) return;
        boolean step = false;
        int[] nb = {
                NovigenColumns.rawHeight(biomes, wx - 1, wz, seaLevel), NovigenColumns.rawHeight(biomes, wx + 1, wz, seaLevel),
                NovigenColumns.rawHeight(biomes, wx, wz - 1, seaLevel), NovigenColumns.rawHeight(biomes, wx, wz + 1, seaLevel)};
        for (int h : nb) {
            int d = h - topY;
            if (d >= 2 || d <= -2) return;
            if (d == 1) step = true;
        }
        if (!step || gradient(biomes, wx, wz, seaLevel) >= MOUNTAIN_SLAB_MAX_GRADIENT) return;
        col.set(topY + 1, slabBlock.defaultBlockState());
    }

    /**
     * The biggest height step to the four neighbouring columns, with water counted at the water line: what {@link NovigenColumns#maxDiff} measures
     * inside a chunk, but the same on both sides of a chunk edge.
     */
    static int localStep(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        int self = Math.max(seaLevel, NovigenColumns.rawHeight(biomes, wx, wz, seaLevel));
        int m = Math.abs(Math.max(seaLevel, NovigenColumns.rawHeight(biomes, wx - 1, wz, seaLevel)) - self);
        m = Math.max(m, Math.abs(Math.max(seaLevel, NovigenColumns.rawHeight(biomes, wx + 1, wz, seaLevel)) - self));
        m = Math.max(m, Math.abs(Math.max(seaLevel, NovigenColumns.rawHeight(biomes, wx, wz - 1, seaLevel)) - self));
        return Math.max(m, Math.abs(Math.max(seaLevel, NovigenColumns.rawHeight(biomes, wx, wz + 1, seaLevel)) - self));
    }

    /** 1 when a neighbouring column (the eight around) is under water, 2 when one two blocks out (straight) is, 3 otherwise. */
    public static int waterNear(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && NovigenColumns.rawHeight(biomes, wx + dx, wz + dz, seaLevel) < seaLevel) return 1;
            }
        }
        if (NovigenColumns.rawHeight(biomes, wx - 2, wz, seaLevel) < seaLevel || NovigenColumns.rawHeight(biomes, wx + 2, wz, seaLevel) < seaLevel
                || NovigenColumns.rawHeight(biomes, wx, wz - 2, seaLevel) < seaLevel || NovigenColumns.rawHeight(biomes, wx, wz + 2, seaLevel) < seaLevel) {
            return 2;
        }
        return 3;
    }

    /** The average slope over a 7 block span (blocks of rise per block), from the raw heights. */
    static float gradient(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        int dx = NovigenColumns.rawHeight(biomes, wx + 3, wz, seaLevel) - NovigenColumns.rawHeight(biomes, wx - 3, wz, seaLevel);
        int dz = NovigenColumns.rawHeight(biomes, wx, wz + 3, seaLevel) - NovigenColumns.rawHeight(biomes, wx, wz - 3, seaLevel);
        return (float) Math.sqrt((double) dx * dx + (double) dz * dz) / 6.0f;
    }

    /**
     * The bed under the water of a rocky coast, down to {@code maxDepth}: the granite carries on under the water,
     * with gravel in the hollows and some sand. Null where it is deeper (the ordinary sea floor).
     */
    static BlockState seabed(NoiseGenerator noise, int wx, int wz, int depth, float n1, float n2) {
        if (depth > 10) return null;
        Palette p = palette();
        if (n2 < -0.3f) return GRAVEL;
        if (n1 > 0.55f) return SAND;
        return p.granite;
    }

    /** Whether a block is one of the slabs that lie on the ground here or in the Highland Savanna (so a cave mouth under it can take it away). */
    static boolean isLipSlab(BlockState s) {
        return s.getBlock() instanceof SlabBlock && (palette().slabs.containsValue(s) || NovigenCaveSlabs.isCaveSlab(s.getBlock()) || NovigenHighlandsGround.isSlab(s));
    }

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }
}
