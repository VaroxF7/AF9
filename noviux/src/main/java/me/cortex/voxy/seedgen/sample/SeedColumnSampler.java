package me.cortex.voxy.seedgen.sample;

import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceSystem;

public final class SeedColumnSampler implements ColumnSampler {
   private final SeedHeightSampler terrainHeights;
   private final SeedHeightSampler fullHeights;
   private final LodNoiseContext context;
   private final int cellWidth;
   private boolean interpolating = true;
   private final SurfaceSystem surfaceSystem;
   private final BiomeSource biomeSource;
   private final Climate.Sampler climateSampler;
   private final int seaLevel;
   private final int minY;
   private final int maxY;
   private static final int BIOME_CACHE_SIZE = 16384;
   private final int[] biomeQuartX = new int[16384];
   private final int[] biomeQuartY = new int[16384];
   private final int[] biomeQuartZ = new int[16384];
   private final Holder<Biome>[] biomes = new Holder[16384];
   private static final int END_PROBE_GRID = 24;
   private static final int END_PROBE_SPACING = 384;
   private static final double END_MODEL_TOLERANCE = 0.1D;
   public static final double ISLAND_FLOOR = -0.84375D;

   private SeedColumnSampler(LodNoiseContext context, BiomeSource biomeSource, SurfaceSystem surfaceSystem) {
      this.terrainHeights = SeedHeightSampler.of(context, SurfaceDensity.TERRAIN);
      this.fullHeights = SeedHeightSampler.of(context, SurfaceDensity.FULL);
      this.context = context;
      this.cellWidth = context.cellWidth();
      this.surfaceSystem = surfaceSystem;
      this.biomeSource = biomeSource;
      this.climateSampler = context.climateSampler();
      this.seaLevel = context.seaLevel();
      this.minY = this.terrainHeights.minY();
      this.maxY = this.terrainHeights.maxY();
   }

   public static SeedColumnSampler create(RandomState randomState, NoiseGeneratorSettings settings, BiomeSource biomeSource) {
      return create(randomState, settings, biomeSource, (TerrainLayers)null);
   }

   public static SeedColumnSampler create(RandomState randomState, NoiseGeneratorSettings settings, BiomeSource biomeSource, TerrainLayers layers) {
      return create(randomState, settings, biomeSource, layers, true);
   }

   public static SeedColumnSampler create(RandomState randomState, NoiseGeneratorSettings settings, BiomeSource biomeSource, TerrainLayers layers, boolean compiled) {
      SeedColumnSampler sampler = new SeedColumnSampler(LodNoiseContext.create(randomState, settings, compiled), biomeSource, randomState.surfaceSystem());
      sampler.terrainHeights.useLayers(layers);
      return sampler;
   }

   public boolean probeEndNeedsMarching(Consumer<String> report) {
      if (!this.context.hasTerrainDensity()) {
         return false;
      } else {
         this.interpolating = false;
         this.context.setInterpolationEnabled(false);
         int step = Math.max(1, this.cellHeight());
         int floor = this.minY();
         int ceiling = this.maxY() - 1;
         int withTerrain = 0;
         int missedByField = 0;
         int inLayers = 0;

         for(int i = 0; i < 24; ++i) {
            for(int j = 0; j < 24; ++j) {
               int x = (i - 12) * 384;
               int z = (j - 12) * 384;
               int runs = 0;
               boolean solid = false;

               for(int y = floor; y <= ceiling; y += step) {
                  boolean nowSolid = this.solidAt(x, y, z);
                  if (nowSolid && !solid) {
                     ++runs;
                  }

                  solid = nowSolid;
               }

               if (runs != 0) {
                  ++withTerrain;
                  if (runs > 1) {
                     ++inLayers;
                  }

                  if (this.endIslandValue(x, z) <= -0.84365D) {
                     ++missedByField;
                  }
               }
            }
         }

         boolean marching = withTerrain > 0 && (double)(missedByField + inLayers) >= (double)withTerrain * 0.1D;
         report.accept(withTerrain + " of 576 columns hold terrain, " + missedByField + " of them where vanilla's island field says void, " + inLayers + " in layers");
         return marching;
      }
   }

   public TerrainLayers probeLayers() {
      if (!this.context.hasTerrainDensity()) {
         return null;
      } else {
         this.interpolating = false;
         this.context.setInterpolationEnabled(false);
         return TerrainLayers.probe(this.terrainHeights);
      }
   }

   public boolean layered() {
      return this.terrainHeights.layered();
   }

   public int layeredColumn(int blockX, int blockZ, int stride, int[] runs) {
      this.interpolateFor(stride);
      return this.terrainHeights.layeredColumn(blockX, blockZ, this.layerStep(stride), runs);
   }

