package com.dtteam.dynamictrees.deserialization.math.noise;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.Collections;
import java.util.List;

public class PerlinSimplexNoiseModel implements NoiseModel {

	private final SimplexNoise[] layers;
	private final double highestFreqValueFactor;
	private final double highestFreqInputFactor;

	public PerlinSimplexNoiseModel(RandomSource randomSource, List<Integer> octaves) {
		if (octaves.isEmpty()) {
			this.layers = new SimplexNoise[0];
			this.highestFreqValueFactor = 1.0;
			this.highestFreqInputFactor = 1.0;
			return;
		}
		int minOctave = Collections.min(octaves);
		int maxOctave = Collections.max(octaves);
		int count = maxOctave - minOctave + 1;
		this.layers = new SimplexNoise[count];
		for (int octave : octaves) {
			this.layers[maxOctave - octave] = new SimplexNoise(randomSource);
		}
		this.highestFreqInputFactor = Math.pow(2.0, maxOctave);
		this.highestFreqValueFactor = 1.0 / (Math.pow(2.0, count) - 1.0);
	}

	@Override
	public double sample(double x, double y, double z) {
		double sum = 0.0;
		double freq = this.highestFreqInputFactor;
		double amp = this.highestFreqValueFactor;
		for (SimplexNoise layer : this.layers) {
			if (layer != null) {
				sum += layer.get(x * freq, z * freq) * amp;
			}
			freq /= 2.0;
			amp *= 2.0;
		}
		return sum;
	}

}
