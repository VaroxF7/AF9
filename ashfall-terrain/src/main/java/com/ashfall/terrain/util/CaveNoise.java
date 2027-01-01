package com.ashfall.terrain.util;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;

/**
 * The {@code NormalNoise} of 1.20.1: two stacks of Perlin octaves, the second a little finer than the first, added up in doubles. 26.4 builds the same octaves from the
 * same random but sums them as floats, which moves the wall of a cave by a block here and there; Terra's caves stay where they were.
 */
public final class CaveNoise {
    private static final double SECOND_SCALE = 1.0181268882175227;
    private static final double WRAP = 3.3554432E7;

    private final Octave[] first, second;
    private final double[] amplitudes;
    private final double scale, weight, factor;

    /** @param amplitudes one per octave from {@code firstOctave} up; an octave of amplitude 0 is left out */
    public CaveNoise(RandomSource random, int firstOctave, double... amplitudes) {
        this.amplitudes = amplitudes;
        this.first = octaves(random, firstOctave, amplitudes);
        this.second = octaves(random, firstOctave, amplitudes);
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        for (int i = 0; i < amplitudes.length; i++) {
            if (amplitudes[i] == 0.0) continue;
            lowest = Math.min(lowest, i);
            highest = Math.max(highest, i);
        }
        this.scale = Math.pow(2.0, firstOctave);
        this.weight = Math.pow(2.0, amplitudes.length - 1) / (Math.pow(2.0, amplitudes.length) - 1.0);
        this.factor = 0.16666666666666666 / (0.1 * (1.0 + 1.0 / (highest - lowest + 1)));
    }

    private static Octave[] octaves(RandomSource random, int firstOctave, double[] amplitudes) {
        PositionalRandomFactory at = random.forkPositional();
        Octave[] octaves = new Octave[amplitudes.length];
        for (int i = 0; i < octaves.length; i++) {
            if (amplitudes[i] != 0.0) octaves[i] = new Octave(at.fromHashOf("octave_" + (firstOctave + i)));
        }
        return octaves;
    }

    public double getValue(double x, double y, double z) {
        return (this.sum(this.first, x, y, z) + this.sum(this.second, x * SECOND_SCALE, y * SECOND_SCALE, z * SECOND_SCALE)) * this.factor;
    }

    private double sum(Octave[] octaves, double x, double y, double z) {
        double sum = 0.0, s = this.scale, w = this.weight;
        for (int i = 0; i < octaves.length; i++) {
            Octave octave = octaves[i];
            if (octave != null) sum += this.amplitudes[i] * octave.at(wrap(x * s), wrap(y * s), wrap(z * s)) * w;
            s *= 2.0;
            w /= 2.0;
        }
        return sum;
    }

    private static double wrap(double v) {
        return v - Math.floor(v / WRAP + 0.5) * WRAP;
    }

    /** one octave of Ken Perlin's improved noise */
    private static final class Octave {
        private final byte[] order = new byte[256];
        private final double ox, oy, oz;

        Octave(RandomSource random) {
            this.ox = random.nextDouble() * 256.0;
            this.oy = random.nextDouble() * 256.0;
            this.oz = random.nextDouble() * 256.0;
            for (int i = 0; i < 256; i++) this.order[i] = (byte) i;
            for (int i = 0; i < 256; i++) {
                int j = i + random.nextInt(256 - i);
                byte swap = this.order[i];
                this.order[i] = this.order[j];
                this.order[j] = swap;
            }
        }

        private int p(int i) {
            return this.order[i & 255] & 255;
        }

        double at(double x, double y, double z) {
            x += this.ox;
            y += this.oy;
            z += this.oz;
            double floorX = Math.floor(x), floorY = Math.floor(y), floorZ = Math.floor(z);
            int ix = (int) floorX, iy = (int) floorY, iz = (int) floorZ;
            double fx = x - floorX, fy = y - floorY, fz = z - floorZ;
            int a = this.p(ix), b = this.p(ix + 1);
            int aa = this.p(a + iy), ab = this.p(a + iy + 1), ba = this.p(b + iy), bb = this.p(b + iy + 1);
            double u = fade(fx), v = fade(fy), w = fade(fz);
            double low = lerp(v, lerp(u, gradient(this.p(aa + iz), fx, fy, fz), gradient(this.p(ba + iz), fx - 1.0, fy, fz)),
                    lerp(u, gradient(this.p(ab + iz), fx, fy - 1.0, fz), gradient(this.p(bb + iz), fx - 1.0, fy - 1.0, fz)));
            double high = lerp(v, lerp(u, gradient(this.p(aa + iz + 1), fx, fy, fz - 1.0), gradient(this.p(ba + iz + 1), fx - 1.0, fy, fz - 1.0)),
                    lerp(u, gradient(this.p(ab + iz + 1), fx, fy - 1.0, fz - 1.0), gradient(this.p(bb + iz + 1), fx - 1.0, fy - 1.0, fz - 1.0)));
            return lerp(w, low, high);
        }

        private static double fade(double t) {
            return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
        }

        private static double lerp(double t, double a, double b) {
            return a + t * (b - a);
        }

        private static double gradient(int hash, double x, double y, double z) {
            return switch (hash & 15) {
                case 0, 12 -> x + y;
                case 1, 14 -> -x + y;
                case 2 -> x - y;
                case 3 -> -x - y;
                case 4 -> x + z;
                case 5 -> -x + z;
                case 6 -> x - z;
                case 7 -> -x - z;
                case 8 -> y + z;
                case 9, 13 -> -y + z;
                case 10 -> y - z;
                default -> -y - z;
            };
        }
    }
}
