package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import novigen.util.NoiseGenerator;

/**
 * Draws the coast of an island of the open sea ({@link NovigenIslands}): a handful of round and tapered pieces for its {@link NovigenIslands.Outline}, bays and channels cut out of them,
 * spits and islets set beside them, everything bent by noise; and from that the map of true distances to the shore that beaches, cliffs, slopes and the sea floor are measured on.
 */
final class NovigenIslandShapes {


    /** The pieces, in radii of the island around its middle. */
    private static final class Pieces {
        /** land: two ends and the radius at each; a round one has both ends in one place */
        final List<float[]> land = new ArrayList<>();
        /** round bays: x, z, radius, and 1 when their shore is sand */
        final List<float[]> bays = new ArrayList<>();
        /** channels of water: two ends and half the width at each */
        final List<float[]> channels = new ArrayList<>();
        /** land that no bay cuts: islets */
        final List<float[]> islets = new ArrayList<>();
        /** low tongues of sand */
        final List<float[]> spits = new ArrayList<>();

        void round(double x, double z, double r) {
            arm(x, z, x, z, r, r);
        }

        void arm(double x0, double z0, double x1, double z1, double r0, double r1) {
            this.land.add(new float[] {(float) x0, (float) z0, (float) x1, (float) z1, (float) r0, (float) r1});
        }

        void bay(double x, double z, double r, boolean sand) {
            this.bays.add(new float[] {(float) x, (float) z, (float) r, sand ? 1.0f : 0.0f});
        }

        void channel(double x0, double z0, double x1, double z1, double w0, double w1) {
            this.channels.add(new float[] {(float) x0, (float) z0, (float) x1, (float) z1, (float) w0, (float) w1});
        }

        void islet(double x, double z, double r) {
            this.islets.add(new float[] {(float) x, (float) z, (float) x, (float) z, (float) r, (float) r});
        }

        /** A bent tongue of sand from a place outward, thinner to its end. */
        void spit(SplittableRandom r, double x, double z, double a, double length, double wide) {
            double bend = (r.nextDouble() - 0.5) * 1.5;
            for (int i = 0; i < 4; i++) {
                double x1 = x + Math.cos(a) * length / 4.0, z1 = z + Math.sin(a) * length / 4.0, w0 = wide * (1.0 - i * 0.2), w1 = wide * (0.8 - i * 0.2);
                this.spits.add(new float[] {(float) x, (float) z, (float) x1, (float) z1, (float) w0, (float) Math.max(w1, 0.006)});
                x = x1;
                z = z1;
                a += bend / 4.0;
            }
        }
    }

    private NovigenIslandShapes() {}

