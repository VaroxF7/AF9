package com.dtteam.dynamictrees.deserialization.math.noise;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;

import java.util.Collections;
import java.util.List;

/**
 * The octaves of simplex noise the game had as {@code PerlinSimplexNoise} up to 1.21, which 26.x no longer ships. The forests of Dynamic Trees are drawn with it, so
 * the numbers must stay the ones the old class gave: its octaves, the way it seeds the ones above zero, and doubles.
 */
public class PerlinSimplexNoiseModel implements NoiseModel {

	private final Layer[] layers;
	private final double highestFreqValueFactor;
	private final double highestFreqInputFactor;

	public PerlinSimplexNoiseModel(RandomSource random, List<Integer> octaves) {
		if (octaves.isEmpty()) {
			throw new IllegalArgumentException("Need some octaves!");
		}
		int last = Collections.max(octaves);
		int count = last - Collections.min(octaves) + 1;

		Layer base = new Layer(random);
		this.layers = new Layer[count];
		if (last >= 0 && last < count && octaves.contains(0)) {
			this.layers[last] = base;
		}
		for (int i = last + 1; i < count; i++) {
			if (i >= 0 && octaves.contains(last - i)) {
				this.layers[i] = new Layer(random);
			} else {
				random.consumeCount(262);
			}
		}
		if (last > 0) {
			long seed = (long) (base.at(base.xo, base.yo, base.zo) * 9.223372E18F);
			RandomSource above = new WorldgenRandom(new LegacyRandomSource(seed));
			for (int i = last - 1; i >= 0; i--) {
				if (i < count && octaves.contains(last - i)) {
					this.layers[i] = new Layer(above);
				} else {
					above.consumeCount(262);
				}
			}
		}
		this.highestFreqInputFactor = Math.pow(2.0, last);
		this.highestFreqValueFactor = 1.0 / (Math.pow(2.0, count) - 1.0);
	}

	@Override
	public double sample(double x, double y, double z) {
		double sum = 0.0;
		double freq = this.highestFreqInputFactor;
		double amp = this.highestFreqValueFactor;
		for (Layer layer : this.layers) {
			if (layer != null) {
				sum += layer.at(x * freq, z * freq) * amp;
			}
			freq /= 2.0;
			amp *= 2.0;
		}
		return sum;
	}

	private static final class Layer {
		private static final int[][] GRADIENT = {
				{1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1}, {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}
		};
		private static final double SQRT_3 = Math.sqrt(3.0);
		private static final double F2 = 0.5 * (SQRT_3 - 1.0);
		private static final double G2 = (3.0 - SQRT_3) / 6.0;

		private final int[] p = new int[256];
		final double xo;
		final double yo;
		final double zo;

		Layer(RandomSource random) {
			this.xo = random.nextDouble() * 256.0;
			this.yo = random.nextDouble() * 256.0;
			this.zo = random.nextDouble() * 256.0;
			for (int i = 0; i < 256; i++) {
				this.p[i] = i;
			}
			for (int i = 0; i < 256; i++) {
				int j = random.nextInt(256 - i);
				int swap = this.p[i];
				this.p[i] = this.p[j + i];
				this.p[j + i] = swap;
			}
		}

		private int p(int i) {
			return this.p[i & 0xFF];
		}

		private static double corner(int gradient, double x, double y, double z, double reach) {
			double t = reach - x * x - y * y - z * z;
			if (t < 0.0) {
				return 0.0;
			}
			int[] g = GRADIENT[gradient];
			t *= t;
			return t * t * (g[0] * x + g[1] * y + g[2] * z);
		}

		double at(double x, double y) {
			double s = (x + y) * F2;
			int i = Mth.floor(x + s);
			int j = Mth.floor(y + s);
			double t = (i + j) * G2;
			double x0 = x - (i - t);
			double y0 = y - (j - t);
			int i1 = x0 > y0 ? 1 : 0;
			int j1 = 1 - i1;
			double x1 = x0 - i1 + G2;
			double y1 = y0 - j1 + G2;
			double x2 = x0 - 1.0 + 2.0 * G2;
			double y2 = y0 - 1.0 + 2.0 * G2;
			int ii = i & 0xFF;
			int jj = j & 0xFF;
			double n0 = corner(p(ii + p(jj)) % 12, x0, y0, 0.0, 0.5);
			double n1 = corner(p(ii + i1 + p(jj + j1)) % 12, x1, y1, 0.0, 0.5);
			double n2 = corner(p(ii + 1 + p(jj + 1)) % 12, x2, y2, 0.0, 0.5);
			return 70.0 * (n0 + n1 + n2);
		}

		double at(double x, double y, double z) {
			double s = (x + y + z) * 0.3333333333333333;
			int i = Mth.floor(x + s);
			int j = Mth.floor(y + s);
			int k = Mth.floor(z + s);
			double t = (i + j + k) * 0.16666666666666666;
			double x0 = x - (i - t);
			double y0 = y - (j - t);
			double z0 = z - (k - t);
			int i1, j1, k1, i2, j2, k2;
			if (x0 >= y0) {
				if (y0 >= z0) {
					i1 = 1; j1 = 0; k1 = 0; i2 = 1; j2 = 1; k2 = 0;
				} else if (x0 >= z0) {
					i1 = 1; j1 = 0; k1 = 0; i2 = 1; j2 = 0; k2 = 1;
				} else {
					i1 = 0; j1 = 0; k1 = 1; i2 = 1; j2 = 0; k2 = 1;
				}
			} else if (y0 < z0) {
				i1 = 0; j1 = 0; k1 = 1; i2 = 0; j2 = 1; k2 = 1;
			} else if (x0 < z0) {
				i1 = 0; j1 = 1; k1 = 0; i2 = 0; j2 = 1; k2 = 1;
			} else {
				i1 = 0; j1 = 1; k1 = 0; i2 = 1; j2 = 1; k2 = 0;
			}
			double x1 = x0 - i1 + 0.16666666666666666;
			double y1 = y0 - j1 + 0.16666666666666666;
			double z1 = z0 - k1 + 0.16666666666666666;
			double x2 = x0 - i2 + 0.3333333333333333;
			double y2 = y0 - j2 + 0.3333333333333333;
			double z2 = z0 - k2 + 0.3333333333333333;
			double x3 = x0 - 1.0 + 0.5;
			double y3 = y0 - 1.0 + 0.5;
			double z3 = z0 - 1.0 + 0.5;
			int ii = i & 0xFF;
			int jj = j & 0xFF;
			int kk = k & 0xFF;
			double n0 = corner(p(ii + p(jj + p(kk))) % 12, x0, y0, z0, 0.6);
			double n1 = corner(p(ii + i1 + p(jj + j1 + p(kk + k1))) % 12, x1, y1, z1, 0.6);
			double n2 = corner(p(ii + i2 + p(jj + j2 + p(kk + k2))) % 12, x2, y2, z2, 0.6);
			double n3 = corner(p(ii + 1 + p(jj + 1 + p(kk + 1))) % 12, x3, y3, z3, 0.6);
			return 32.0 * (n0 + n1 + n2 + n3);
		}
	}

}
