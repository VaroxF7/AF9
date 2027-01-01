package com.ashfall.space.world;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * Impact craters as a height in blocks that is added to the land (negative in the bowl, positive on the rim). Every layer puts at most one crater
 * in each cell of a square grid; the seed comes from the world. Flat in y, so the game samples it once for each column.
 */
public record CraterFunction(Identifier seed, List<Layer> layers) implements DensityFunction {

    /**
     * @param cell      grid size in blocks, at least 2.6 times the largest radius, so that only the nine nearest cells matter
     * @param minRadius smallest radius of the rim; @param maxRadius largest radius of the rim
     * @param chance    chance of a crater in a cell
     * @param depth     depth of the bowl as a part of the radius
     */
    public record Layer(int cell, float minRadius, float maxRadius, float chance, float depth) {
        static final Codec<Layer> CODEC = RecordCodecBuilder.<Layer>create(i -> i.group(
                Codec.intRange(4, 8192).fieldOf("cell").forGetter(Layer::cell),
                Codec.floatRange(1, 2048).fieldOf("min_radius").forGetter(Layer::minRadius),
                Codec.floatRange(1, 2048).fieldOf("max_radius").forGetter(Layer::maxRadius),
                Codec.floatRange(0, 1).fieldOf("chance").forGetter(Layer::chance),
                Codec.floatRange(0, 1).fieldOf("depth").forGetter(Layer::depth)).apply(i, Layer::new)).validate(layer ->
                        layer.maxRadius >= layer.minRadius && layer.cell >= layer.maxRadius * REACH * MAX_WOBBLE - 1
                                ? com.mojang.serialization.DataResult.success(layer)
                                : com.mojang.serialization.DataResult.error(() -> "crater layer: max_radius is too large for the cell, or smaller than min_radius"));

        /** What one crater of this layer can add or take at most. */
        private float extent() {
            return this.maxRadius * this.depth;
        }
    }

    /** The blanket of thrown-out rock ends at this many radii. */
    static final float REACH = 1.9F;
    static final float MAX_WOBBLE = 1.09F;
    private static final float RIM = 0.28F;
    /** Craters larger than this have a flat floor and a central peak. */
    private static final float COMPLEX_FROM = 28F;

    public static final MapCodec<CraterFunction> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("seed").forGetter(CraterFunction::seed),
            Layer.CODEC.listOf().fieldOf("layers").forGetter(CraterFunction::layers)).apply(i, CraterFunction::new));

    /** Height in one column for a given world seed, outside of the world generator. */
    public float heightFor(long worldSeed, int x, int z) {
        return new Sampler(worldSeed, this.layers.toArray(Layer[]::new)).height(x, z);
    }

    @Override
    public DensitySampler compileSampler(CompileContext context) {
        return new Sampler(context.createRandom(this.seed).nextLong(), this.layers.toArray(Layer[]::new));
    }

    @Override
    public DensityFunction rewriteChildren(DfRewriteRule rule) {
        return this;
    }

    @Override
    public Interval range() {
        float sum = 0;
        for (Layer layer : this.layers) {
            sum += layer.extent() * 9;
        }
        return Interval.of(-sum, sum);
    }

    @Override
    public int domainAxes() {
        return AXIS_X | AXIS_Z;
    }

    @Override
    public MapCodec<CraterFunction> codec() {
        return CODEC;
    }

    record Sampler(long seed, Layer[] layers) implements DensitySampler {
        @Override
        public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
            for (int x = 0; x < volume.sizeX(); x++) {
                for (int z = 0; z < volume.sizeZ(); z++) {
                    output.setRange(volume.indexUnchecked(x, 0, z), volume.sizeY(), this.height(volume.blockX(x), volume.blockZ(z)));
                }
            }
        }

        @Override
        public float sampleValue(SamplerContext context, int blockX, int blockY, int blockZ) {
            return this.height(blockX, blockZ);
        }

        float height(int x, int z) {
            float sum = 0;
            for (int n = 0; n < this.layers.length; n++) {
                Layer layer = this.layers[n];
                int cellX = Math.floorDiv(x, layer.cell);
                int cellZ = Math.floorDiv(z, layer.cell);
                for (int i = cellX - 1; i <= cellX + 1; i++) {
                    for (int j = cellZ - 1; j <= cellZ + 1; j++) {
                        sum += crater(layer, n, i, j, x, z);
                    }
                }
            }
            return sum;
        }

        private float crater(Layer layer, int n, int i, int j, int x, int z) {
            long r = mix(this.seed + n * 0x9E3779B97F4A7C15L ^ mix(i * 0xC2B2AE3D27D4EB4FL + mix(j * 0x165667B19E3779F9L)));
            if (unit(r) >= layer.chance) {
                return 0;
            }
            float cx = (i + unit(r = mix(r + 1))) * layer.cell;
            float cz = (j + unit(r = mix(r + 1))) * layer.cell;
            float size = unit(r = mix(r + 1));
            float radius = layer.minRadius + (layer.maxRadius - layer.minRadius) * size * size;      // many small ones, few large ones
            float dx = x + 0.5F - cx;
            float dz = z + 0.5F - cz;
            float reach = radius * REACH * MAX_WOBBLE;
            float square = dx * dx + dz * dz;
            if (square >= reach * reach) {
                return 0;
            }
            float age = unit(r = mix(r + 1));                                                         // old craters are worn down
            float turn = unit(mix(r + 1)) * 6.2831855F;
            float angle = (float) Math.atan2(dz, dx);
            float wobble = 1 + 0.045F * (float) Math.sin(3 * angle + turn) + 0.03F * (float) Math.sin(7 * angle - 2 * turn) + 0.015F * (float) Math.sin(13 * angle + 5 * turn);
            return profile((float) Math.sqrt(square) / (radius * wobble), radius) * radius * layer.depth * (1 - 0.6F * age);
        }

        /** Height at {@code d} radii from the middle for a depth of 1: bowl, rim at 1, slope outside. */
        static float profile(float d, float radius) {
            if (d >= REACH) {
                return 0;
            }
            if (d >= 1) {
                float out = (REACH - d) / (REACH - 1);
                return RIM * out * out * out;
            }
            boolean complex = radius >= COMPLEX_FROM;
            float floor = complex ? 0.58F : 0.12F;
            float wall = Math.clamp((d - floor) / (1 - floor), 0F, 1F);
            float bowl = -1 + (1 + RIM) * (complex ? wall * wall * (3 - 2 * wall) * 0.35F + wall * wall * 0.65F : wall * wall);
            if (complex && d < 0.2F) {
                float peak = 1 - d / 0.2F;
                bowl += 0.45F * peak * peak * (3 - 2 * peak);
            }
            return bowl;
        }

        private static long mix(long v) {
            v = (v ^ v >>> 30) * 0xBF58476D1CE4E5B9L;
            v = (v ^ v >>> 27) * 0x94D049BB133111EBL;
            return v ^ v >>> 31;
        }

        private static float unit(long v) {
            return (v >>> 40) * 0x1p-24F;
        }
    }
}
