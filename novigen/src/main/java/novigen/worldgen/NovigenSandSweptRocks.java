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
 * <li>{@link Mesa}: a mesa (or, small, a butte) with walls of hanging and standing shards, dark slits, sometimes a long prow and a hooked shoulder, thick
 * beds on top, and a foot of sand steps, red ledges, broken fins and fallen blocks, so the walls never start straight out of a flat.</li>
 * <li>{@link Arch}: a wall of rock with a window through it.</li>
 * <li>{@link Pillar}: a tapering spire of stacked beds, alone in groups or on a mesa's rim.</li>
 * <li>{@link Outcrop}: a low blocky rock with a leaning head, a hollow under its flank and a skirt of broken slabs.</li>
 * </ul>
 *
 * Everything is a pure function of the seed and the position: {@link #near} finds the rocks around a chunk from three coarse grids, {@link #column} says what one
 * column of them holds. So it does not matter which chunk is made first, and Noviux SeedGen builds the same rocks. No code or data of other mods.
 */
final class NovigenSandSweptRocks {

    private NovigenSandSweptRocks() {}

    // what a block of a column is (the painter turns it into a block)
    static final byte AIR = 0, RED = 1, DARK = 2, CREAM = 3, SAND = 4, TOP = 5, GREY = 6, RUSTY = 7, SPOTTED = 8, PALE_RED = 9, MUD = 10, BRIGHT = 11;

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

    // Janne's reference is built of shards: upright pieces a few blocks wide that hang from the rim and end in a point, or lean on the wall from below. They come from
    // jittered cells, so a shard is the same over its whole width and its edges are straight, where a fine noise only gave a striped curtain.

    private static float hash(int cx, int cz, float salt, int k) {
        int h = cx * 0x9E3779B1 ^ cz * 0x85EBCA6B ^ Float.floatToIntBits(salt) * 0xC2B2AE35 ^ k * 0x27D4EB2F;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 8) / (float) (1 << 24);
    }

    /** The jittered cell a column lies in: {@code d} from its middle, {@code gap} to the next cell's border, and what makes it differ from its neighbours. */
    private record Cell(int cx, int cz, float salt, float d, float gap) {
        static Cell at(int wx, int wz, float size, float salt) {
            float fx = wx / size, fz = wz / size;
            int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz), bx = 0, bz = 0;
            float best = 1.0e9f, next = 1.0e9f;
            for (int i = ix - 1; i <= ix + 1; i++) {
                for (int j = iz - 1; j <= iz + 1; j++) {
                    float dx = i + 0.15f + 0.7f * hash(i, j, salt, 1) - fx, dz = j + 0.15f + 0.7f * hash(i, j, salt, 2) - fz, d = dx * dx + dz * dz;
                    if (d < best) {
                        next = best;
                        best = d;
                        bx = i;
                        bz = j;
                    } else if (d < next) {
                        next = d;
                    }
                }
            }
            float d = (float) Math.sqrt(best);
            return new Cell(bx, bz, salt, d * size, ((float) Math.sqrt(next) - d) * size);
        }

        float roll(int k) {
            return hash(cx, cz, salt, 10 + k);
        }
    }

    /**
     * {@code a}, {@code b}: half axes along the angle {@code ang}; {@code base}: the ground it stands on; {@code h1}: height of the wall, {@code h2}: of the
     * beds on top (0: none); {@code prow}: how far the prow hangs out at the angle {@code prowAng} (0: none); {@code hook}: size of the shoulder at the angle
     * {@code hookAng}, a head that hangs over a hollow and a flight of steps (0: none).
     */
    record Mesa(int x, int z, float a, float b, float ang, int base, int h1, int h2, float prow, float prowAng, float hook, float hookAng, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(a * 1.3f + Math.max(prow, 0.0f) + 40.0f);
        }

        /** How far the outline lies from the middle at an angle, without its bays. */
        float edge(double at) {
            return (float) (a * b / Math.sqrt(Math.pow(b * Math.cos(at - ang), 2) + Math.pow(a * Math.sin(at - ang), 2)));
        }

        /** Blocks inside the outline (negative outside it), before the prow and the shards. */
        float inside(NoiseGenerator n, int wx, int wz) {
            float dx = wx - x, dz = wz - z;
            float wide = 0.20f * a; // the outline is no ellipse: it is warped in broad bays and points
            dx += n.noise2(wx / 47.0f + salt, wz / 47.0f - salt) * wide;
            dz += n.noise2(wx / 47.0f - salt, wz / 47.0f + 31.0f + salt) * wide;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float u = dx * ca + dz * sa, v = -dx * sa + dz * ca;
            float r = (float) Math.sqrt(u * u / (a * a) + v * v / (b * b));
            float d = (1.0f - r) * (a * 0.35f + b * 0.65f);
            float k = Math.min(1.0f, a / 40.0f) * (1.0f - smooth(3.0f, 15.0f, -d)); // well outside the outline the noise is gone, else it would raise islets of rock
            // great buttresses with gullies between them
            float cleft = 1.0f - Math.abs(n.noise2(wx / 34.0f - salt, wz / 34.0f + 19.0f));
            return d + (n.noise2(wx / 24.0f + 7.0f, wz / 24.0f - salt) * 6.0f - 11.0f * smooth(0.78f, 1.0f, cleft)) * k;
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dx = wx - x, dz = wz - z;
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            if (dist > reach()) return;
            float s = inside(n, wx, wz);
            float size = Math.min(1.0f, a / 40.0f); // a butte has smaller pieces
            float along = dx * (float) Math.cos(prowAng) + dz * (float) Math.sin(prowAng);
            float out1 = 0.0f; // the prow: the outline runs out to a point near the rim
            if (prow > 0.0f && dist > 1.0f) out1 = prow * smooth(0.74f, 1.0f, along / dist);
            Cell small = Cell.at(wx, wz, 3.0f + 1.4f * size, salt + 1.0f);

            apron(n, wx, wz, ground, s, size, small, out);
            if (hook > 0.0f) hook(n, dx, dz, ground, small, out);
            if (s + out1 < -9.0f) return;

            Cell big = Cell.at(wx, wz, 6.0f + 5.0f * size, salt + 2.0f);
            float table = h1 + n.noise2(wx / 38.0f + salt, wz / 38.0f + 13.0f) * 2.4f - 2.5f * out1 / Math.max(1.0f, prow) + 0.24f * Math.min(24.0f, Math.max(0.0f, s))
                    + (s < 5.0f ? 1.6f * small.roll(0) - 0.8f : 0.0f);
            int rim = base + Math.round(table);
            // a shard hangs from the rim down to a point, or stands on the ground and ends below the rim
            boolean bigHangs = big.roll(0) < 0.62f, smallHangs = small.roll(1) < 0.55f;
            float bigDeep = (2.5f + 4.5f * big.roll(1)) * size, smallDeep = (0.8f + 2.6f * small.roll(2)) * size;
            float bigEnd = bigHangs ? h1 * (0.02f + 0.55f * big.roll(2)) + big.d * 1.3f : h1 * (0.40f + 0.55f * big.roll(2)) - big.d * 1.5f;
            float smallEnd = smallHangs ? h1 * (0.10f + 0.75f * small.roll(3)) + small.d * 1.6f : h1 * (0.12f + 0.80f * small.roll(3)) - small.d * 1.4f;
            // dark slits run along the wall for a stretch and end; under the lowest the rock is a paler foot
            float where = n.noise2(wx / 21.0f + salt, wz / 21.0f + 77.0f), other = n.noise2(wx / 17.0f - salt, wz / 17.0f - 33.0f);
            int low = where > 0.05f ? Math.round(h1 * 0.20f) : -99, mid = other > 0.42f ? Math.round(h1 * 0.52f) : -99, high = other < -0.25f ? Math.round(table) - 5 : -99;
            float drip = small.roll(4) > 0.80f ? 3.0f + 7.0f * small.roll(5) - small.d * 2.4f : 0.0f;
            float under = out1 > 0.0f ? h1 * (0.88f + 0.14f * big.roll(3) + 0.08f * small.roll(6)) : 1.0f;
            byte body = small.roll(7) < 0.08f ? RUSTY : RED;
            int spotted = 1 + Math.round((1.0f + 6.0f * big.roll(4)) * size + 2.0f * small.roll(8));
            for (int y = ground; y <= rim; y++) {
                float yr = y - base, t = Math.max(0.0f, Math.min(1.0f, yr / h1));
                boolean inBig = bigHangs ? yr >= bigEnd : yr <= bigEnd, inSmall = smallHangs ? yr >= smallEnd : yr <= smallEnd;
                float off = 4.5f * size - (inBig ? bigDeep : 0.0f) - (inSmall ? smallDeep : 0.0f) - 3.5f * size * (1.0f - t) * (1.0f - t) - 1.2f * smooth(0.75f, 0.95f, t);
                int yi = y - base;
                boolean slit = h1 > 16 && (yi == low || yi == mid || yi == high);
                if (slit) off = Math.max(off + 3.0f, 2.5f);
                else if (yi < low) off -= 1.0f;
                if (out1 > 0.0f) {
                    float p = 1.0f - Math.max(0.0f, rim - y - 1 - (rim - y > 2 ? drip : 0.0f)) / under;
                    if (p > 0.0f) off -= out1 * p * (float) Math.sqrt(p);
                }
                if (s <= off) continue;
                byte what;
                int deep = rim - y;
                if (deep == 0) what = TOP;
                else if (deep == 1 && h1 > 14) what = CREAM;
                else if (slit) what = DARK;
                else if (yi < low) what = PALE_RED;
                else if (deep <= spotted || inBig && bigHangs && yr < bigEnd + 2.5f || !bigHangs && inBig && yr > bigEnd + big.d * 1.5f - 3.0f) what = SPOTTED;
                else if (!inBig && !inSmall && s < 9.0f) what = big.roll(5) < 0.5f ? DARK : RED; // the back wall of the gullies
                else what = body;
                put(out, y - ground, what);
            }
            if (s <= 0.0f) return;
            // red knobs on the open table
            Cell knob = Cell.at(wx, wz, 9.0f, salt + 5.0f);
            if (h1 > 20 && s > 2.0f && s < 16.0f && knob.roll(0) < 0.13f && knob.d < 1.6f + 1.6f * knob.roll(1)) {
                int top = rim + Math.round(2.0f + 3.5f * knob.roll(2) - knob.d + small.roll(9));
                for (int y = rim; y <= top; y++) put(out, y - ground, RED);
            }
            if (h2 > 0) beds(n, wx, wz, ground, s, along, rim, big, small, out);
        }

        /** The beds on top: two or three thick ones that climb toward the prow, a dark slit under each, sand on each, split by a few upright cracks. */
        private void beds(NoiseGenerator n, int wx, int wz, int ground, float s, float along, int rim, Cell big, Cell small, byte[] out) {
            float s2 = s - 8.0f - a * 0.13f + Math.max(-14.0f, Math.min(9.0f, along * 0.24f)) - n.noise2(wx / 25.0f + 40.0f, wz / 25.0f - salt) * 5.0f;
            if (s2 <= -1.0f) return;
            float climb = Math.max(-0.30f, Math.min(0.22f, along / a * 0.6f));
            boolean crack = big.gap < 0.9f && big.roll(6) < 0.45f;
            float shard = small.roll(2) * 1.7f + big.roll(1) * 1.3f;
            int y = rim + 1;
            for (int k = 0; k < 3; k++) {
                float share = k == 0 ? 0.50f : (k == 1 ? 0.32f : 0.26f);
                int thick = Math.max(3, Math.round(h2 * share * (1.0f + climb) + n.noise2(wx / 30.0f + k * 9.0f, wz / 30.0f + salt) * 1.1f));
                float back = k == 0 ? 1.6f : (k == 1 ? 3.4f + 4.0f * Math.max(0.0f, n.noise2(wx / 22.0f - salt, wz / 22.0f)) : 9.0f - along * 0.10f);
                float in = s2 - back + shard * (k == 0 ? 1.0f : 0.6f) - (crack ? 3.5f : 0.0f);
                if (in <= 0.0f) return;
                boolean lip = in > 1.8f;
                int end = y + thick - 1;
                for (; y <= end; y++) {
                    int i = y - (end - thick + 1);
                    if (i == 0) {
                        if (lip) put(out, y - ground, DARK);
                    } else {
                        put(out, y - ground, y == end ? TOP : (y == end - 1 || i == 1 && small.roll(7) < 0.4f ? SPOTTED : (small.roll(7) < 0.08f ? RUSTY : RED)));
                    }
                }
            }
        }

        /** The foot: fans of low sand steps, flat red ledges with a dark seam under their edge, broken fins that lean on the wall, and fallen blocks. */
        private void apron(NoiseGenerator n, int wx, int wz, int ground, float s, float size, Cell small, byte[] out) {
            float fan = smooth(-0.45f, 0.55f, n.noise2(wx / 36.0f + salt, wz / 36.0f - 71.0f));
            float high = h1 * (0.06f + 0.17f * fan), width = 5.0f + high * 2.5f;
            float q = Math.min(1.0f, 1.0f + (s + 1.0f + 1.5f * n.noise2(wx / 9.0f, wz / 9.0f + salt)) / width);
            int hill = q > 0.0f ? Math.round(high * (float) Math.pow(q, 1.25)) : 0;
            if (q > 0.0f) {
                Cell ledge = Cell.at(wx, wz, 11.0f + 7.0f * size, salt + 7.0f);
                int level = Math.round((3.0f + 4.0f * ledge.roll(1)) * (0.5f + 0.5f * size)) + base - ground;
                float half = (6.0f + 4.0f * ledge.roll(2)) * size + n.noise2(wx / 5.0f + salt, wz / 5.0f) * 1.2f;
                if (ledge.roll(0) < 0.45f && level > hill && level < hill + 9 && ledge.d < half && ledge.gap > 0.6f) {
                    boolean brink = ledge.d > half - 2.2f;
                    int slit = level - 3;
                    for (int i = 0; i <= level; i++) {
                        put(out, i, i == level ? (brink && small.roll(0) < 0.5f ? SPOTTED : SAND) : (i == level - 1 || i < slit && small.roll(1) < 0.4f ? SPOTTED : (i == slit ? DARK : RED)));
                    }
                } else if (hill > 0) {
                    for (int i = 0; i <= hill; i++) put(out, i, i == hill ? SAND : CREAM);
                } else {
                    put(out, 0, SAND);
                }
                Cell fin = Cell.at(wx, wz, 4.0f + 3.0f * size, salt + 9.0f);
                if (fin.roll(0) < 0.16f + 0.42f * q * (1.0f - 0.5f * fan)) {
                    int top = hill + Math.round((2.0f + (3.0f + h1 * 0.36f * fin.roll(1)) * q) * (0.6f + 0.4f * size) - fin.d * (1.2f + 1.3f * fin.roll(2)) + 2.5f * small.roll(3));
                    boolean stands = fin.d < 1.4f + 2.6f * size;
                    int cap = hill + Math.round((2.0f + (3.0f + h1 * 0.36f * fin.roll(1)) * q) * (0.6f + 0.4f * size)) - 1;
                    if (stands && top > hill) for (int i = 0; i <= top; i++) put(out, i, i >= cap && fin.roll(3) < 0.7f ? SPOTTED : (small.roll(7) < 0.08f ? RUSTY : RED));
                }
            } else if (s > -width - 16.0f) {
                boulder(wx, wz, salt, small, out);
            }
        }

        /** The shoulder: a head that hangs over a hollow, a saddle behind it, and a ridge of steps that climbs to it from the sand. */
        private void hook(NoiseGenerator n, float dx, float dz, int ground, Cell small, byte[] out) {
            float ca = (float) Math.cos(hookAng), sa = (float) Math.sin(hookAng);
            float u = dx * ca + dz * sa - edge(hookAng) * 0.98f, v = -dx * sa + dz * ca;
            float away = a * 0.72f;
            if (u < -hook * 1.4f || u > away + 6.0f || Math.abs(v) > hook * 1.9f) return;
            float bend = v + n.noise2(u / 14.0f + salt, 3.0f) * hook * 0.22f;
            int below = base - ground;
            // the ridge
            float up = 1.0f - (u + hook * 0.4f) / away, wide = hook * (0.80f + 0.30f * (1.0f - up));
            float side = Math.abs(bend) / wide;
            Cell block = Cell.at(Math.round(dx) + x, Math.round(dz) + z, 7.5f, salt + 21.0f);
            float ridge = h1 * 0.52f * Math.min(1.0f, up) * (1.0f - 0.70f * side * side) + 5.0f * block.roll(0) + 2.0f * small.roll(3) - 3.5f - block.d * 0.5f;
            if (side < 1.25f && ridge > 0.0f) {
                boolean step = block.roll(1) < 0.55f && side < 0.85f;
                if (step) ridge = (float) Math.floor(ridge / 3.0f) * 3.0f; // broad treads with sand
                int top = below + Math.round(ridge);
                for (int i = 0; i <= top; i++) put(out, i, i == top && step ? SAND : (i == top - 1 && step ? CREAM : (i >= top - 1 && block.roll(2) < 0.5f ? SPOTTED : (small.roll(7) < 0.08f ? RUSTY : RED))));
            }
            // the head
            float r = (float) Math.sqrt(Math.max(0.0f, u) * Math.max(0.0f, u) * 0.75f + bend * bend);
            float reach = hook * (0.72f + 0.20f * small.roll(2));
            if (r > reach) return;
            float brow = smooth(-hook * 0.2f, hook * 0.9f, u);
            int top = Math.round(h1 * 0.80f + (h1 * 0.38f) * brow - 2.5f * (r / reach) * (r / reach) + small.roll(5) * 1.5f);
            int from = Math.round(h1 * 0.58f + h1 * 0.10f * (1.0f - brow) + 2.6f * small.roll(6) + (r / reach) * (r / reach) * h1 * 0.09f);
            for (int yi = from; yi <= top; yi++) {
                put(out, yi + below, yi == top ? TOP : (yi == top - 1 ? CREAM : (yi <= from + 1 || yi > top - 2 - 3.0f * small.roll(8) ? SPOTTED : (small.roll(7) < 0.08f ? RUSTY : RED))));
            }
        }
    }

    /** Fallen blocks: small heaps of red cubes on the sand. */
    private static void boulder(int wx, int wz, float salt, Cell small, byte[] out) {
        Cell heap = Cell.at(wx, wz, 15.0f, salt + 13.0f);
        float r = 1.3f + 2.2f * heap.roll(1);
        if (heap.roll(0) > 0.30f || heap.d > r) return;
        int top = Math.round(1.0f + r * 0.9f - heap.d * 0.7f + 1.2f * hash(wx >> 1, wz >> 1, salt, 3) - 0.4f);
        for (int i = 0; i <= top; i++) put(out, i, i == top && heap.roll(2) < 0.7f ? SPOTTED : RED);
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
            Cell cell = Cell.at(wx, wz, 3.4f, salt);
            float rough = (cell.roll(0) - 0.5f) * 2.6f;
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
                boolean piece = cell.roll(1) < 0.5f ? t > 0.15f + 0.6f * cell.roll(2) : t < 0.2f + 0.7f * cell.roll(2); // shards, as on the mesas
                float half = w * (1.25f - 0.55f * smooth(0.0f, 0.55f, t) + 0.18f * smooth(0.72f, 0.95f, t)) + 0.5f * rough + (piece ? 1.6f : 0.0f);
                if (Math.abs(v) >= half) continue;
                float hu = (u - hole * len) / (len * 0.44f), hy = (y - base - h * 0.18f) / (h * 0.52f);
                float ragged = 0.24f * (cell.roll(3) - 0.5f);
                if (hu * hu + hy * hy + ragged < 1.0f && y > ground) continue;
                put(out, y - ground, y == topY ? TOP : (y == topY - 1 ? CREAM : (y > topY - 3 - 3.0f * cell.roll(4) ? SPOTTED : (cell.roll(7) < 0.08f ? RUSTY : RED))));
            }
        }
    }

    /** A stacked spire: beds of three to six blocks, each narrower than the one below and a little beside it, dark slits between them, sand on the wide steps. */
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
            Cell small = Cell.at(wx, wz, 2.6f, salt);
            if (d < r * 1.5f + 2.0f * small.roll(0) && ground >= base - 8) {
                int top = Math.round((r * 1.5f + 2.0f - d) * (0.5f + 0.7f * small.roll(1)));
                for (int i = 0; i <= top; i++) put(out, i, small.roll(2) < 0.6f ? RED : SAND);
            }
            int from = 0;
            for (int k = 0; from < h && k < 16; k++) {
                int thick = 3 + (int) (r * (0.4f + 1.1f * hash(k, 0, salt, 1)));
                int to = Math.min(h, from + thick);
                float t = from / (float) h;
                float width = r * (1.10f - 0.72f * t) * (0.84f + 0.32f * hash(k, 0, salt, 2)), rr = width + (small.roll(3) - 0.5f) * 1.2f;
                float above = r * (1.10f - 0.72f * to / h) * (0.84f + 0.32f * hash(k + 1, 0, salt, 2)); // of the next bed: only a real step carries sand
                float ox = (hash(k, 0, salt, 3) - 0.5f) * 1.3f * t, oz = (hash(k, 0, salt, 4) - 0.5f) * 1.3f * t;
                float dd = (float) Math.sqrt((dx - ox) * (dx - ox) + (dz - oz) * (dz - oz));
                boolean first = k == 0;
                for (int yi = first ? Math.min(0, ground - base) : from; yi < to; yi++) {
                    boolean slit = !first && yi == from;
                    if (dd >= Math.max(slit ? rr - 0.8f : rr, 0.75f)) continue;
                    put(out, base + yi - ground, slit ? DARK : (yi == to - 1 && (to == h || width > above + 1.1f) ? CREAM : (yi == to - 2 ? SPOTTED : (small.roll(7) < 0.08f ? RUSTY : RED))));
                }
                from = to;
            }
        }
    }

    /**
     * A desert rock (Janne's second reference): it climbs along {@code ang} in blocky steps to a head that leans out, with a hollow under its flank and a skirt of
     * broken slabs in front; grey at the tail, red in the middle, cream at the head, the colours in patches of a few blocks.
     */
    record Outcrop(int x, int z, float ang, float len, float w, int base, int h, float salt) implements Rock {
        @Override
        public int reach() {
            return (int) Math.ceil(len * 1.35f + 6.0f);
        }

        @Override
        public void column(NoiseGenerator n, int wx, int wz, int ground, byte[] out) {
            float dx = wx - x, dz = wz - z;
            if (dx * dx + dz * dz > (float) reach() * reach()) return;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            Cell cell = Cell.at(wx, wz, 2.7f, salt);
            float u = dx * ca + dz * sa, v = -dx * sa + dz * ca, uu = u / len, jag = cell.roll(0) - 0.5f;
            // the skirt: low flat pieces round the foot
            float round = (float) Math.sqrt(uu * uu * 0.80f + (v / (w * 1.75f)) * (v / (w * 1.75f)));
            int skirt = round < 1.12f + 0.3f * jag ? Math.round(h * 0.34f * (1.25f - round) * (0.4f + 1.3f * cell.roll(1)) + 0.4f) : -1;
            if (skirt == 0) skirt = -1; // no coloured tiles in the flat sand
            float tail = 0.36f + 0.64f * smooth(-0.95f, 0.62f, uu);
            float across = v / (w * (0.95f + 0.2f * jag));
            int top = Math.round(h * tail * (1.0f - 0.30f * across * across) + 1.8f * jag);
            float open = smooth(0.15f, 0.9f, 1.0f - Math.abs(uu - 0.10f) * 1.9f); // the hollow lies in the middle of one flank
            int below = base - ground, reachUp = Math.max(top, skirt < 0 ? -999 : skirt - below); // the skirt lies on each column's own ground
            for (int yi = 1 - below; yi <= reachUp; yi++) {
                float t = yi / (float) h;
                boolean rock = yi + below <= skirt;
                if (!rock && yi <= top && uu > -1.0f + 0.25f * jag && Math.abs(across) < 1.0f) {
                    float head = 0.60f + 0.42f * smooth(0.28f, 0.75f, t) + 0.12f * jag;
                    boolean hollow = v > w * (1.0f - 0.95f * open) && t < 0.46f + 0.10f * jag;
                    rock = uu < head && !hollow;
                }
                if (!rock) continue;
                float tint = uu + 0.55f * (hash(cell.cx, cell.cz, salt, 40 + Math.floorDiv(yi, 2)) - 0.5f);
                float pick = hash(cell.cx, cell.cz, salt, 60 + Math.floorDiv(yi + cell.cx, 3));
                byte what = tint < -0.60f ? (pick < 0.3f ? PALE_RED : GREY) : (tint > 0.52f ? CREAM : (pick < 0.42f ? SPOTTED : (pick < 0.58f ? BRIGHT : (pick < 0.72f ? PALE_RED : (pick < 0.90f ? RED : MUD)))));
                put(out, yi + below, what);
                if (yi + below == 1) put(out, 0, what);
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
        float prow = r.nextDouble() < 0.7 ? 28.0f + 18.0f * (float) r.nextDouble() : 0.0f;
        float prowAng = (float) (ang + (r.nextBoolean() ? Math.PI : 0.0) + (r.nextDouble() - 0.5) * 0.7);
        float hook = r.nextDouble() < 0.75 ? 0.24f + 0.09f * (float) r.nextDouble() : 0.0f; // of the half length
        float hookAng = (float) (prowAng + Math.PI * (0.8 + 0.4 * r.nextDouble()));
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
            Mesa mesa = new Mesa(x, z, a, a * aspect, ang, base, h1, h2, prow * k, prowAng, a > 30.0f ? hook * a : 0.0f, hookAng, salt);
            List<Rock> out = new ArrayList<>(4);
            out.add(mesa);
            // a tall spire on the open side of the table, small ones beside it
            double sa = hookAng + (roll[0] - 0.5) * 1.1;
            float at = mesa.edge(sa) * 0.62f, thick = 2.6f + 0.035f * a + 1.2f * (float) roll[1];
            int px = x + (int) Math.round(Math.cos(sa) * at), pz = z + (int) Math.round(Math.sin(sa) * at);
            out.add(new Pillar(px, pz, thick, base + h1 - 1, 8 + Math.round(h1 * (0.42f + 0.28f * (float) roll[2])), salt + 11.0f));
            for (int i = 1; i < spires; i++) {
                double turn = roll[i * 3] * Math.PI * 2.0, off = thick * 1.7 + 1.0;
                out.add(new Pillar(px + (int) Math.round(Math.cos(turn) * off), pz + (int) Math.round(Math.sin(turn) * off), thick * 0.62f, base + h1 - 1,
                        4 + Math.round(h1 * (0.12f + 0.18f * (float) roll[i * 3 + 2])), salt + 11.0f * (i + 1)));
            }
            return List.copyOf(out);
        }
        return List.of();
    }

    /** True where a great mesa stands: the smaller rocks keep clear of its walls and its foot, else they grow into one heap. */
    private static boolean underMesa(NovigenBiomeSource biomes, Built built, long seed, int x, int z, float radius, int seaLevel) {
        int far = 80 + 30 + (int) radius;
        for (int cx = Math.floorDiv(x - far, MESA_CELL); cx <= Math.floorDiv(x + far, MESA_CELL); cx++) {
            for (int cz = Math.floorDiv(z - far, MESA_CELL); cz <= Math.floorDiv(z + far, MESA_CELL); cz++) {
                for (Rock rock : rocksOfCell(biomes, built, seed, 0, cx, cz, seaLevel)) {
                    if (!(rock instanceof Settled s && s.rock instanceof Mesa m)) continue;
                    double dx = x - m.x, dz = z - m.z, at = Math.atan2(dz, dx);
                    double clear = m.edge(at) + 12.0 + radius + (m.hook > 0.0f && Math.cos(at - m.hookAng) > 0.85 ? m.a * 0.55 : 0.0) + (m.prow > 0.0f && Math.cos(at - m.prowAng) > 0.8 ? m.prow * 0.5 : 0.0);
                    if (dx * dx + dz * dz < clear * clear) return true;
                }
            }
        }
        return false;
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
            if (base == Integer.MIN_VALUE || built.near(x, z, (int) a + 8) || underMesa(biomes, built, seed, x, z, a, seaLevel)) return List.of();
            int h = 11 + r.nextInt(13);
            return List.of(new Mesa(x, z, a, a * (0.6f + 0.35f * (float) r.nextDouble()), ang, base, h, a > 19.0f ? 5 : 0, r.nextBoolean() ? 6.0f : 0.0f,
                    (float) (r.nextDouble() * Math.PI * 2.0), 0.0f, 0.0f, salt));
        }
        if (pick < 0.62) {
            float len = 17.0f + 13.0f * (float) r.nextDouble();
            int base = footing(biomes, x, z, len, seaLevel, 9);
            if (base == Integer.MIN_VALUE || built.near(x, z, (int) len) || underMesa(biomes, built, seed, x, z, len, seaLevel)) return List.of();
            return List.of(new Arch(x, z, ang, len, 3.8f + 2.2f * (float) r.nextDouble(), base, 14 + r.nextInt(12), (float) (r.nextDouble() - 0.5) * 0.5f, salt));
        }
        int base = footing(biomes, x, z, 14.0f, seaLevel, 9);
        if (base == Integer.MIN_VALUE || built.near(x, z, 16) || underMesa(biomes, built, seed, x, z, 12.0f, seaLevel)) return List.of();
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
        float len = 6.0f + 10.0f * (float) r.nextDouble();
        int base = footing(biomes, x, z, len, seaLevel, 7);
        if (base == Integer.MIN_VALUE || built.near(x, z, (int) len) || underMesa(biomes, built, seed, x, z, len, seaLevel)) return List.of();
        float ang = (float) (r.nextDouble() * Math.PI * 2.0), salt = r.nextInt(4000) * 0.37f;
        Rock big = new Outcrop(x, z, ang, len, len * (0.42f + 0.14f * (float) r.nextDouble()), base, Math.round(len * (0.55f + 0.35f * (float) r.nextDouble())) + 1, salt);
        if (r.nextDouble() > 0.6) return List.of(big);
        double a = r.nextDouble() * Math.PI * 2.0;
        int sx = x + (int) Math.round(Math.cos(a) * (len + 7.0)), sz = z + (int) Math.round(Math.sin(a) * (len + 7.0));
        return List.of(big, new Outcrop(sx, sz, ang + 0.6f, 3.6f, 2.4f, NovigenColumns.rawHeight(biomes, sx, sz, seaLevel), 3, salt + 5.0f));
    }

    private static final int MESA_REACH = 80 * 13 / 10 + 46 + 42;

    /** All rocks that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        collect(out, biomes, built, seed, chunk, seaLevel, 0, MESA_CELL, MESA_REACH);
        collect(out, biomes, built, seed, chunk, seaLevel, 1, MID_CELL, 76);
        collect(out, biomes, built, seed, chunk, seaLevel, 2, SMALL_CELL, 36);
        return out;
    }

    private static List<Rock> rocksOfCell(NovigenBiomeSource biomes, Built built, long seed, int kind, int cx, int cz, int seaLevel) {
        return biomes.sandSweptRocks(kind, cx, cz, (k, x, z) -> (switch (k) {
            case 0 -> mesasOfCell(biomes, built, seed, x, z, seaLevel);
            case 1 -> midOfCell(biomes, built, seed, x, z, seaLevel);
            default -> smallOfCell(biomes, built, seed, x, z, seaLevel);
        }).stream().map(rock -> settle(biomes.getTerrainNoise(), rock)).toList());
    }

    private static void collect(List<Rock> out, NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel, int kind, int cell, int reach) {
        int minX = chunk.getMinBlockX(), maxX = chunk.getMaxBlockX(), minZ = chunk.getMinBlockZ(), maxZ = chunk.getMaxBlockZ();
        for (int cx = Math.floorDiv(minX - reach, cell); cx <= Math.floorDiv(maxX + reach, cell); cx++) {
            for (int cz = Math.floorDiv(minZ - reach, cell); cz <= Math.floorDiv(maxZ + reach, cell); cz++) {
                for (Rock rock : rocksOfCell(biomes, built, seed, kind, cx, cz, seaLevel)) {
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
            case RED -> TERRACOTTA;
            case DARK -> BROWN;
            case RUSTY, MUD -> PACKED_MUD;
            case SPOTTED -> GRANITE;
            case PALE_RED -> PALE;
            case BRIGHT -> ORANGE;
            case CREAM -> n.noise2((x - z) / 6.0f + 9.0f, y / 4.0f) > 0.25f ? SANDSTONE : SMOOTH_SANDSTONE;
            case GREY -> n.noise2((x + z * 0.5f) / 3.0f, y / 3.0f) > 0.35f ? PALE : ANDESITE;
            default -> SMOOTH_SANDSTONE;
        };
    }
}
