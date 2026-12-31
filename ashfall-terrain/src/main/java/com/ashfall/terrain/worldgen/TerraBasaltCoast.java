package com.ashfall.terrain.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraRocks;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The Basalt Coast ({@code ashfall_terrain:basalt_coast}): a cliff of hexagonal basalt columns rising from the sea, as at Reynisfjara, Stuðlagil or
 * Fingal's Cave. Written for Terra from scratch.
 * <ul>
 * <li>The ground is cut into a lattice of hexagonal cells about four blocks across (the lattice is warped a little so the edges are not ruler
 * straight). Each cell is one column with a flat top: at the water the cells are level with the shelf or broken stubs one or two blocks high,
 * and the further inland, the taller they stand, up to 6-14 blocks, so the coast reads as a stepped wall of columns above a black beach.</li>
 * <li>Most columns are the weathered grey {@code basalt_column}, some are dark TFC basalt; the tallest ones sometimes carry a cap of turf.</li>
 * <li>At the water, and anywhere the ground is low and not in a column, the ground is black shingle ({@code basalt_shingle}) with patches of
 * basalt cobble and loose basalt, never smooth basalt or blackstone patches.</li>
 * </ul>
 * Everything is a pure function of the position, the height field and the noise, run inside {@link TerraColumns#paintSurface}.
 */
public final class TerraBasaltCoast {

    private TerraBasaltCoast() {}

    public static final String ID = "ashfall_terrain:basalt_coast";

    public static boolean is(Holder<Biome> biome) {
        return ID.equals(TerraColumns.biomeId(biome));
    }

    /** How far inland (blocks from the water) the basalt coast reaches: 42 to 72, a strip along the water only. Shared with the biome source. */
    public static float band(NoiseGenerator n, int wx, int wz) {
        return 42.0f + 30.0f * (n.noise2(wx / 150.0f + 91.0f, wz / 150.0f - 33.0f) * 0.5f + 0.5f);
    }

    private static final float R = 2.3f; // hexagon radius in blocks (about 4 blocks across the flats)
    private static final float SQRT3 = 1.7320508f;

    static final class Palette {
        final BlockState column, shingle, basalt, cobble;
        final boolean mod;

        Palette(boolean registries) {
            BlockState b = registries ? TerraRocks.raw("basalt") : null;
            mod = b != null;
            basalt = mod ? b : Blocks.BASALT.defaultBlockState();
            BlockState c = TerraRocks.raw("basalt_cobble");
            cobble = c != null ? c : Blocks.COBBLESTONE.defaultBlockState();
            column = mod ? block(TerraBlocks.BASALT_COLUMN.get(), Blocks.ANDESITE) : Blocks.ANDESITE.defaultBlockState();
            shingle = mod ? block(TerraBlocks.BASALT_SHINGLE.get(), Blocks.BLACKSTONE) : Blocks.BLACKSTONE.defaultBlockState();
        }

        private static BlockState block(Block b, Block fallback) {
            return (b != null ? b : fallback).defaultBlockState();
        }
    }

    private static volatile Palette palette;

    static Palette palette() {
        Palette p = palette;
        if (p == null) {
            try {
                p = new Palette(true);
            } catch (RuntimeException | LinkageError e) { // the registries are not attached (unit tests)
                p = new Palette(false);
            }
            palette = p;
        }
        return p;
    }

    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState MOSS = Blocks.MOSS_BLOCK.defaultBlockState();

    /** The hexagonal cell holding a column: centre x and z (blocks) and a 0..1 hash of the cell. */
    private static final class Cell {
        int cx, cz;
        float h0, h1, h2, h3;
        float distToCentre;
    }

    private static float hash01(long v) {
        v ^= v >>> 33;
        v *= 0xff51afd7ed558ccdL;
        v ^= v >>> 33;
        v *= 0xc4ceb9fe1a85ec53L;
        v ^= v >>> 33;
        return (v & 0xFFFFFF) / (float) 0x1000000;
    }

    private static Cell cellOf(NoiseGenerator noise, int wx, int wz) {
        // warp the lattice a little so the joints wander
        float x = wx + 0.5f + noise.noise2(wx / 8.0f + 31.0f, wz / 8.0f - 7.0f) * 1.3f;
        float z = wz + 0.5f + noise.noise2(wx / 8.0f - 59.0f, wz / 8.0f + 23.0f) * 1.3f;
        float q = (SQRT3 / 3.0f * x - z / 3.0f) / R;
        float r = (2.0f / 3.0f * z) / R;
        float s = -q - r;
        int rq = Math.round(q), rr = Math.round(r), rs = Math.round(s);
        float dq = Math.abs(rq - q), dr = Math.abs(rr - r), ds = Math.abs(rs - s);
        if (dq > dr && dq > ds) rq = -rr - rs;
        else if (dr > ds) rr = -rq - rs;
        Cell c = new Cell();
        c.cx = Math.round(R * SQRT3 * (rq + rr / 2.0f));
        c.cz = Math.round(R * 1.5f * rr);
        long salt = Float.floatToRawIntBits(noise.noise2(1234.5f, 678.9f));
        long key = (rq * 73856093L) ^ (rr * 19349663L) ^ (salt * 83492791L);
        c.h0 = hash01(key);
        c.h1 = hash01(key + 0x9E3779B97F4A7C15L);
        c.h2 = hash01(key + 2 * 0x9E3779B97F4A7C15L);
        c.h3 = hash01(key + 3 * 0x9E3779B97F4A7C15L);
        float ddx = x - (R * SQRT3 * (rq + rr / 2.0f));
        float ddz = z - R * 1.5f * rr;
        c.distToCentre = (float) Math.sqrt(ddx * ddx + ddz * ddz) / R;
        return c;
    }

    /**
     * Paints a Basalt Coast column that stands out of the water ({@code topY >= seaLevel}): raises the cell's column above the ground where the
     * cell is a column, otherwise lays the shingle beach or the basalt shelf.
     */
    static void paint(TerraColumns.Column col, TerraBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, int minY) {
        Palette p = palette();
        Cell cell = cellOf(noise, wx, wz);
        float coast = biomes.coastDistanceAt(cell.cx, cell.cz);
        int centreGround = Math.max(seaLevel, TerraColumns.rawHeight(biomes, cell.cx, cell.cz, seaLevel));
        if (Float.isNaN(coast)) coast = (centreGround - seaLevel) * 8.0f;
        float band = band(noise, cell.cx, cell.cz);
        float region = noise.noise2(cell.cx / 130.0f + 17.0f, cell.cz / 130.0f - 61.0f) * 0.5f + 0.5f; // 0..1, how tall this stretch stands
        // the cliff stands at the water and sinks back into the land behind it (it used to rise inland, so the tallest columns stood far from the sea)
        float t = smooth(3.0f, 14.0f, coast) * (1.0f - smooth(band * 0.35f, band * 0.95f, coast));
        float maxH = 6.0f + 8.0f * region;
        int h = Math.round(t * maxH * (0.45f + 0.55f * cell.h0));
        if (h <= 0 && coast > 1.0f && coast < band && cell.h1 < 0.30f) h = 1 + (cell.h2 < 0.35f ? 1 : 0); // broken stubs at the foot
        if (t > 0.3f && cell.h3 < 0.06f) h = 0; // a gap where a column fell
        if (h > 0 && cell.distToCentre > 0.82f && cell.h2 > 0.5f) h--; // ragged rims
        int cellTop = centreGround + h;

        BlockState columnBlock = cell.h1 < 0.72f ? p.column : p.basalt;
        float local = noise.noise2(wx / 6.0f + 77.0f, wz / 6.0f - 12.0f);
        int above = topY - seaLevel;
        boolean inColumn = h > 0 && cellTop > topY;

        BlockState top;
        BlockState under;
        if (inColumn) {
            top = columnBlock;
            under = columnBlock;
            boolean cap = h >= 7 && t > 0.55f && cell.h3 > 0.5f && cellTop > seaLevel + 6;
            for (int y = topY; y >= Math.max(minY + 1, topY - 2); y--) {
                BlockState cur = col.get(y);
                if (cur.is(Blocks.WATER) || cur.isAir()) continue;
                col.set(y, columnBlock);
            }
            for (int y = topY + 1; y <= cellTop; y++) col.set(y, columnBlock);
            if (cap) {
                col.set(cellTop, local > -0.3f ? GRASS : MOSS);
                col.set(cellTop - 1, DIRT);
            }
            return;
        }

        int waterNear = TerraRockyRidges.waterNear(biomes, wx, wz, seaLevel);
        float soil = smooth(band * 0.6f, band, coast) + noise.noise2(wx / 14.0f + 5.0f, wz / 14.0f + 9.0f) * 0.25f;
        if (soil > 0.62f && above >= 2) {
            // the landward edge of the belt: the basalt gives way to turf
            top = GRASS;
            under = DIRT;
        } else if (above <= 2 || waterNear <= 3 || coast < 14.0f + local * 4.0f) {
            // the black beach: shingle, with loose basalt and cobble patches
            top = local > 0.45f ? p.basalt : (local < -0.5f ? p.cobble : p.shingle);
            under = p.shingle;
        } else {
            top = local > 0.5f ? p.shingle : (local < -0.55f ? p.cobble : p.basalt);
            under = p.basalt;
        }
        int painted = 0;
        for (int y = topY; y >= Math.max(minY + 1, topY - 3); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            col.set(y, painted == 0 ? top : (painted == 1 ? under : p.basalt));
            painted++;
        }
    }

    /** The sea floor of a basalt coast: black shingle. */
    static BlockState seabed(int depth, float n1) {
        return depth <= 12 && n1 < 0.55f ? palette().shingle : palette().basalt;
    }

    private static float smooth(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }
}
