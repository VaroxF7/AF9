package novigen.worldgen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import novigen.util.NoiseGenerator;

/**
 * The red rock of the Sand Swept Savanna, as shapes in three dimensions (Janne's two reference builds of 2026-12-25: a red mesa with a sandy top, a second
 * terraced tier, stacked spires, an overhanging prow and stepped sand at its foot; and low, tilted desert rocks that run from grey through red to cream).
 *
 * <ul>
 * <li>{@link Mesa}: a mesa (or, small, a butte) with fluted walls, a recessed band, a rim that hangs over, sometimes a long prow and an alcove, a terraced upper
 * tier, and an apron of sand steps and red ribs that climbs to its foot, so the walls never start straight out of a flat.</li>
 * <li>{@link Arch}: a wall of rock with a window through it.</li>
 * <li>{@link Pillar}: a stacked spire with a wider cap, alone in groups or on a mesa's rim.</li>
 * <li>{@link Outcrop}: a low tilted rock with a leaning head and a hollow under its flank.</li>
 * </ul>
 *
 * Everything is a pure function of the seed and the position: {@link #near} finds the rocks around a chunk from three coarse grids, {@link #column} says what one
 * column of them holds. So it does not matter which chunk is made first, and Noviux SeedGen builds the same rocks. No code or data of other mods.
 */
final class NovigenSandSweptRocks {

    private NovigenSandSweptRocks() {}

    // what a block of a column is (the painter turns it into a block)
    static final byte AIR = 0, RED = 1, DARK = 2, CREAM = 3, SAND = 4, TOP = 5, GREY = 6;

    /** The highest rock over the ground of its column, in blocks. */
    static final int MAX_HEIGHT = 128;

    sealed interface Rock permits Mesa, Arch, Pillar, Outcrop, Settled {
        int x();

        int z();

        /** No part of it reaches farther than this from its centre. */
        int reach();

