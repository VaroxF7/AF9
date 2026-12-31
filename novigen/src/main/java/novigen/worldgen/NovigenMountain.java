package novigen.worldgen;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;

import novigen.worldgen.NovigenRockChisel.Lobe;

/**
 * The red castle rock, carved anew at every place it stands ({@link NovigenRockChisel}): no two are alike. What Janne likes about it is held by rules, everything else is drawn:
 * <ul>
 * <li>it grows out of a broad foot: two to four storeys, each inside the one below it, so nothing heavy ever stands on something thin;</li>
 * <li>steep walls of upright buttresses with dark gaps, a terrace of sand steps on every storey;</li>
 * <li>tall shoulders lean on the walls, lower ones and stacked towers stand round it, stacked beds crown it;</li>
 * <li>slopes of sand, ledges, fins and fallen blocks round its foot.</li>
 * </ul>
 * Drawn are its form ({@link Form}), its size (34 to 80 blocks high, without the crown), the number, heights and places of the storeys, and all that stands on it and round it.
 *
 * <p>The number says all about it: it is carved when the first chunk needs it, kept while there is memory, and comes out the same if it has to be carved again.</p>
 */
record NovigenMountain(long number, int half) implements NovigenRockSource {

    /** No mountain reaches farther. */
    static final int MOST_HALF = 74;
    /** None is higher over its ground. */
    static final int MOST_HIGH = 101;

    private static final ConcurrentHashMap<Long, SoftReference<NovigenPrefab>> CARVED = new ConcurrentHashMap<>();

    /** The mountain of a drawn number. */
    static NovigenMountain of(long number) {
        return new NovigenMountain(number, new Plan(new SplittableRandom(number)).half);
    }

    @Override
    public int reach() {
        return half + 1;
    }

    @Override
    public NovigenPrefab get() {
        SoftReference<NovigenPrefab> kept = CARVED.get(number);
        NovigenPrefab made = kept == null ? null : kept.get();
        if (made != null) return made;
        // carved once, the other chunks wait for it: the carving asks for nothing that could wait for them
        NovigenPrefab[] out = new NovigenPrefab[1];
        CARVED.compute(number, (n, there) -> {
            out[0] = there == null ? null : there.get();
            if (out[0] != null) return there;
            out[0] = carve();
            return new SoftReference<>(out[0]);
        });
        if (CARVED.size() > 400) CARVED.values().removeIf(rock -> rock.get() == null);
        return out[0];
    }

    /** What it is like from afar. */
    private enum Form {
        /** one steep summit */
        KEEP,
        /** long and narrow, its storeys one behind the other */
        RIDGE,
        /** a cleft between two summits of different height */
        TWINS,
        /** broad and lower, with wide terraces */
        TERRACES
    }

    /** What is drawn before the carving: the outline of the foot, which says how much room the mountain needs. */
    private static final class Plan {
        final SplittableRandom r;
        final Form form;
        final double a, b, turn;
        final int half;

        Plan(SplittableRandom r) {
            this.r = r;
            form = Form.values()[r.nextInt(Form.values().length)];
            double size = 0.6 + 0.4 * (r.nextDouble() + r.nextDouble()) * 0.5;
            a = (form == Form.KEEP ? 40.0 : 43.0) * size;
            b = a * (form == Form.RIDGE ? 0.42 + 0.14 * r.nextDouble() : 0.66 + 0.32 * r.nextDouble());
            turn = r.nextDouble() * 360.0;
            half = Math.min(MOST_HALF, (int) Math.ceil(a + 31.0));
        }
    }

    /** One storey: its plan and the height of its table. */
    private record Storey(float[] plan, float[] top, double high) {}

