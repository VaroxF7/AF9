package me.cortex.voxy.seedgen.terrain;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class FrozenOceanIce {
   public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("voxyseedgen.frozenOceanIce", "true"));
   private static final double PILLAR_SCALE = 1.28D;
   private static final double ROOF_SCALE = 1.17D;
   private static final double ROOF_HEIGHT = 1.5D;
   private static final double SURFACE_SCALE = 8.25D;
   private static final double PILLAR_HEIGHT = 15.0D;
   private static final double NOTHING_BELOW = 1.8D;
   private static final BlockState PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState();
   private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
   private final NormalNoise surfaceNoise;
   private final NormalNoise pillarNoise;
   private final NormalNoise pillarRoofNoise;
   private final PositionalRandomFactory columnRandom;
   private final int seaLevel;

   private FrozenOceanIce(NormalNoise surfaceNoise, NormalNoise pillarNoise, NormalNoise pillarRoofNoise, PositionalRandomFactory columnRandom, int seaLevel) {
      this.surfaceNoise = surfaceNoise;
      this.pillarNoise = pillarNoise;
      this.pillarRoofNoise = pillarRoofNoise;
      this.columnRandom = columnRandom;
      this.seaLevel = seaLevel;
   }

   public static FrozenOceanIce read(RandomState randomState, NoiseGeneratorSettings settings, long seed) {
      try {
         return new FrozenOceanIce(randomState.getOrCreateNoise(Noises.ICEBERG_SURFACE), randomState.getOrCreateNoise(Noises.ICEBERG_PILLAR), randomState.getOrCreateNoise(Noises.ICEBERG_PILLAR_ROOF), settings.getRandomSource().newInstance(seed).forkPositional(), settings.seaLevel());
      } catch (LinkageError | RuntimeException var5) {
         return null;
      }
   }

   public static boolean carriesIce(Holder<Biome> biome) {
      return biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN);
   }

   public void at(int x, int z, int seabedY, int floorY, Holder<Biome> biome, BlockPos.MutableBlockPos pos, FrozenOceanIce.Column out) {
      out.clear();
      double reach = Math.min(Math.abs(this.surfaceNoise.getValue((double)x, 0.0D, (double)z) * 8.25D), this.pillarNoise.getValue((double)x * 1.28D, 0.0D, (double)z * 1.28D) * 15.0D);
      if (!(reach <= 1.8D)) {
         double roof = Math.abs(this.pillarRoofNoise.getValue((double)x * 1.17D, 0.0D, (double)z * 1.17D) * 1.5D);
         double height = Math.min(reach * reach * 1.2D, Math.ceil(roof * 40.0D) + 14.0D);
         if (((Biome)biome.value()).shouldMeltFrozenOceanIcebergSlightly(pos.set(x, this.seaLevel, z))) {
            height -= 2.0D;
         }

         double keelBottom;
         if (height > 2.0D) {
            keelBottom = (double)this.seaLevel - height - 7.0D;
            height += (double)this.seaLevel;
         } else {
            height = 0.0D;
            keelBottom = 0.0D;
         }

         double crown = height;
         RandomSource random = this.columnRandom.at(x, 0, z);
         int snowDepth = 2 + random.nextInt(4);
         int snowAbove = this.seaLevel + 18 + random.nextInt(10);
         int snowPlaced = 0;
         int from = Math.max(seabedY, (int)height + 1);
         int runBottom = Integer.MIN_VALUE;
         int runTop = Integer.MIN_VALUE;

         for(int y = from; y >= floorY; --y) {
            boolean air = y > this.seaLevel;
            boolean water = y <= this.seaLevel && y > seabedY;
            boolean place = air && y < (int)crown && random.nextDouble() > 0.01D || water && y > (int)keelBottom && y < this.seaLevel && keelBottom != 0.0D && random.nextDouble() > 0.15D;
            if (place) {
               if (snowPlaced <= snowDepth && y > snowAbove) {
                  ++snowPlaced;
                  out.snowFrom = Math.min(out.snowFrom, y);
               }

               out.top = Math.max(out.top, y);
               if (runBottom == Integer.MIN_VALUE) {
                  runTop = y + 1;
                  runBottom = y;
               } else if (y == runBottom - 1) {
                  runBottom = y;
               } else {
                  runBottom = addRun(out, runBottom, runTop, y);
                  runTop = y + 1;
               }
            }
         }

         if (runBottom != Integer.MIN_VALUE) {
            addRun(out, runBottom, runTop, Integer.MIN_VALUE);
         }

         reverse(out);
      }
   }

   public TreeTemplate.Column columnAt(int x, int z, int seabedY, int minY, Holder<Biome> biome, BlockPos.MutableBlockPos pos, FrozenOceanIce.Column scratch) {
      this.at(x, z, seabedY, seabedY, biome, pos, scratch);
      if (scratch.isEmpty()) {
         return null;
      } else {
         List<TreeTemplate.Span> spans = new ArrayList(scratch.runCount);

         for(int i = 0; i + 1 < scratch.runCount; i += 2) {
            int bottom = scratch.runs[i];
            int top = scratch.runs[i + 1];
            int snowFrom = Math.max(bottom, Math.min(top, scratch.snowFrom));
            if (snowFrom > bottom) {
               spans.add(new TreeTemplate.Span(bottom - minY, snowFrom - minY, PACKED_ICE));
            }

            if (top > snowFrom) {
               spans.add(new TreeTemplate.Span(snowFrom - minY, top - minY, SNOW_BLOCK));
            }
         }

         return spans.isEmpty() ? null : new TreeTemplate.Column((TreeTemplate.Span[])spans.toArray(new TreeTemplate.Span[0]), scratch.top + 1 - minY);
      }
   }

   private static int addRun(FrozenOceanIce.Column out, int bottom, int top, int nextBottom) {
      if (out.runCount + 2 <= out.runs.length) {
         out.runs[out.runCount++] = bottom;
         out.runs[out.runCount++] = top;
      }

      return nextBottom;
   }

   private static void reverse(FrozenOceanIce.Column out) {
      int i = 0;

      for(int j = out.runCount - 2; i < j; j -= 2) {
         int bottom = out.runs[i];
         int top = out.runs[i + 1];
         out.runs[i] = out.runs[j];
         out.runs[i + 1] = out.runs[j + 1];
         out.runs[j] = bottom;
         out.runs[j + 1] = top;
         i += 2;
      }

   }

   public static final class Column {
      public final int[] runs = new int[32];
      public int runCount;
      public int snowFrom = Integer.MAX_VALUE;
      public int top = Integer.MIN_VALUE;

      void clear() {
         this.runCount = 0;
         this.snowFrom = Integer.MAX_VALUE;
         this.top = Integer.MIN_VALUE;
      }

      public boolean isEmpty() {
         return this.runCount == 0;
      }
   }
}