        /** Writes its blocks into {@code out} (index 0 is the ground block, 1 the block above it ...); never overwrites rock that is there. */
        void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out);
    }

    // ------------------------------------------------------------------------------------------------------------ shapes

    private static float smooth(float a, float b, float v) {
        float t = Math.max(0.0f, Math.min(1.0f, (v - a) / (b - a)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static void put(byte[] out, int i, byte what) {
        if (i >= 0 && i < out.length && (out[i] == AIR || out[i] == SAND)) out[i] = what;
    }

    /**
     * {@code a}, {@code b}: half axes along the angle {@code ang}; {@code base}: the ground it stands on; {@code h1}: height of the wall, {@code h2}: of the
     * terraced tier on top (0: none); {@code prow}: how far the prow hangs out at the angle {@code prowAng} (0: none); {@code alcove}: radius of the hollow in
     * the wall at the angle {@code alcoveAng} (0: none).
     */
    record Mesa(int x, int z, float a, float b, float ang, int base, int h1, int h2, float prow, float prowAng, float alcove, float alcoveAng, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(a * 1.3f + Math.max(prow, 0.0f) + 40.0f);
        }

        /** Blocks inside the outline (negative outside it), before the prow. */
        float inside(NoiseGenerator n, int wx, int wz) {
            float dx = wx - x, dz = wz - z;
            // the outline is no ellipse: it is warped in broad bays and points
            float wide = 0.22f * a;
            dx += n.noise2(wx / 47.0f + salt, wz / 47.0f - salt) * wide;
            dz += n.noise2(wx / 47.0f - salt, wz / 47.0f + 31.0f + salt) * wide;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float u = dx * ca + dz * sa, v = -dx * sa + dz * ca;
            float r = (float) Math.sqrt(u * u / (a * a) + v * v / (b * b));
            float d = (1.0f - r) * (a * 0.35f + b * 0.65f);
            float k = Math.min(1.0f, a / 40.0f) * (1.0f - smooth(3.0f, 15.0f, -d)); // well outside the outline the noise is gone, else it would raise islets of rock
            // buttresses with clefts between them: the ridge lines of a noise bite into the outline, deepest where they are sharp
            float cleft = 1.0f - Math.abs(n.noise2(wx / 31.0f - salt, wz / 31.0f + 19.0f));
            return d + (n.noise2(wx / 26.0f + 7.0f, wz / 26.0f - salt) * 7.5f + n.noise2(wx / 12.0f - salt, wz / 12.0f + 3.0f) * 2.8f - 13.0f * smooth(0.80f, 1.0f, cleft)) * k;
        }

        /** The float height of the sandy table on top of the wall, over {@code base}. */
        private float table(NoiseGenerator n, int wx, int wz, float s) {
            return h1 + n.noise2(wx / 38.0f + salt, wz / 38.0f + 13.0f) * 2.6f + Math.min(5.0f, Math.max(0.0f, s) * 0.16f);
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dist = (float) Math.sqrt((double) (wx - x) * (wx - x) + (double) (wz - z) * (wz - z));
            if (dist > reach()) return;
            float s = inside(n, wx, wz);
            // the prow: the outline runs out to a point near the rim
            float out1 = 0.0f;
            if (prow > 0.0f && dist > 1.0f) {
                float c = (float) Math.cos(Math.atan2(wz - z, wx - x) - prowAng);
                out1 = prow * smooth(0.78f, 1.0f, c);
            }
            // the apron: sand steps and red ribs climbing to the foot of the wall, over the column's own ground
            float width = 21.0f + 9.0f * n.noise2(wx / 57.0f - salt, wz / 57.0f + 5.0f) * Math.min(1.0f, a / 40.0f);
            if (a < 30.0f) width *= 0.55f;
            float q = Math.min(1.0f, 1.0f + (s + 2.0f) / width);
            if (q > 0.0f) {
                float amp = 0.14f + 0.20f * (n.noise2(wx / 33.0f + salt, wz / 33.0f - 71.0f) + 0.8f);
                float hill = h1 * amp * q * (float) Math.sqrt(q);
                // broad sand treads with short risers
                float tread = hill / 3.0f + 0.35f * n.noise2(wx / 15.0f, wz / 15.0f - salt), fl = (float) Math.floor(tread);
                hill = Math.max(0.0f, (fl + smooth(0.30f, 1.0f, tread - fl)) * 3.0f);
                int top = Math.round(hill);
                float rib = n.noise2(wx / 11.0f - 19.0f, wz / 11.0f + salt) + 0.30f * n.noise2(wx / 4.0f + 2.0f, wz / 4.0f - 6.0f);
                boolean ledge = rib > 0.34f && q > 0.10f;
                if (ledge) top += 1 + Math.round((rib - 0.34f) * (3.0f + 13.0f * q));
                if (top > 0) {
                    for (int i = 0; i <= top; i++) put(out, i, ledge ? RED : (i > top - 2 ? SAND : (((ground + i) & 3) == 0 ? RED : CREAM)));
                } else if (q > 0.1f) {
                    put(out, 0, SAND);
                }
            }
            if (s + out1 < -4.5f) return;

            float flute = Math.abs(n.noise2(wx / 8.0f + salt, wz / 8.0f + 3.0f)) * 5.0f + n.noise2(wx / 3.7f - 5.0f, wz / 3.7f + salt) * 1.3f - 1.6f;
            float drip = n.noise2(wx / 3.6f + 3.0f, wz / 3.6f - salt) * 4.0f + n.noise2(wx / 9.0f - 3.0f, wz / 9.0f + salt) * 4.0f;
            float table = table(n, wx, wz, s);
            int rim = base + Math.round(table);
            float bandY = h1 * 0.26f + n.noise2(wx / 40.0f + 9.0f, wz / 40.0f + salt) * 2.5f;
            float bandDeep = 3.4f * smooth(-0.25f, 0.25f, n.noise2(wx / 24.0f + salt, wz / 24.0f + 77.0f));
            float ax = 0.0f, az = 0.0f;
            if (alcove > 0.0f) {
                float edge = (float) (a * b / Math.sqrt(Math.pow(b * Math.cos(alcoveAng - ang), 2) + Math.pow(a * Math.sin(alcoveAng - ang), 2)));
                ax = x + (float) Math.cos(alcoveAng) * edge * 0.94f;
                az = z + (float) Math.sin(alcoveAng) * edge * 0.94f;
            }
            for (int y = ground; y <= rim; y++) {
                float yr = y - base;
                float t = Math.max(0.0f, yr / h1);
                float off = flute * (1.0f - 0.55f * smooth(0.80f, 1.0f, t)) - 3.5f * (1.0f - Math.min(1.0f, t)) * (1.0f - Math.min(1.0f, t));
                off -= 1.5f * smooth(0.62f, 0.95f, t); // the whole rim leans out a little
                float band = Math.abs(yr - bandY);
                boolean dark = band < 1.6f && bandDeep > 0.8f;
                if (dark) off += bandDeep * (1.0f - band / 3.0f);
                float upper = Math.abs(yr - (h1 * 0.80f + 1.0f)); // a thin seam under the rim
                boolean seam = upper < 0.6f && bandDeep > 1.8f;
                if (seam) off += 1.4f;
                if (out1 > 0.0f) {
                    float p = 1.0f - (rim - y - drip * (rim - y > 2 ? 1.0f : 0.0f)) / (h1 * 0.72f);
                    if (p > 0.0f) off -= out1 * Math.min(1.0f, p) * (float) Math.sqrt(Math.min(1.0f, p));
                }
                if (s <= off) continue;
                if (alcove > 0.0f) {
                    float ex = (wx - ax) / alcove, ey = (yr - h1 * 0.30f) / (Math.min(alcove, h1 * 0.42f)), ez = (wz - az) / alcove;
                    if (ex * ex + ey * ey + ez * ez + 0.25f * n.noise2(wx / 5.0f + y * 0.3f, wz / 5.0f - y * 0.2f) < 1.0f && yr > 0.5f) continue;
                }
                byte what = y == rim ? TOP : (y >= rim - (h1 > 24 ? 2 : 1) ? CREAM : (dark || seam ? DARK : RED));
                put(out, y - ground, what);
            }

            // the terraced tier: beds of four or five blocks, each set back, with a dark seam under each and sand on every step
            if (h2 <= 0) return;
            float s2 = s - 9.0f - a * 0.12f - n.noise2(wx / 21.0f + 40.0f, wz / 21.0f - salt) * 6.0f
                    - 0.42f * ((wx - x) * (float) Math.cos(prowAng) + (wz - z) * (float) Math.sin(prowAng));
            if (s2 <= -1.5f) return;
            int y = rim + 1, topY = rim + h2;
            float wave = n.noise2(wx / 29.0f + salt, wz / 29.0f + 23.0f) * 2.2f; // the beds are no level sheets
            float set = 0.0f;
            for (int k = 0; y <= topY; k++) {
                // every bed has its own thickness (3 to 8 blocks) and its own setback; only a broad step carries sand
                int roll = Math.floorMod((int) (salt * 13.0f) + k * 7, 6);
                int end = Math.min(topY, rim + Math.round((k + 1) * 4.6f + (roll - 2.5f) * 0.8f + wave));
                float step = 0.6f + (roll % 3) * 2.1f + 2.4f * n.noise2(wx / 19.0f + k * 5.0f, wz / 19.0f + salt);
                float edge = set + n.noise2(wx / 6.0f - k * 9.0f, wz / 6.0f + 4.0f) * 1.8f + flute * 0.45f;
                if (end < y) continue;
                boolean any = false;
                for (int from = y; y <= end; y++) {
                    float e = y == from ? 0.6f + 0.6f * bandDeep / 3.4f : (y == end && any ? -0.6f : 0.0f); // a lip only over rock of its own column
                    if (s2 > edge + e) {
                        put(out, y - ground, y == end && (step > 1.4f || end == topY) ? TOP : (y == from && bandDeep > 1.0f ? DARK : RED));
                        any = true;
                    }
                }
                if (!any) return;
                set += Math.max(0.0f, step);
            }
        }
    }

    /** A fin of rock along {@code ang}, half length {@code len}, half width {@code w}, height {@code h}, with a window at {@code hole} (-1..1 of its length). */
    record Arch(int x, int z, float ang, float len, float w, int base, int h, float hole, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(len + 14.0f);
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dx = wx - x, dz = wz - z;
            if (dx * dx + dz * dz > (float) reach() * reach()) return;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float u = dx * ca + dz * sa, v = -dx * sa + dz * ca + n.noise2(wx / 19.0f + salt, wz / 19.0f) * 3.5f;
            float uu = Math.abs(u) / len;
            float rough = n.noise2(wx / 5.0f + salt, wz / 5.0f - 3.0f) * 1.3f;
            // sand banked up against the fin
            float d = Math.max(Math.abs(v) - w * 1.1f, (uu - 1.0f) * len);
            float bank = 1.0f - Math.max(0.0f, d) / 7.0f;
            if (bank > 0.0f) {
                int top = Math.round(3.2f * bank * bank * (1.0f + 0.5f * n.noise2(wx / 13.0f, wz / 13.0f + salt)));
                for (int i = 0; i <= top; i++) put(out, i, SAND);
            }
            if (uu >= 1.08f) return;
            float top = h * (1.0f - (float) Math.pow(Math.min(1.0f, uu), 3.5)) * (1.0f + 0.10f * n.noise2(wx / 14.0f + 5.0f, wz / 14.0f + salt)) + rough;
            int topY = base + Math.round(top);
            for (int y = ground; y <= topY; y++) {
                float t = (y - base) / (float) h;
                float half = w * (1.30f - 0.55f * smooth(0.0f, 0.55f, t) + 0.18f * smooth(0.72f, 0.95f, t)) + rough;
                if (Math.abs(v) >= half) continue;
                float hu = (u - hole * len) / (len * 0.44f), hy = (y - base - h * 0.18f) / (h * 0.52f);
                float ragged = 0.10f * n.noise2(wx / 4.0f + y * 0.25f, wz / 4.0f - y * 0.25f);
                if (hu * hu + hy * hy + ragged < 1.0f && y > ground) continue;
                put(out, y - ground, y == topY ? TOP : (y >= topY - 1 ? CREAM : RED));
            }
        }
    }

    /** A stacked spire: beds that bulge and pinch, a wider cap. */
    record Pillar(int x, int z, float r, int base, int h, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(r * 1.7f + 6.0f);
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dx = wx - x, dz = wz - z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d > reach()) return;
            float rough = n.noise2(wx / 3.3f + salt, wz / 3.3f - salt) * 0.75f;
            float foot = 1.0f - (d - r) / 4.5f;
            if (foot > 0.0f) {
                int top = Math.round(2.6f * Math.min(1.0f, foot) * (0.8f + 0.5f * rough));
                for (int i = 0; i <= top; i++) put(out, i, rough > 0.1f ? RED : SAND);
            }
            for (int y = ground; y <= base + h; y++) {
                float t = Math.max(0.0f, (y - base) / (float) h);
                float lean = n.noise2(salt, y / 23.0f) * 1.2f * t;
                float dd = (float) Math.sqrt((dx - lean) * (dx - lean) + (dz + lean * 0.6f) * (dz + lean * 0.6f));
                float bulge = 0.86f + 0.30f * n.noise2(salt - 7.0f, y / 3.6f);
                float rr = r * (1.30f - 0.72f * t) * bulge;
                boolean cap = y >= base + h - 3 && y < base + h;
                if (cap) rr = r * 0.88f;
                if (dd < rr + rough) put(out, y - ground, cap ? (y == base + h - 1 ? CREAM : RED) : (bulge < 0.76f ? DARK : RED));
            }
        }
    }

    /** A low rock that climbs along {@code ang} and leans over at its head; grey at the tail, red in the middle, cream at the head. */
    record Outcrop(int x, int z, float ang, float len, float w, int base, int h, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(len * 1.25f + 5.0f);
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dx = wx - x, dz = wz - z;
            if (dx * dx + dz * dz > (float) reach() * reach()) return;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float u = dx * ca + dz * sa, v = -dx * sa + dz * ca;
            float uu = u / len;
            float chunk = n.noise2(wx / 4.6f + salt, wz / 4.6f - 8.0f);
            float top = h * (0.22f + 0.78f * smooth(-1.0f, 0.55f, uu)) + chunk * 2.6f;
            int topY = base + Math.round(top);
            float tint = uu + 0.45f * n.noise2(wx / 6.0f - 2.0f, wz / 6.0f + salt);
            byte rock = tint < -0.55f ? GREY : (tint > 0.62f ? CREAM : RED);
            for (int y = ground; y <= topY; y++) {
                float t = (y - base) / (float) h;
                float head = 0.74f + 0.30f * smooth(0.10f, 0.9f, t) + 0.10f * chunk; // the head leans out over its foot
                if (uu > head || uu < -1.0f - 0.15f * chunk) continue;
                float half = w * (1.05f - 0.35f * Math.max(0.0f, t)) * (1.0f - 0.35f * uu * uu) + chunk * 1.6f;
                if (t > 0.12f && t < 0.42f) half -= 2.6f * smooth(-0.1f, 0.4f, n.noise2(wx / 8.0f + 50.0f, wz / 8.0f + salt)); // hollows under the flank
                if (t <= 0.16f) half += 1.6f; // a step of rubble at the foot
                if (Math.abs(v) >= half) continue;
                put(out, y - ground, rock);
            }
        }
    }

    /**
     * A rock without its loose pieces. The noises that cut clefts, hollows and overhangs can cut a piece right off, which a single column cannot see, so
     * the whole rock is looked at once when its cell is made ({@link #settle}).
     *
     * @param loose the blocks that hang in the air, see {@link #key}
     * @param columns the columns that hold such blocks (key at height 0)
     */
    record Settled(Rock rock, int base, IntOpenHashSet loose, IntOpenHashSet columns) implements Rock {
        @Override
        public int x() {
            return rock.x();
        }

        @Override
        public int z() {
            return rock.z();
        }

        @Override
        public int reach() {
            return rock.reach();
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            int dx = wx - x(), dz = wz - z();
            if (columns.isEmpty() || Math.abs(dx) > KEY_REACH || Math.abs(dz) > KEY_REACH || !columns.contains(key(dx, 0, dz))) {
                rock.column(n, wx, wz, ground, out);
                return;
            }
            byte[] own = new byte[out.length];
            rock.column(n, wx, wz, ground, own);
            boolean standing = true; // what rises from the ground without a gap (the apron may reach up to where a loose piece hung) stays
            for (int i = 0; i < own.length; i++) {
                int h = ground + i - base + FOOT;
                if (own[i] == AIR) standing = false;
                else if (standing || !(h > 0 && h < 256 && loose.contains(key(dx, h, dz)))) put(out, i, own[i]);
            }
        }
    }

    private static final int KEY_REACH = 511;

    private static int key(int dx, int h, int dz) {
        return (dx + 512) << 18 | (dz + 512) << 8 | h;
    }

    private static int base(Rock rock) {
        if (rock instanceof Mesa m) return m.base;
        if (rock instanceof Arch a) return a.base;
        if (rock instanceof Pillar p) return p.base;
        if (rock instanceof Outcrop o) return o.base;
        return ((Settled) rock).base;
    }

    /**
     * How far under a rock's base its blocks are followed down. Far enough that the sand apron, which lies on each column's own ground and not on the base,
     * stays below the base and is not taken for a support.
     */
    private static final int FOOT = 32;

    /** Finds the blocks of a rock that are not joined, face to face, to its foot. */
    static Rock settle(NoiseGenerator noise, Rock rock) {
        int r = rock.reach(), w = 2 * r + 1, floor = base(rock) - FOOT;
        byte[][] volume = new byte[w * w][];
        byte[] column = new byte[MAX_HEIGHT + FOOT];
        IntArrayList open = new IntArrayList();
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < w; z++) {
                Arrays.fill(column, AIR);
                rock.column(noise, rock.x() + x - r, rock.z() + z - r, floor, column);
                int top = column.length - 1;
                while (top >= 0 && column[top] == AIR) top--;
                if (top < 0) continue;
                volume[x * w + z] = Arrays.copyOf(column, top + 1);
                if (column[0] != AIR) {
                    volume[x * w + z][0] = AIR;
                    open.add((x * w + z) << 8);
                }
            }
        }
        while (!open.isEmpty()) {
            int at = open.popInt(), y = at & 255, c = at >>> 8, x = c / w, z = c % w;
            visit(volume, open, c, y - 1);
            visit(volume, open, c, y + 1);
            if (x > 0) visit(volume, open, c - w, y);
            if (x < w - 1) visit(volume, open, c + w, y);
            if (z > 0) visit(volume, open, c - 1, y);
            if (z < w - 1) visit(volume, open, c + 1, y);
        }
        IntOpenHashSet loose = new IntOpenHashSet(), columns = new IntOpenHashSet();
        for (int c = 0; c < volume.length; c++) {
            byte[] v = volume[c];
            if (v == null) continue;
            for (int y = 1; y < v.length; y++) {
                if (v[y] == AIR) continue;
                loose.add(key(c / w - r, y, c % w - r));
                columns.add(key(c / w - r, 0, c % w - r));
            }
        }
        return new Settled(rock, base(rock), loose, columns);
    }

    /** Takes a block out of the volume and queues it. */
    private static void visit(byte[][] volume, IntArrayList open, int c, int y) {
        byte[] v = volume[c];
        if (v == null || y < 0 || y >= v.length || v[y] == AIR) return;
        v[y] = AIR;
        open.add(c << 8 | y);
    }

    // ------------------------------------------------------------------------------------------------------------ where they stand

    private static final int MESA_CELL = 224, MID_CELL = 112, SMALL_CELL = 56;

    /** Tells whether a circle (centre and radius in blocks) would come near a village or another built place that levels its ground. */
    interface Built {
        boolean near(int x, int z, int radius);

        Built NONE = (x, z, radius) -> false;
    }

    private static final int VILLAGE_RADIUS = 72;

    /**
     * The places of the structures that shape their own ground (villages, outposts): their start positions are a function of the seed, so a rock can keep clear of
     * them in every chunk alike. Other structures are left out here, {@link NovigenSandSwept#populateLandmarks} spares their blocks.
     */
    static Built builtPlaces(ChunkGeneratorStructureState state) {
        if (state == null) return Built.NONE;
        List<RandomSpreadStructurePlacement> places = new ArrayList<>();
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread) || spread.spacing() < 20) continue;
            boolean shapes = set.value().structures().stream().map(e -> e.structure().value()).anyMatch(NovigenSandSweptRocks::shapesGround);
            if (shapes) places.add(spread);
        }
        long seed = state.getLevelSeed();
        return (x, z, radius) -> {
            int reach = radius + VILLAGE_RADIUS;
            for (RandomSpreadStructurePlacement spread : places) {
                int spacing = spread.spacing();
                int cx0 = Math.floorDiv((x - reach) >> 4, spacing), cx1 = Math.floorDiv((x + reach) >> 4, spacing);
                int cz0 = Math.floorDiv((z - reach) >> 4, spacing), cz1 = Math.floorDiv((z + reach) >> 4, spacing);
                for (int cx = cx0; cx <= cx1; cx++) {
                    for (int cz = cz0; cz <= cz1; cz++) {
                        ChunkPos at = spread.getPotentialStructureChunk(seed, cx * spacing, cz * spacing);
                        long dx = at.getMiddleBlockX() - x, dz = at.getMiddleBlockZ() - z;
                        if (dx * dx + dz * dz < (long) reach * reach && spread.isStructureChunk(state, at.x, at.z)) return true;
                    }
                }
            }
            return false;
        };
    }

    private static boolean shapesGround(Structure s) {
        return s.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && s.terrainAdaptation() != TerrainAdjustment.NONE
                && s.biomes().stream().anyMatch(NovigenSandSwept::is);
    }

    private static SplittableRandom random(long seed, int cx, int cz, long salt) {
        return new SplittableRandom(seed * 0x9E3779B97F4A7C15L + cx * 341873128712L + cz * 132897987541L + salt);
    }

    /** The mean ground under a circle, or {@code Integer.MIN_VALUE} where it is no place for a rock: out of the biome, at the water, or too steep. */
    private static int footing(NovigenBiomeSource biomes, int x, int z, float radius, int seaLevel, int spread) {
        if (!NovigenSandSwept.is(biomes.getBiomeAtBlock(x, z))) return Integer.MIN_VALUE;
        int g = NovigenColumns.rawHeight(biomes, x, z, seaLevel);
        int min = g, max = g, sum = g, out = 0;
        int points = radius > 30.0f ? 12 : 6;
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2.0 * i / points;
            float r = (i & 1) == 0 ? radius : radius * 0.6f;
            int px = x + (int) Math.round(Math.cos(a) * r), pz = z + (int) Math.round(Math.sin(a) * r);
            if (!NovigenSandSwept.is(biomes.getBiomeAtBlock(px, pz)) && ++out > points / 6) return Integer.MIN_VALUE;
            int h = NovigenColumns.rawHeight(biomes, px, pz, seaLevel);
            min = Math.min(min, h);
            max = Math.max(max, h);
            sum += h;
        }
        if (min < seaLevel + 2 || max - min > spread) return Integer.MIN_VALUE;
        return Math.round(sum / (float) (points + 1));
    }

    /** The great mesas, one in most cells: the biggest size that fits the place, with spires on the rim. */
    static List<Rock> mesasOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3E5AL);
        if (r.nextDouble() > 0.85) return List.of();
        int x = cx * MESA_CELL + 40 + r.nextInt(MESA_CELL - 80);
        int z = cz * MESA_CELL + 40 + r.nextInt(MESA_CELL - 80);
        float full = 46.0f + 34.0f * (float) r.nextDouble();
        float aspect = 0.55f + 0.32f * (float) r.nextDouble();
        float tall = 0.75f + 0.5f * (float) r.nextDouble();
        float ang = (float) (r.nextDouble() * Math.PI);
        float prow = r.nextDouble() < 0.7 ? 19.0f + 15.0f * (float) r.nextDouble() : 0.0f;
        float prowAng = (float) (ang + (r.nextBoolean() ? Math.PI : 0.0) + (r.nextDouble() - 0.5) * 0.7);
        float alcove = r.nextDouble() < 0.6 ? 9.0f + 5.0f * (float) r.nextDouble() : 0.0f;
        float alcoveAng = (float) (prowAng + Math.PI * (0.5 + r.nextDouble()));
        float salt = r.nextInt(4000) * 0.37f;
        int spires = 1 + r.nextInt(3);
        double[] roll = new double[9];
        for (int i = 0; i < roll.length; i++) roll[i] = r.nextDouble();
        for (float k : new float[] {1.0f, 0.72f, 0.5f}) {
            float a = full * k;
            int base = footing(biomes, x, z, a * 0.95f, seaLevel, 22);
            if (base == Integer.MIN_VALUE || built.near(x, z, (int) (a + 12))) continue;
            int h1 = Math.round((13.0f + a * 0.34f) * tall);
            int h2 = Math.round(6.0f + a * 0.14f);
            Mesa mesa = new Mesa(x, z, a, a * aspect, ang, base, h1, h2, prow * k, prowAng, alcove * Math.max(0.7f, k), alcoveAng, salt);
            List<Rock> out = new ArrayList<>(4);
            out.add(mesa);
            for (int i = 0; i < spires; i++) {
                double sa = prowAng + Math.PI * (0.55 + 0.9 * roll[i * 3]);
                float edge = (float) (mesa.a * mesa.b / Math.sqrt(Math.pow(mesa.b * Math.cos(sa - ang), 2) + Math.pow(mesa.a * Math.sin(sa - ang), 2))) * 0.80f;
                int sx = x + (int) Math.round(Math.cos(sa) * edge), sz = z + (int) Math.round(Math.sin(sa) * edge);
                out.add(new Pillar(sx, sz, 3.0f + 2.2f * (float) roll[i * 3 + 1], base + h1 - 2, 9 + (int) (roll[i * 3 + 2] * (6 + h1 * 0.45)), salt + 11.0f * (i + 1)));
            }
            return List.copyOf(out);
        }
        return List.of();
    }

    /** Buttes, arches and groups of spires. */
    static List<Rock> midOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3D1L);
        if (r.nextDouble() > 0.62) return List.of();
        int x = cx * MID_CELL + 12 + r.nextInt(MID_CELL - 24);
        int z = cz * MID_CELL + 12 + r.nextInt(MID_CELL - 24);
        double pick = r.nextDouble();
        float ang = (float) (r.nextDouble() * Math.PI), salt = r.nextInt(4000) * 0.37f;
        if (pick < 0.40) {
            float a = 13.0f + 13.0f * (float) r.nextDouble();
            int base = footing(biomes, x, z, a, seaLevel, 12);
            if (base == Integer.MIN_VALUE || built.near(x, z, (int) a + 8)) return List.of();
            int h = 11 + r.nextInt(13);
            return List.of(new Mesa(x, z, a, a * (0.6f + 0.35f * (float) r.nextDouble()), ang, base, h, a > 19.0f ? 5 : 0, r.nextBoolean() ? 6.0f : 0.0f,
                    (float) (r.nextDouble() * Math.PI * 2.0), 0.0f, 0.0f, salt));
        }
        if (pick < 0.62) {
            float len = 17.0f + 13.0f * (float) r.nextDouble();
            int base = footing(biomes, x, z, len, seaLevel, 9);
            if (base == Integer.MIN_VALUE || built.near(x, z, (int) len)) return List.of();
            return List.of(new Arch(x, z, ang, len, 3.8f + 2.2f * (float) r.nextDouble(), base, 14 + r.nextInt(12), (float) (r.nextDouble() - 0.5) * 0.5f, salt));
        }
        int base = footing(biomes, x, z, 14.0f, seaLevel, 9);
        if (base == Integer.MIN_VALUE || built.near(x, z, 16)) return List.of();
        List<Rock> out = new ArrayList<>();
        int count = 3 + r.nextInt(4);
        for (int i = 0; i < count; i++) {
            int px = x + r.nextInt(25) - 12, pz = z + r.nextInt(25) - 12;
            out.add(new Pillar(px, pz, 1.9f + 1.9f * (float) r.nextDouble(), NovigenColumns.rawHeight(biomes, px, pz, seaLevel), 8 + r.nextInt(18), salt + 17.0f * i));
        }
        return List.copyOf(out);
    }

    /** The low desert rocks, scattered over the sand, often with a small one beside a big one. */
    static List<Rock> smallOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x5C4AL);
        if (r.nextDouble() > 0.52) return List.of();
        int x = cx * SMALL_CELL + 8 + r.nextInt(SMALL_CELL - 16);
        int z = cz * SMALL_CELL + 8 + r.nextInt(SMALL_CELL - 16);
        float len = 6.0f + 9.0f * (float) r.nextDouble();
        int base = footing(biomes, x, z, len, seaLevel, 7);
        if (base == Integer.MIN_VALUE || built.near(x, z, (int) len)) return List.of();
        float ang = (float) (r.nextDouble() * Math.PI * 2.0), salt = r.nextInt(4000) * 0.37f;
        Rock big = new Outcrop(x, z, ang, len, len * (0.42f + 0.14f * (float) r.nextDouble()), base, Math.round(len * (0.55f + 0.35f * (float) r.nextDouble())) + 1, salt);
        if (r.nextDouble() > 0.6) return List.of(big);
        double a = r.nextDouble() * Math.PI * 2.0;
        int sx = x + (int) Math.round(Math.cos(a) * (len + 7.0)), sz = z + (int) Math.round(Math.sin(a) * (len + 7.0));
        return List.of(big, new Outcrop(sx, sz, ang + 0.6f, 3.6f, 2.4f, NovigenColumns.rawHeight(biomes, sx, sz, seaLevel), 3, salt + 5.0f));
    }

    private static final int MESA_REACH = 80 * 13 / 10 + 34 + 42;

    /** All rocks that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        collect(out, biomes, built, seed, chunk, seaLevel, 0, MESA_CELL, MESA_REACH);
        collect(out, biomes, built, seed, chunk, seaLevel, 1, MID_CELL, 76);
        collect(out, biomes, built, seed, chunk, seaLevel, 2, SMALL_CELL, 36);
        return out;
    }

    private static void collect(List<Rock> out, NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel, int kind, int cell, int reach) {
        int minX = chunk.getMinBlockX(), maxX = chunk.getMaxBlockX(), minZ = chunk.getMinBlockZ(), maxZ = chunk.getMaxBlockZ();
        for (int cx = Math.floorDiv(minX - reach, cell); cx <= Math.floorDiv(maxX + reach, cell); cx++) {
            for (int cz = Math.floorDiv(minZ - reach, cell); cz <= Math.floorDiv(maxZ + reach, cell); cz++) {
                for (Rock rock : biomes.sandSweptRocks(kind, cx, cz, (k, x, z) -> (switch (k) {
                    case 0 -> mesasOfCell(biomes, built, seed, x, z, seaLevel);
                    case 1 -> midOfCell(biomes, built, seed, x, z, seaLevel);
                    default -> smallOfCell(biomes, built, seed, x, z, seaLevel);
                }).stream().map(rock -> settle(biomes.getTerrainNoise(), rock)).toList())) {
                    int r = rock.reach();
                    if (rock.x() + r >= minX && rock.x() - r <= maxX && rock.z() + r >= minZ && rock.z() - r <= maxZ) out.add(rock);
                }
            }
        }
    }

    /** Makes the rocks of one grid cell (they are kept per cell, a mesa is asked for by some two hundred chunks). */
    interface CellMaker {
        List<Rock> make(int kind, int cx, int cz);
    }

    /**
     * What all rocks around it put into one column: {@code out[i]} is the block {@code i} above the ground block (0 is the ground block itself).
     *
     * @return the highest index that holds something, or -1 where the column is untouched
     */
    static int column(NoiseGenerator noise, List<Rock> near, int wx, int wz, int ground, byte[] out) {
        Arrays.fill(out, AIR);
        for (Rock rock : near) rock.column(noise, wx, wz, ground, out);
        for (int i = out.length - 1; i >= 0; i--) {
            if (out[i] != AIR) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------------------------------------------------ blocks

    private static final BlockState TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState(), GRANITE = Blocks.GRANITE.defaultBlockState(),
            PACKED_MUD = Blocks.PACKED_MUD.defaultBlockState(), ORANGE = Blocks.ORANGE_TERRACOTTA.defaultBlockState(), BROWN = Blocks.BROWN_TERRACOTTA.defaultBlockState(),
            SANDSTONE = Blocks.SANDSTONE.defaultBlockState(), SMOOTH_SANDSTONE = Blocks.SMOOTH_SANDSTONE.defaultBlockState(),
            ANDESITE = Blocks.ANDESITE.defaultBlockState(), PALE = Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState();

    /** The red rock: terracotta with upright patches of granite and a little packed mud and orange, no stripes. */
    static BlockState red(NoiseGenerator n, int x, int y, int z) {
        float a = n.noise2((x + z * 0.4f) / 6.0f, y / 13.0f + z * 0.02f) + 0.6f * n.noise2((z - x * 0.4f) / 6.0f + 51.0f, y / 13.0f - 9.0f);
        if (a > 0.42f) return GRANITE;
        if (a < -0.98f) return ORANGE;
        if (a < -0.66f) return PACKED_MUD;
        return TERRACOTTA;
    }

    static BlockState block(NoiseGenerator n, byte what, int x, int y, int z) {
        return switch (what) {
            case RED -> red(n, x, y, z);
            case DARK -> n.noise2((x + z) / 5.0f, y / 3.0f) > 0.3f ? GRANITE : BROWN;
            case CREAM -> n.noise2((x - z) / 6.0f + 9.0f, y / 4.0f) > 0.25f ? SANDSTONE : SMOOTH_SANDSTONE;
            case GREY -> n.noise2((x + z * 0.5f) / 3.0f, y / 3.0f) > 0.35f ? PALE : ANDESITE;
            default -> SMOOTH_SANDSTONE;
        };
    }
}