    static NovigenIslands.Shape draw(NovigenIslands.Site s, NoiseGenerator n) {
        SplittableRandom r = new SplittableRandom(s.hash ^ 0x5EA5L);
        Pieces p = pieces(s, r);
        NovigenIslands.Shape m = new NovigenIslands.Shape();
        m.step = NovigenIslands.step(s.radius);
        int half = (int) Math.ceil(s.reach / m.step) + 1, size = 2 * half + 1;
        m.size = size;
        m.x0 = s.x - half * m.step;
        m.z0 = s.z - half * m.step;
        m.soft = new byte[size * size];
        float[] f = new float[size * size];
        float radius = s.radius, own = s.own, limit = NovigenIslands.EXTENT * radius;
        // the pieces are bent by three waves; a small island keeps the finer ones only as far as it has room for them
        float big = 0.13f * radius, mid = 0.055f * radius + Math.min(12.0f, 0.05f * radius), fine = Math.min(15.0f, 0.06f * radius);
        float bigWave = radius * 0.85f + 20.0f, midWave = 30.0f + 0.26f * radius, fineWave = 27.0f + 0.03f * radius;
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                float wx = m.x0 + i * m.step, wz = m.z0 + j * m.step, dx = wx - s.x, dz = wz - s.z, far = (float) Math.sqrt(dx * dx + dz * dz);
                int at = j * size + i;
                if (far > limit + 24.0f) {
                    f[at] = limit - far;
                    continue;
                }
                float u = (dx + n.noise2(wx / bigWave + own, wz / bigWave) * big + n.noise2(wx / midWave, wz / midWave + own) * mid + n.noise2(wx / fineWave + 3.0f, wz / fineWave) * fine) / radius;
                float v = (dz + n.noise2(wx / bigWave - own, wz / bigWave + 40.0f) * big + n.noise2(wx / midWave + 70.0f, wz / midWave - own) * mid + n.noise2(wx / fineWave, wz / fineWave - 50.0f) * fine) / radius;
                float land = -9.0f;
                for (float[] c : p.land) land = max(land, tapered(c, u, v), 0.07f);
                // rough all along: small coves and points
                land += (n.noise2(wx / 64.0f + 11.0f, wz / 64.0f - own) * (4.0f + 0.022f * radius) * Math.min(1.0f, radius / 200.0f) + (1.0f - 2.0f * Math.abs(n.noise2(wx / 41.0f - own, wz / 41.0f))) * 4.0f * Math.min(1.0f, radius / 150.0f)) / radius;
                float sand = 0.0f;
                for (float[] c : p.bays) {
                    float out = (float) Math.sqrt((u - c[0]) * (u - c[0]) + (v - c[1]) * (v - c[1])) - c[2];
                    land = NovigenTerrain.smin(land, out, 0.05f);
                    if (c[3] > 0.0f) sand = Math.max(sand, 1.0f - NovigenTerrain.smooth(0.02f, 0.05f + 0.35f * c[2], Math.abs(out)));
                }
                for (float[] c : p.islets) land = max(land, tapered(c, u, v), 0.02f);
                for (float[] c : p.channels) land = NovigenTerrain.smin(land, -tapered(c, u, v), 0.02f);
                for (float[] c : p.spits) {
                    float tongue = tapered(c, u, v);
                    if (tongue > land - 0.03f) sand = Math.max(sand, NovigenTerrain.smooth(-0.05f, 0.0f, tongue));
                    land = max(land, tongue, 0.015f);
                }
                f[at] = Math.min(land * radius, limit - far);
                m.soft[at] = (byte) Math.round(sand * NovigenIslands.SOFT);
            }
        }
        float[] shore = distances(f, size, m.step);
        m.shore = packed(shore);
        m.broad = packed(blurred(shore, size, Math.max(2, Math.round(Math.min(36.0f, radius * 0.05f) / m.step))));
        streams(s, m, r);
        return m;
    }

    // ------------------------------------------------------------------ the pieces of each outline

    private static double in(SplittableRandom r, double low, double high) {
        return low + (high - low) * r.nextDouble();
    }

    private static Pieces pieces(NovigenIslands.Site s, SplittableRandom r) {
        Pieces p = new Pieces();
        double turn = r.nextDouble() * Math.PI * 2.0, whole = Math.PI * 2.0;
        boolean great = s.radius > 200.0f;
        switch (s.outline) {
            case CRAB -> {
                // a body with arms all round, uneven ones, and between two of them a great round bay of sand
                p.round(in(r, -0.08, 0.08), in(r, -0.08, 0.08), in(r, 0.42, 0.54));
                int arms = 4 + r.nextInt(4);
                for (int i = 0; i < arms; i++) {
                    double a = turn + whole * (i + in(r, -0.28, 0.28)) / arms, far = in(r, 0.76, 1.16), bend = a + in(r, -0.35, 0.35);
                    double kx = Math.cos(a) * far * 0.6, kz = Math.sin(a) * far * 0.6;
                    p.arm(Math.cos(a) * 0.2, Math.sin(a) * 0.2, kx, kz, 0.32, in(r, 0.14, 0.24));
                    p.arm(kx, kz, kx + Math.cos(bend) * far * 0.4, kz + Math.sin(bend) * far * 0.4, in(r, 0.14, 0.22), in(r, 0.05, 0.15));
                }
                double b = turn + whole * (0.5 + r.nextInt(arms)) / arms, far = in(r, 0.62, 0.80);
                p.bay(Math.cos(b) * far, Math.sin(b) * far, in(r, 0.24, 0.36), true);
                if (great && r.nextDouble() < 0.7) p.islet(Math.cos(b) * far + in(r, -0.08, 0.08), Math.sin(b) * far + in(r, -0.08, 0.08), in(r, 0.02, 0.045));
                coves(p, r, 3 + r.nextInt(4), 0.58, 0.95, 0.07, 0.17);
                if (r.nextDouble() < 0.5) strait(p, r, b + Math.PI * in(r, 0.7, 1.3), 0.62, 0.035, 0.07);
                islets(p, r, great ? 4 + r.nextInt(5) : 1 + r.nextInt(3), 0.95, 1.25, 0.03, 0.12);
            }
            case LONG -> {
                // a long body, a little bent, tongues of sand at both ends, and now and then a smaller sister beside it
                double bend = in(r, -0.5, 0.5), x = 0.0, z = 0.0, wide = in(r, 0.27, 0.42), a = turn;
                p.round(0.0, 0.0, wide);
                double[][] ends = new double[2][];
                for (int side = 0; side < 2; side++) {
                    double b = a + side * Math.PI, w = wide;
                    x = 0.0;
                    z = 0.0;
                    for (int i = 0; i < 2; i++) {
                        double length = in(r, 0.24, 0.36), next = w * in(r, 0.72, 1.06);
                        double x1 = x + Math.cos(b) * length, z1 = z + Math.sin(b) * length;
                        p.arm(x, z, x1, z1, w, next);
                        x = x1;
                        z = z1;
                        w = next;
                        b += side == 0 ? bend * 0.6 : -bend * 0.6;
                    }
                    ends[side] = new double[] {x, z, b, w};
                }
                for (double[] end : ends) {
                    if (r.nextDouble() < 0.2) continue;
                    double b = end[2] + in(r, -0.4, 0.4), from = end[3] * 0.85, length = in(r, 0.28, 0.5);
                    p.spit(r, end[0] + Math.cos(b) * from, end[1] + Math.sin(b) * from, b, length, in(r, 0.045, 0.08));
                    // the tongue ties an islet to the island
                    if (r.nextDouble() < 0.45) p.islet(end[0] + Math.cos(b) * (from + length * 0.95), end[1] + Math.sin(b) * (from + length * 0.95), in(r, 0.05, 0.11));
                }
                if (r.nextDouble() < 0.55) {
                    double b = turn + Math.PI / 2.0 * (r.nextBoolean() ? 1 : -1) + in(r, -0.5, 0.5), far = in(r, 0.86, 1.02), w = in(r, 0.13, 0.22);
                    double cx = Math.cos(b) * far, cz = Math.sin(b) * far, c = turn + in(r, -0.6, 0.6);
                    p.arm(cx - Math.cos(c) * 0.16, cz - Math.sin(c) * 0.16, cx + Math.cos(c) * 0.16, cz + Math.sin(c) * 0.16, w, w * in(r, 0.6, 1.0));
                }
                coves(p, r, 1 + r.nextInt(3), 0.42, 0.62, 0.08, 0.15);
                islets(p, r, 1 + r.nextInt(3), 0.9, 1.25, 0.03, 0.08);
            }
            case HORSESHOE -> {
                // a ring round a lagoon, open to the sea on one side or two
                double a = turn, away = in(r, 0.04, 0.24), lagoon = in(r, 0.27, 0.42);
                double lx = Math.cos(a) * away, lz = Math.sin(a) * away;
                p.round(-lx * 0.4, -lz * 0.4, in(r, 0.70, 0.84));
                p.round(-Math.cos(a + in(r, -0.6, 0.6)) * 0.42, -Math.sin(a) * 0.42, in(r, 0.42, 0.52));
                p.bay(lx, lz, lagoon, r.nextDouble() < 0.55);
                p.bay(lx + Math.cos(a + 1.2) * lagoon * 0.7, lz + Math.sin(a + 1.2) * lagoon * 0.7, lagoon * in(r, 0.45, 0.7), false);
                double mouth = in(r, 0.05, 0.15), b = a + in(r, -0.3, 0.3);
                p.channel(lx, lz, lx + Math.cos(b) * 1.5, lz + Math.sin(b) * 1.5, mouth, mouth * in(r, 1.2, 3.0));
                if (r.nextDouble() < 0.4) {
                    double c = a + Math.PI * in(r, 0.45, 1.55);
                    p.channel(lx, lz, lx + Math.cos(c) * 1.5, lz + Math.sin(c) * 1.5, 0.03, in(r, 0.03, 0.08));
                }
                if (r.nextDouble() < 0.6) p.islet(lx + in(r, -0.1, 0.1), lz + in(r, -0.1, 0.1), in(r, 0.03, 0.09));
                coves(p, r, 2 + r.nextInt(4), 0.75, 0.95, 0.07, 0.15);
                islets(p, r, 2 + r.nextInt(4), 0.92, 1.2, 0.02, 0.08);
            }
            case SPRAWL -> {
                // blobs grown one from another
                double[][] at = new double[5 + r.nextInt(5)][];
                at[0] = new double[] {0.0, 0.0, in(r, 0.34, 0.46)};
                for (int i = 1; i < at.length; i++) {
                    double[] from = at[r.nextInt(i)];
                    double a = r.nextDouble() * whole, w = in(r, 0.17, 0.38), far = (from[2] + w) * in(r, 0.55, 0.82);
                    double x = from[0] + Math.cos(a) * far, z = from[1] + Math.sin(a) * far, out = Math.hypot(x, z) + w;
                    if (out > 1.12) {
                        x *= (1.12 - w) / Math.hypot(x, z);
                        z *= (1.12 - w) / Math.hypot(x, z);
                    }
                    at[i] = new double[] {x, z, w};
                    p.arm(from[0], from[1], x, z, Math.min(from[2], w) * 0.8, w * 0.9);
                }
                for (double[] b : at) p.round(b[0], b[1], b[2]);
                coves(p, r, 2 + r.nextInt(4), 0.55, 0.95, 0.09, 0.22);
                if (r.nextDouble() < 0.5) strait(p, r, turn, in(r, 0.3, 0.6), 0.03, 0.06);
                spits(p, r, at, 1 + r.nextInt(3));
                islets(p, r, 2 + r.nextInt(5), 0.95, 1.25, 0.02, 0.10);
            }
            case HEADLAND -> {
                // a full body and long pointed capes
                double a = turn, w = in(r, 0.46, 0.58);
                p.arm(-Math.cos(a) * 0.18, -Math.sin(a) * 0.18, Math.cos(a) * 0.2, Math.sin(a) * 0.2, w, w * in(r, 0.75, 1.0));
                int capes = 3 + r.nextInt(4);
                for (int i = 0; i < capes; i++) {
                    double b = turn + whole * (i + in(r, -0.35, 0.35)) / capes, far = in(r, 0.74, 1.24), bend = b + in(r, -0.5, 0.5);
                    double kx = Math.cos(b) * far * 0.62, kz = Math.sin(b) * far * 0.62, wide = in(r, 0.08, 0.17);
                    p.arm(Math.cos(b) * 0.25, Math.sin(b) * 0.25, kx, kz, in(r, 0.24, 0.32), wide);
                    p.arm(kx, kz, kx + Math.cos(bend) * far * 0.38, kz + Math.sin(bend) * far * 0.38, wide, 0.012);
                    if (r.nextDouble() < 0.4) p.islet(kx + Math.cos(bend) * far * 0.46, kz + Math.sin(bend) * far * 0.46, in(r, 0.02, 0.05));
                }
                coves(p, r, 2 + r.nextInt(3), 0.62, 0.85, 0.08, 0.2);
                islets(p, r, 1 + r.nextInt(4), 0.95, 1.25, 0.02, 0.06);
            }
            case CRESCENT -> {
                // an arc round shallow water
                double span = in(r, 2.6, 4.9), ring = in(r, 0.58, 0.78), wide = in(r, 0.17, 0.30);
                int parts = 9;
                double x = 0.0, z = 0.0, w = 0.0;
                for (int i = 0; i <= parts; i++) {
                    double t = i / (double) parts, a = turn + span * (t - 0.5), far = ring * (1.0 + 0.16 * Math.sin(t * 7.0 + turn * 3.0));
                    double x1 = Math.cos(a) * far, z1 = Math.sin(a) * far, w1 = Math.max(0.035, wide * Math.pow(Math.sin(Math.PI * (0.06 + 0.88 * t)), 0.8) * in(r, 0.7, 1.35));
                    if (i > 0) p.arm(x, z, x1, z1, w, w1);
                    x = x1;
                    z = z1;
                    w = w1;
                }
                p.bay(Math.cos(turn) * 0.06, Math.sin(turn) * 0.06, ring * in(r, 0.46, 0.62), true);
                if (r.nextDouble() < 0.7) p.islet(in(r, -0.15, 0.15), in(r, -0.15, 0.15), in(r, 0.04, 0.12));
                if (r.nextDouble() < 0.6) strait(p, r, turn + span * in(r, -0.3, 0.3), 0.3, 0.03, 0.06);
                islets(p, r, 2 + r.nextInt(4), 0.85, 1.2, 0.02, 0.07);
            }
            case GROUP -> {
                // islands of their own close together, some tied by sand
                int count = 4 + r.nextInt(5);
                double[][] at = new double[count][];
                int have = 0;
                for (int tries = 0; tries < 90 && have < count; tries++) {
                    double w = have == 0 ? in(r, 0.30, 0.42) : in(r, 0.09, 0.27), a = r.nextDouble() * whole, far = have == 0 ? in(r, 0.0, 0.35) : Math.sqrt(r.nextDouble()) * (1.12 - w);
                    double x = Math.cos(a) * far, z = Math.sin(a) * far;
                    boolean free = true;
                    for (int i = 0; i < have; i++) free &= Math.hypot(at[i][0] - x, at[i][1] - z) > at[i][2] + w + 0.09;
                    if (!free) continue;
                    double b = r.nextDouble() * Math.PI, off = w * in(r, 0.0, 0.5);
                    p.arm(x - Math.cos(b) * off, z - Math.sin(b) * off, x + Math.cos(b) * off, z + Math.sin(b) * off, w * 0.85, w * in(r, 0.5, 0.85));
                    if (have > 0 && r.nextDouble() < 0.35) {
                        double[] to = at[r.nextInt(have)];
                        p.spits.add(new float[] {(float) x, (float) z, (float) to[0], (float) to[1], 0.03f, 0.03f});
                    }
                    at[have++] = new double[] {x, z, w};
                }
                coves(p, r, 3 + r.nextInt(3), 0.2, 0.9, 0.07, 0.15);
                islets(p, r, 3 + r.nextInt(6), 0.4, 1.25, 0.02, 0.06);
            }
        }
        return p;
    }

    /** Small bays bitten out of the coast. */
    private static void coves(Pieces p, SplittableRandom r, int count, double near, double far, double least, double most) {
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2.0, at = in(r, near, far);
            p.bay(Math.cos(a) * at, Math.sin(a) * at, in(r, least, most), r.nextDouble() < 0.6);
        }
    }

    /** A narrow water right through one side of the island. */
    private static void strait(Pieces p, SplittableRandom r, double a, double far, double narrow, double wide) {
        double x = Math.cos(a) * far, z = Math.sin(a) * far, b = a + Math.PI / 2.0 + in(r, -0.35, 0.35), bend = in(r, -0.5, 0.5);
        p.channel(x, z, x + Math.cos(b + bend) * 1.3, z + Math.sin(b + bend) * 1.3, in(r, narrow, wide), wide);
        p.channel(x, z, x - Math.cos(b) * 1.3, z - Math.sin(b) * 1.3, in(r, narrow, wide), wide);
    }

    private static void islets(Pieces p, SplittableRandom r, int count, double near, double far, double least, double most) {
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2.0, at = in(r, near, far), w = least + (most - least) * r.nextDouble() * r.nextDouble();
            p.islet(Math.cos(a) * at, Math.sin(a) * at, w);
            if (w > 0.05 && r.nextDouble() < 0.4) p.spit(r, Math.cos(a) * at, Math.sin(a) * at, r.nextDouble() * 6.3, in(r, 0.12, 0.25), 0.03);
        }
    }

    private static void spits(Pieces p, SplittableRandom r, double[][] blobs, int count) {
        for (int i = 0; i < count; i++) {
            double[] b = blobs[r.nextInt(blobs.length)];
            double a = Math.atan2(b[1], b[0]) + in(r, -0.8, 0.8);
            p.spit(r, b[0] + Math.cos(a) * b[2] * 0.8, b[1] + Math.sin(a) * b[2] * 0.8, a + in(r, -0.6, 0.6), in(r, 0.25, 0.45), in(r, 0.04, 0.07));
        }
    }

    /** How deep a place lies in a piece, in radii of the island; negative outside. */
    private static float tapered(float[] c, float u, float v) {
        float dx = c[2] - c[0], dz = c[3] - c[1], length = dx * dx + dz * dz;
        float t = length < 1.0e-6f ? 0.0f : Math.max(0.0f, Math.min(1.0f, ((u - c[0]) * dx + (v - c[1]) * dz) / length));
        float ox = u - c[0] - dx * t, oz = v - c[1] - dz * t;
        return c[4] + (c[5] - c[4]) * t - (float) Math.sqrt(ox * ox + oz * oz);
    }

    private static float max(float a, float b, float round) {
        return -NovigenTerrain.smin(-a, -b, round);
    }

    // ------------------------------------------------------------------ distances

    /**
     * The distance in blocks of every point to the line where {@code f} is 0, with the sign of {@code f}. The line is found between the points, and each point is handed the nearest
     * place on it by its neighbours, in two sweeps there and back; so the lines of equal distance are smooth, and one block is one block everywhere.
     */
    static float[] distances(float[] f, int size, int step) {
        float[] px = new float[size * size], pz = new float[size * size], best = new float[size * size];
        java.util.Arrays.fill(best, Float.MAX_VALUE);
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                int at = j * size + i;
                if (i + 1 < size && f[at] > 0.0f != f[at + 1] > 0.0f) {
                    float x = i + f[at] / (f[at] - f[at + 1]);
                    offer(px, pz, best, at, i, j, x, j);
                    offer(px, pz, best, at + 1, i + 1, j, x, j);
                }
                if (j + 1 < size && f[at] > 0.0f != f[at + size] > 0.0f) {
                    float z = j + f[at] / (f[at] - f[at + size]);
                    offer(px, pz, best, at, i, j, i, z);
                    offer(px, pz, best, at + size, i, j + 1, i, z);
                }
            }
        }
        // the shore runs straight through a cell from one crossing to the other: its corners are measured to that line, not to its two ends
        float[] cx = new float[4], cz = new float[4];
        for (int j = 0; j + 1 < size; j++) {
            for (int i = 0; i + 1 < size; i++) {
                int at = j * size + i, n = 0;
                float a = f[at], b = f[at + 1], c = f[at + size], e = f[at + size + 1];
                if (a > 0.0f != b > 0.0f) { cx[n] = i + a / (a - b); cz[n++] = j; }
                if (c > 0.0f != e > 0.0f) { cx[n] = i + c / (c - e); cz[n++] = j + 1; }
                if (a > 0.0f != c > 0.0f) { cx[n] = i; cz[n++] = j + a / (a - c); }
                if (b > 0.0f != e > 0.0f) { cx[n] = i + 1; cz[n++] = j + b / (b - e); }
                if (n != 2) continue;
                float dx = cx[1] - cx[0], dz = cz[1] - cz[0], length = dx * dx + dz * dz;
                if (length < 1.0e-6f) continue;
                for (int k = 0; k < 4; k++) {
                    int x = i + (k & 1), z = j + (k >> 1);
                    float t = Math.max(0.0f, Math.min(1.0f, ((x - cx[0]) * dx + (z - cz[0]) * dz) / length));
                    offer(px, pz, best, z * size + x, x, z, cx[0] + dx * t, cz[0] + dz * t);
                }
            }
        }
        for (int sweep = 0; sweep < 2; sweep++) {
            for (int j = 0; j < size; j++) {
                for (int i = 0; i < size; i++) {
                    take(px, pz, best, size, i, j, -1, 0);
                    take(px, pz, best, size, i, j, 0, -1);
                    take(px, pz, best, size, i, j, -1, -1);
                    take(px, pz, best, size, i, j, 1, -1);
                }
                for (int i = size - 1; i >= 0; i--) take(px, pz, best, size, i, j, 1, 0);
            }
            for (int j = size - 1; j >= 0; j--) {
                for (int i = size - 1; i >= 0; i--) {
                    take(px, pz, best, size, i, j, 1, 0);
                    take(px, pz, best, size, i, j, 0, 1);
                    take(px, pz, best, size, i, j, 1, 1);
                    take(px, pz, best, size, i, j, -1, 1);
                }
                for (int i = 0; i < size; i++) take(px, pz, best, size, i, j, -1, 0);
            }
        }
        for (int at = 0; at < best.length; at++) {
            float d = best[at] == Float.MAX_VALUE ? 9999.0f : (float) Math.sqrt(best[at]) * step;
            best[at] = f[at] > 0.0f ? d : -d;
        }
        return best;
    }

    private static void offer(float[] px, float[] pz, float[] best, int at, int i, int j, float x, float z) {
        float d = (x - i) * (x - i) + (z - j) * (z - j);
        if (d < best[at]) {
            best[at] = d;
            px[at] = x;
            pz[at] = z;
        }
    }

    private static void take(float[] px, float[] pz, float[] best, int size, int i, int j, int di, int dj) {
        int a = i + di, b = j + dj;
        if (a < 0 || b < 0 || a >= size || b >= size) return;
        int from = b * size + a;
        if (best[from] != Float.MAX_VALUE) offer(px, pz, best, j * size + i, i, j, px[from], pz[from]);
    }

    /** Two box blurs one after the other. */
    private static float[] blurred(float[] f, int size, int r) {
        float[] a = f.clone(), b = new float[a.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int axis = 0; axis < 2; axis++) {
                int step = axis == 0 ? 1 : size, line = axis == 0 ? size : 1;
                for (int l = 0; l < size; l++) {
                    double sum = 0.0;
                    int start = l * line;
                    for (int k = -r; k <= r; k++) sum += a[start + Math.max(0, k) * step];
                    for (int k = 0; k < size; k++) {
                        b[start + k * step] = (float) (sum / (2 * r + 1));
                        sum += a[start + Math.min(size - 1, k + r + 1) * step] - a[start + Math.max(0, k - r) * step];
                    }
                }
                float[] t = a;
                a = b;
                b = t;
            }
        }
        return a;
    }

    // ------------------------------------------------------------------ streams

    /** Streams from the heart of a greater island to its coast: a main one, on wide islands another that joins it. Braided over sand between dunes. */
    private static void streams(NovigenIslands.Site s, NovigenIslands.Shape m, SplittableRandom r) {
        if (s.radius < 170.0f || r.nextDouble() > (s.radius > 330.0f ? 0.85 : 0.55)) return;
        // the spring: one of the deepest places inland
        int size = m.size, spring = -1;
        float deep = 0.0f;
        for (int k = 0; k < 400; k++) {
            int at = r.nextInt(size) * size + r.nextInt(size);
            if (m.broad[at] / NovigenIslands.FINE > deep) {
                deep = m.broad[at] / NovigenIslands.FINE;
                spring = at;
            }
        }
        if (deep < 60.0f) return;
        float sx = m.x0 + spring % size * m.step, sz = m.z0 + spring / size * m.step;
        m.braided = s.reliefs[0] == NovigenIslands.Relief.MESAS;
        float[][] main = null;
        for (int t = 0; t < 24; t++) {
            float[][] way = way(s, m, r, sx, sz, r.nextDouble() * Math.PI * 2.0, 2.4f, m.braided ? 7.0f : 3.6f + s.radius / 130.0f);
            if (way != null && (main == null || way.length > main.length)) main = way;
            if (main != null && t > 9) break;
        }
        if (main == null) return;
        m.streams.add(main);
        m.tarn = new float[] {sx, sz, 7.0f + 9.0f * (float) r.nextDouble()};
        // each piece of the stream reaches as far as its valley; beyond that the distance does not matter
        float[] near = new float[size * size];
        java.util.Arrays.fill(near, 500.0f * 500.0f);
        for (int k = 0; k + 1 < main.length; k++) {
            float ax = main[k][0], az = main[k][1], bx = main[k + 1][0] - ax, bz = main[k + 1][1] - az, length = Math.max(1.0f, bx * bx + bz * bz);
            int i0 = Math.max(0, (int) ((Math.min(ax, ax + bx) - VALLEY - m.x0) / m.step)), i1 = Math.min(size - 1, (int) ((Math.max(ax, ax + bx) + VALLEY - m.x0) / m.step));
            int j0 = Math.max(0, (int) ((Math.min(az, az + bz) - VALLEY - m.z0) / m.step)), j1 = Math.min(size - 1, (int) ((Math.max(az, az + bz) + VALLEY - m.z0) / m.step));
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    float x = m.x0 + i * m.step, z = m.z0 + j * m.step, t = Math.max(0.0f, Math.min(1.0f, ((x - ax) * bx + (z - az) * bz) / length));
                    float ox = x - ax - bx * t, oz = z - az - bz * t, d = ox * ox + oz * oz;
                    if (d < near[j * size + i]) near[j * size + i] = d;
                }
            }
        }
        for (int at = 0; at < near.length; at++) near[at] = (float) Math.sqrt(near[at]);
        m.stream = packed(near);
    }

    /** Farther from a stream nothing of its valley is left ({@link NovigenIslands}). */
    private static final float VALLEY = 420.0f;

    /** Distances in sixteenths of a block: half the memory. */
    private static short[] packed(float[] f) {
        short[] out = new short[f.length];
        for (int at = 0; at < f.length; at++) out[at] = (short) Math.round(Math.max(-2047.0f, Math.min(2047.0f, f[at])) * NovigenIslands.FINE);
        return out;
    }

    /** A winding way from a place to the coast and a little out to sea, or null when it leaves the land before. */
    private static float[][] way(NovigenIslands.Site s, NovigenIslands.Shape m, SplittableRandom r, float x, float z, double a, float thin, float thick) {
        List<float[]> out = new ArrayList<>();
        double turn = 0.0, step = 11.0, x1 = x, z1 = z, swing = 0.0, bend = in(r, -0.02, 0.02), phase = r.nextDouble() * 6.3;
        for (int i = 0; i < 220; i++) {
            float shore = at(m, x1, z1);
            out.add(new float[] {(float) x1, (float) z1, 0.0f});
            if (shore < -26.0f) break;
            // loops of uneven length and width along a course that bends as a whole
            phase += in(r, 0.18, 0.62);
            swing = swing * 0.75 + Math.sin(phase) * in(r, 0.1, 0.42);
            a += bend;
            double b = a + swing * Math.min(1.0, i / 4.0) + turn;
            turn = turn * 0.9 + in(r, -0.14, 0.14);
            x1 += Math.cos(b) * step;
            z1 += Math.sin(b) * step;
        }
        if (out.size() < 9 || at(m, x1, z1) > 0.0f) return null;
        // once at sea it does not come ashore again, and it has to have come a good way
        int wet = 0;
        while (wet < out.size() && at(m, out.get(wet)[0], out.get(wet)[1]) > 0.0f) wet++;
        if (wet * step < s.radius * 0.45) return null;
        for (int i = 0; i < out.size(); i++) out.get(i)[2] = thin + (thick - thin) * Math.min(1.0f, i / (float) wet);
        return out.toArray(new float[0][]);
    }

    private static float at(NovigenIslands.Shape m, double x, double z) {
        int i = (int) Math.round((x - m.x0) / m.step), j = (int) Math.round((z - m.z0) / m.step);
        return i < 0 || j < 0 || i >= m.size || j >= m.size ? -999.0f : m.shore[j * m.size + i] / NovigenIslands.FINE;
    }
}
