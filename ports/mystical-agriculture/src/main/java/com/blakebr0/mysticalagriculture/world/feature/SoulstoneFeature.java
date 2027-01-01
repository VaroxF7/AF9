package com.blakebr0.mysticalagriculture.world.feature;

import com.blakebr0.mysticalagriculture.config.ModConfigs;
import com.blakebr0.mysticalagriculture.init.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.AbstractOreFeature;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;

import java.util.BitSet;
import java.util.List;

public class SoulstoneFeature extends AbstractOreFeature {
    public static final MapCodec<SoulstoneFeature> CODEC = makeCodec(SoulstoneFeature::new);

    public SoulstoneFeature(List<BlockReplacement> targetStates, int size, float discardChanceOnAirExposure) {
        super(targetStates, size, discardChanceOnAirExposure);
    }

    @Override
    public MapCodec<SoulstoneFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos pos) {
        float f = random.nextFloat() * (float) Math.PI;
        float f1 = (float) this.size / 8.0F;
        int i = Mth.ceil(((float) this.size / 16.0F * 2.0F + 1.0F) / 2.0F);
        double d0 = (float) pos.getX() + Mth.sin(f) * f1;
        double d1 = (float) pos.getX() - Mth.sin(f) * f1;
        double d2 = (float) pos.getZ() + Mth.cos(f) * f1;
        double d3 = (float) pos.getZ() - Mth.cos(f) * f1;
        double d4 = pos.getY() + random.nextInt(3) - 2;
        double d5 = pos.getY() + random.nextInt(3) - 2;
        int k = pos.getX() - Mth.ceil(f1) - i;
        int l = pos.getY() - 2 - i;
        int i1 = pos.getZ() - Mth.ceil(f1) - i;
        int j1 = 2 * (Mth.ceil(f1) + i);
        int k1 = 2 * (2 + i);

        for (int l1 = k; l1 <= k + j1; ++l1) {
            for (int i2 = i1; i2 <= i1 + j1; ++i2) {
                if (l <= level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, l1, i2)) {
                    return this.doPlace(level, random, d0, d1, d2, d3, d4, d5, k, l, i1, j1, k1);
                }
            }
        }

        return false;
    }

    protected boolean doPlace(LevelAccessor world, RandomSource random, double p_207803_4_, double p_207803_6_, double p_207803_8_, double p_207803_10_, double p_207803_12_, double p_207803_14_, int p_207803_16_, int p_207803_17_, int p_207803_18_, int p_207803_19_, int p_207803_20_) {
        int i = 0;
        BitSet bitset = new BitSet(p_207803_19_ * p_207803_20_ * p_207803_19_);
        BlockPos.MutableBlockPos blockpos$mutableblockpos = new BlockPos.MutableBlockPos();
        double[] adouble = new double[this.size * 4];

        for(int j = 0; j < this.size; ++j) {
            float f = (float)j / (float)this.size;
            double d0 = Mth.lerp((double)f, p_207803_4_, p_207803_6_);
            double d2 = Mth.lerp((double)f, p_207803_12_, p_207803_14_);
            double d4 = Mth.lerp((double)f, p_207803_8_, p_207803_10_);
            double d6 = random.nextDouble() * (double)this.size / 16.0D;
            double d7 = ((double)(Mth.sin((float)Math.PI * f) + 1.0F) * d6 + 1.0D) / 2.0D;
            adouble[j * 4 + 0] = d0;
            adouble[j * 4 + 1] = d2;
            adouble[j * 4 + 2] = d4;
            adouble[j * 4 + 3] = d7;
        }

        for(int l2 = 0; l2 < this.size - 1; ++l2) {
            if (!(adouble[l2 * 4 + 3] <= 0.0D)) {
                for(int j3 = l2 + 1; j3 < this.size; ++j3) {
                    if (!(adouble[j3 * 4 + 3] <= 0.0D)) {
                        double d12 = adouble[l2 * 4 + 0] - adouble[j3 * 4 + 0];
                        double d13 = adouble[l2 * 4 + 1] - adouble[j3 * 4 + 1];
                        double d14 = adouble[l2 * 4 + 2] - adouble[j3 * 4 + 2];
                        double d15 = adouble[l2 * 4 + 3] - adouble[j3 * 4 + 3];
                        if (d15 * d15 > d12 * d12 + d13 * d13 + d14 * d14) {
                            if (d15 > 0.0D) {
                                adouble[j3 * 4 + 3] = -1.0D;
                            } else {
                                adouble[l2 * 4 + 3] = -1.0D;
                            }
                        }
                    }
                }
            }
        }

        for(int i3 = 0; i3 < this.size; ++i3) {
            double d11 = adouble[i3 * 4 + 3];
            if (!(d11 < 0.0D)) {
                double d1 = adouble[i3 * 4 + 0];
                double d3 = adouble[i3 * 4 + 1];
                double d5 = adouble[i3 * 4 + 2];
                int k = Math.max(Mth.floor(d1 - d11), p_207803_16_);
                int k3 = Math.max(Mth.floor(d3 - d11), p_207803_17_);
                int l = Math.max(Mth.floor(d5 - d11), p_207803_18_);
                int i1 = Math.max(Mth.floor(d1 + d11), k);
                int j1 = Math.max(Mth.floor(d3 + d11), k3);
                int k1 = Math.max(Mth.floor(d5 + d11), l);

                for(int l1 = k; l1 <= i1; ++l1) {
                    double d8 = ((double)l1 + 0.5D - d1) / d11;
                    if (d8 * d8 < 1.0D) {
                        for(int i2 = k3; i2 <= j1; ++i2) {
                            double d9 = ((double)i2 + 0.5D - d3) / d11;
                            if (d8 * d8 + d9 * d9 < 1.0D) {
                                for(int j2 = l; j2 <= k1; ++j2) {
                                    double d10 = ((double)j2 + 0.5D - d5) / d11;
                                    if (d8 * d8 + d9 * d9 + d10 * d10 < 1.0D) {
                                        int k2 = l1 - p_207803_16_ + (i2 - p_207803_17_) * p_207803_19_ + (j2 - p_207803_18_) * p_207803_19_ * p_207803_20_;
                                        if (!bitset.get(k2)) {
                                            bitset.set(k2);
                                            blockpos$mutableblockpos.set(l1, i2, j2);
                                            var target = this.targetStates.stream().filter(s -> s.target().test(world.getBlockState(blockpos$mutableblockpos), blockpos$mutableblockpos, random)).findFirst().orElse(null);
                                            if (target != null) {
                                                if (ModBlocks.SOULIUM_ORE.isBound() && random.nextDouble() < ModConfigs.SOULIUM_ORE_CHANCE.get()) {
                                                    world.setBlock(blockpos$mutableblockpos, ModBlocks.SOULIUM_ORE.get().defaultBlockState(), 2);
                                                } else {
                                                    world.setBlock(blockpos$mutableblockpos, target.state(), 2);
                                                }

                                                i++;
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return i > 0;
    }
}