    NovigenPrefab carve() {
        Plan foot = new Plan(new SplittableRandom(number));
        SplittableRandom r = foot.r;
        Form form = foot.form;
        double share = (foot.a - 24.0) / 19.0; // 0 to 1: how big it is
        double tall = switch (form) {
            case KEEP -> 46.0 + 22.0 * share + 12.0 * r.nextDouble();
            case RIDGE, TWINS -> 42.0 + 24.0 * share + 12.0 * r.nextDouble();
            case TERRACES -> 34.0 + 16.0 * share + 10.0 * r.nextDouble();
        };
        int storeys = form == Form.TERRACES ? 3 + r.nextInt(2) : 2 + r.nextInt(2);
        NovigenRockChisel k = new NovigenRockChisel(2 * half, Math.min((int) tall + 34, MOST_HIGH), r);

        // the storeys: every one inside the one below, its middle moved to a side
        List<Storey> rock = new ArrayList<>();
        double low = tall * k.between(0.22, form == Form.TERRACES ? 0.34 : 0.45), a = foot.a, b = foot.b, x = 0.0, z = 0.0, turn = foot.turn, high = low;
        boolean split = form == Form.TWINS;
        double cleft = StrictMath.toRadians(turn + k.between(-25.0, 25.0)), cx = StrictMath.cos(cleft), cz = StrictMath.sin(cleft), gap = k.between(1.5, 3.5), aside = k.between(-0.25, 0.25) * a, drop = k.between(0.15, 0.5);
        float[] bend = k.noise(20);
        for (int s = 0; s < storeys; s++) {
            Lobe[] lobes = new Lobe[2 + r.nextInt(2)];
            lobes[0] = new Lobe(x, z, a, b, turn);
            for (int i = 1; i < lobes.length; i++) { // bays and corners
                double way = r.nextDouble() * Math.PI * 2.0, far = k.between(0.35, 0.6);
                lobes[i] = new Lobe(x + StrictMath.cos(way) * a * far, z + StrictMath.sin(way) * b * far, a * k.between(0.4, 0.62), b * k.between(0.45, 0.7), r.nextDouble() * 180.0);
            }
            float[] plan = k.plan(3.5, 16, lobes), rough = k.noise(9), top = k.noise(20);
            double leanX = k.between(-0.09, 0.09), leanZ = k.between(-0.09, 0.09);
            for (int c = 0; c < plan.length; c++) {
                double px = c / k.size - k.size * 0.5 + 0.5, pz = c % k.size - k.size * 0.5 + 0.5;
                plan[c] += 2.6f * rough[c] - 0.5f;
                if (split && s > 0) plan[c] = (float) Math.min(plan[c], Math.abs(px * cx + pz * cz - aside - 4.0 * bend[c]) - gap);
                if (s > 0) plan[c] = Math.min(plan[c], rock.get(s - 1).plan[c] - 2.5f);
                double one = split && s > 0 && px * cx + pz * cz < aside ? -drop * (high - low) : 0.0; // one summit stays lower
                top[c] = (float) Math.round(high + one + 1.5 * top[c] + leanX * px + leanZ * pz);
            }
            rock.add(new Storey(plan, top, high));
            double shrink = form == Form.KEEP && s == 0 ? k.between(0.56, 0.7) : k.between(0.62, 0.82), way = r.nextDouble() * Math.PI * 2.0, move = k.between(0.2, 0.95) * (1.0 - shrink);
            if (form == Form.RIDGE) way = StrictMath.toRadians(turn) + (r.nextBoolean() ? Math.PI : 0.0); // along it
            x += StrictMath.cos(way) * a * move;
            z += StrictMath.sin(way) * (form == Form.RIDGE ? a : b) * move;
            a *= shrink;
            b *= form == Form.RIDGE ? k.between(0.8, 0.95) : split ? k.between(0.8, 0.95) : shrink * k.between(0.9, 1.1);
            if (form != Form.RIDGE) turn += k.between(-30.0, 30.0);
            if (s + 1 < storeys) high += (tall - high) * (s + 2 == storeys ? 1.0 : k.between(0.4, 0.75));
        }
        double bulge = k.between(0.3, 0.7);
        for (Storey s : rock) k.body(s.plan, s.top, 1.2, t -> 1.0 - 5.0 * (1.0 - t) * (1.0 - t) - 1.5 * t + 2.6 * StrictMath.exp(-(t - bulge) * (t - bulge) / 0.02));

        // shoulders: tall ones against the upper walls, lower ones round the foot
        for (int s = 1; s < storeys; s++) shoulders(k, rock.get(s).plan, r.nextInt(4), rock.get(s - 1).high + 5.0, rock.get(s).high - 3.0, 0.11 * foot.a + 1.5);
        shoulders(k, rock.get(0).plan, 2 + r.nextInt(5), low * 0.45, low * 1.25, 0.13 * foot.a + 2.0);

        for (int s = 0; s < storeys; s++) {
            int from = s == 0 ? 1 : (int) rock.get(s - 1).high - 2;
            k.dress(from, (int) rock.get(s).high, 1.0, rock.get(s).plan, -9.0f, s + 1 < storeys ? 12.0f : 999.0f);
            k.slits(3 + r.nextInt(4), 10, 32, from + 3, (int) rock.get(s).high - 4);
        }
        k.flute(0.48);
        k.bear(5.0f);
        k.settle(3);

        // sand on every terrace
        int[] tops = k.tops();
        for (int s = 0; s < storeys; s++) {
            boolean[] table = new boolean[tops.length];
            for (int c = 0; c < tops.length; c++) table[c] = rock.get(s).plan[c] > -9.0f && tops[c] > 6 && Math.abs(tops[c] - rock.get(s).top[c]) <= 4.0f;
            k.cover(k.patches(k.opened(table), 24), 2, 1.7, 14, 0.18, s + 1 < storeys ? 2.0 : 2.6);
        }
        // small tables of the shoulders between the storeys
        boolean[] rest = new boolean[tops.length];
        for (int c = 0; c < tops.length; c++) {
            rest[c] = tops[c] > 6;
            for (Storey s : rock) if (Math.abs(tops[c] - s.top[c]) <= 4.0f) rest[c] = false;
        }
        k.cover(k.patches(k.opened(rest), 16), 2, 0.8, 9, 0.0, 0.8);

        // the crown: stacked beds on the summit, sometimes on the lower table too
        Storey summit = rock.get(storeys - 1);
        crown(k, summit, 1 + r.nextInt(tall > 66.0 ? 2 : 3));
        k.onTable = true;
        List<Integer> rim = new ArrayList<>();
        for (Storey s : rock) {
            for (int c = 0; c < tops.length; c++) if (s.plan[c] > 3.0f && s.plan[c] < 7.0f && Math.abs(tops[c] - s.top[c]) <= 4.0f) rim.add(c);
        }
        for (int i = r.nextInt(3) + (int) (foot.a / 12.0); i > 0 && !rim.isEmpty(); i--) {
            int c = rim.get(r.nextInt(rim.size()));
            k.fin(c / k.size - half + 0.5, c % k.size - half + 0.5, k.between(1.6, 3.0), k.between(3.0, 9.0));
        }
        k.onTable = false;

        // stacked towers on the lowest terrace and at the foot
        List<Integer> places = new ArrayList<>();
        for (int c = 0; c < tops.length; c++) {
            float in = rock.get(0).plan[c], up = rock.get(1).plan[c];
            if (in > 4.0f && up < -3.0f || in < -2.0f && in > -8.0f) places.add(c);
        }
        for (int i = 1 + r.nextInt(5); i > 0 && !places.isEmpty(); i--) {
            int c = places.get(r.nextInt(places.size()));
            double wide = k.between(3.0, 5.6);
            k.stack(c / k.size - half + 0.5, c % k.size - half + 0.5, wide, Math.min(wide * k.between(3.2, 5.8), tall * 0.5));
        }
        double wide = 0.65 + 0.4 * share;
        k.foot(rock.get(0).plan, low * 1.3, 4 + r.nextInt(5), 3 + r.nextInt(4), (int) (52 * wide), (int) (12 * wide), wide);
        return k.finish("mountain " + Long.toHexString(number), Math.min(tall, 60.0));
    }