   private int layerStep(int stride) {
      int cell = this.terrainHeights.cellHeight();
      int half = Integer.highestOneBit(Math.max(1, stride)) / 2;
      return Math.max(cell, half / cell * cell);
   }

   public int surfaceHeight(int blockX, int blockZ, SampleQuality quality, int stride) {
      this.interpolateFor(stride);
      SeedHeightSampler sampler = quality == SampleQuality.EXACT ? this.fullHeights : this.terrainHeights;
      if (quality == SampleQuality.DRAFT) {
         return sampler.preliminaryHeight(blockX, blockZ);
      } else {
         return sampler.layered() ? sampler.layeredSurface(blockX, blockZ, this.layerStep(stride)) : sampler.surfaceHeight(blockX, blockZ, stride > 4);
      }
   }

   private void interpolateFor(int stride) {
      boolean sharesCorners = stride < this.cellWidth;
      if (sharesCorners != this.interpolating) {
         this.interpolating = sharesCorners;
         this.context.setInterpolationEnabled(sharesCorners);
      }

   }

   int exactSurface(int blockX, int blockZ, int stride) {
      this.interpolateFor(stride);
      return this.terrainHeights.exactSurface(blockX, blockZ);
   }

   SeedHeightSampler terrainHeights() {
      return this.terrainHeights;
   }

   public BlockState clayBand(int blockX, int blockY, int blockZ) {
      return this.surfaceSystem.getBand(blockX, blockY, blockZ);
   }

   public boolean hasTerrainDensity() {
      return this.context.hasTerrainDensity();
   }

   public boolean hasUncutTerrain() {
      return this.context.uncutTerrainDensity() != null;
   }

   public int preliminaryCellHeight() {
      return this.context.preliminaryCellHeight();
   }

   public int surfaceHeight(int blockX, int blockZ, SampleQuality quality) {
      int var10000;
      switch (quality) {
         case DRAFT:
            var10000 = this.terrainHeights.preliminaryHeight(blockX, blockZ);
            break;
         case STANDARD:
            var10000 = this.terrainHeights.surfaceHeight(blockX, blockZ);
            break;
         case EXACT:
            var10000 = this.fullHeights.surfaceHeight(blockX, blockZ);
            break;
         default:
            throw new IncompatibleClassChangeError();
      }

      return var10000;
   }

   public double endIslandValue(int blockX, int blockZ) {
      return this.context.islandValueAt(blockX, blockZ);
   }

   public int floatingSurfaceHeight(int blockX, int blockZ) {
      return this.fullHeights.surfaceHeightFull(blockX, blockZ);
   }

   public int floatingSurfaceHeight(int blockX, int blockZ, int ceilingY) {
      return this.fullHeights.surfaceHeightBelow(blockX, blockZ, ceilingY);
   }

   public int slabBottom(int blockX, int blockZ, int topY) {
      return this.fullHeights.slabBottom(blockX, blockZ, topY);
   }

   public double netherTemperature(int blockX, int blockZ) {
      return this.context.netherTemperature(blockX, blockZ);
   }

   public double netherHumidity(int blockX, int blockZ) {
      return this.context.netherHumidity(blockX, blockZ);
   }

   public boolean solidAt(int blockX, int blockY, int blockZ) {
      return this.fullHeights.solidAt(blockX, blockY, blockZ);
   }

   public int cellHeight() {
      return this.fullHeights.cellHeight();
   }

   public int cellWidth() {
      return this.cellWidth;
   }

   public Holder<Biome> biome(int blockX, int blockY, int blockZ) {
      int quartX = blockX >> 2;
      int quartY = blockY >> 2;
      int quartZ = blockZ >> 2;
      int slot = quartX & 63 | (quartZ & 63) << 6 | (quartY & 3) << 12;
      Holder<Biome> cached = this.biomes[slot];
      if (cached != null && this.biomeQuartX[slot] == quartX && this.biomeQuartZ[slot] == quartZ && this.biomeQuartY[slot] == quartY) {
         return cached;
      } else {
         Holder<Biome> biome = this.biomeSource.getNoiseBiome(quartX, quartY, quartZ, this.climateSampler);
         this.biomeQuartX[slot] = quartX;
         this.biomeQuartY[slot] = quartY;
         this.biomeQuartZ[slot] = quartZ;
         this.biomes[slot] = biome;
         return biome;
      }
   }

   public int seaLevel() {
      return this.seaLevel;
   }

   public int minY() {
      return this.minY;
   }

   public int maxY() {
      return this.maxY;
   }
}