    /** Pillars that lean on a wall, each with a table of its own height. */
    private static void shoulders(NovigenRockChisel k, float[] plan, int count, double least, double most, double wide) {
        List<Integer> wall = new ArrayList<>();
        for (int c = 0; c < plan.length; c++) if (plan[c] > -2.0f && plan[c] < 2.0f) wall.add(c);
        for (int i = 0; i < count && !wall.isEmpty() && most > least; i++) {
            int c = wall.get(k.r.nextInt(wall.size()));
            double x = c / k.size - k.size * 0.5 + 0.5, z = c % k.size - k.size * 0.5 + 0.5, high = k.between(least, most);
            float[] own = k.plan(1.8, 9, new Lobe(x, z, wide * k.between(0.8, 1.5), wide * k.between(0.7, 1.0), k.r.nextDouble() * 180.0)), top = k.noise(8);
            for (int q = 0; q < top.length; q++) top[q] = (float) Math.round(high + 0.9 * top[q]);
            k.body(own, top, 1.0, t -> 0.5 - 3.5 * (1.0 - t) * (1.0 - t) - t);
        }
    }

    private static void crown(NovigenRockChisel k, Storey table, int beds) {
        float[] plan = table.plan.clone();
        float most = 0.0f;
        for (float d : plan) most = Math.max(most, d);
        float in = Math.max(3.0f, most * 0.4f);
        for (int c = 0; c < plan.length; c++) plan[c] -= in;
        int[] thick = new int[beds];
        double[] back = new double[beds];
        for (int i = 0; i < beds; i++) {
            thick[i] = 4 + k.r.nextInt(i == 0 ? 6 : 4);
            back[i] = i == 0 ? 0.0 : back[i - 1] + k.between(1.5, 4.0);
        }
        k.beds(plan, (int) table.high + 3, thick, back, 0.2, k.between(-0.07, 0.07), k.between(-0.07, 0.07));
    }
}
