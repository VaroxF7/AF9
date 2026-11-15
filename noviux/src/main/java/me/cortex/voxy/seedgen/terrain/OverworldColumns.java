package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SampleQuality;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.state.BlockState;

final class OverworldColumns {
   private static final int FILLER_DEPTH = 4;
   private static final int BAND_DEPTH = 24;
   static final int SKY_LIGHT = 15;
   static final int BLOCK_LIGHT = 0;
   private static final int BURIED_LIGHT = 0;
   private static final int WATER_LIGHT_BAND = 4;
   private final BlockState air = Blocks.AIR.defaultBlockState();
   private final BlockState water = Blocks.WATER.defaultBlockState();
   private final BlockState stone = Blocks.STONE.defaultBlockState();
   private final BlockState snow = Blocks.SNOW_BLOCK.defaultBlockState();
   private final BlockState ice = Blocks.ICE.defaultBlockState();
   private final BlockState kelp = Blocks.KELP_PLANT.defaultBlockState();
   private final long seed;
   private final int minY;
   private final int maxY;
   private static final int CANOPY_SNOW_HEIGHT = 6;

   OverworldColumns(long seed, int minY, int maxY) {
      this.seed = seed;
      this.minY = minY;
      this.maxY = maxY;
   }

   void build(ColumnSpans column, SeedColumnSampler sampler, SurfaceBlocks palette, TreeCover.Canopy canopy, AnchorGround ground, StructureCover structures, int[] structureBase, BiomeSurfaces.Cover cover, TreeTemplate.Column brushed, BlockPos.MutableBlockPos temperature, int[] runs, FeatureSites.Sites placedSites, FrozenOceanIce frozenIce, FrozenOceanIce.Column iceScratch, BlockPos.MutableBlockPos icePosition, int worldX, int worldZ, int stride, TerrainSettings settings) {
      boolean timing = ColumnProfile.sampleThisColumn();
      long phaseStart = timing ? System.nanoTime() : 0L;
      int seaLevel = sampler.seaLevel();
      int runCount = 0;
      int surfaceY;
      if (sampler.layered()) {
         runCount = sampler.layeredColumn(worldX, worldZ, stride, runs);
         surfaceY = Mth.clamp(runCount > 0 ? runs[1] : this.minY, this.minY, this.maxY - 2);
         runs[0] = Math.min(runs[0], surfaceY);
      } else {
         surfaceY = Mth.clamp(sampler.surfaceHeight(worldX, worldZ, SampleQuality.STANDARD, stride), this.minY, this.maxY - 2);
      }

      TreeCover.Ground treeGround = stride < sampler.cellWidth() ? ground : null;
      long afterSurface = timing ? System.nanoTime() : 0L;
      Holder<Biome> biome = sampler.biome(worldX, Math.max(surfaceY, seaLevel), worldZ);
      long afterBiome = timing ? System.nanoTime() : 0L;
      SurfaceBlocks.Surface blocks = palette.surfaceFor(biome);
      int surface = surfaceY - this.minY;
      int sea = seaLevel - this.minY;
      int worldHeight = this.maxY - this.minY;
      int base = runCount > 0 ? this.addLowerLayers(column, sampler, palette, cover, runs, runCount, worldX, worldZ, seaLevel, biome, stride) : 0;
      this.coverFor(cover, blocks, biome, worldX, surfaceY, worldZ, seaLevel);
      boolean snowy = surfaceY >= seaLevel && coldEnoughToSnow(biome, temperature, worldX, surfaceY + 1, worldZ, seaLevel);
      BlockState snowTop = snowy && acceptsSnow(cover.top) ? this.snow : null;
      boolean canopySnow = blocks.snowCapped() || coldEnoughToSnow(biome, temperature, worldX, surfaceY + 6, worldZ, seaLevel);
      this.addGround(column, sampler, cover, worldX, worldZ, base, surface, snowTop, biome, sea, stride);
      int top = surface + 1;
      if (top < sea) {
         if (settings.waterFeatures() && blocks.kelpMaxHeight() > 0) {
            int strand = TreeCover.kelpHeight(this.seed, worldX, worldZ, blocks.kelpMaxHeight());
            if (strand > 0) {
               int kelpTop = Math.min(sea - 1, top + strand);
               if (kelpTop > top) {
                  column.add(top, kelpTop, this.kelp, biome, skyLightUnderWater(sea - kelpTop));
                  top = kelpTop;
               }
            }
         }

         boolean floats = settings.trees() && blocks.maxFeatureWaterDepth() > 0 && sea - surface <= blocks.maxFeatureWaterDepth() && TreeCover.sample(this.seed, worldX, worldZ, sea, blocks.trees(), treeGround, canopy, placedSites != null);
         if (settings.trees() && placedSites != null) {
            if (!floats) {
               canopy.clear();
            }

            TreeCover.coverFromSites(this.seed, worldX, worldZ, placedSites, treeGround, sea, canopy);
            floats = floats || canopy.present;
         }

         if (FrozenOceanIce.ENABLED && settings.trees() && frozenIce != null && FrozenOceanIce.carriesIce(biome)) {
            TreeTemplate.Column ice = frozenIce.columnAt(worldX, worldZ, surfaceY, this.minY, biome, icePosition, iceScratch);
            if (ice != null && (!floats || canopy.template == null || ice.top() > canopy.templateBase + canopy.template.top())) {
               canopy.present = true;
               canopy.template = ice;
               canopy.templateBase = 0;
               floats = true;
            }
         }

         int keelBottom;
         boolean var10000;
         label208: {
            label207: {
               keelBottom = floats && canopy.template != null ? Math.max(top, canopy.templateBase + canopy.template.spans()[0].bottom()) : sea;
               if (settings.waterFeatures() && blocks.frozenChance() > 0.0F) {
                  if (placedSites != null) {
                     if (TreeCover.nearIcebergSite(this.seed, worldX, worldZ, blocks.trees(), placedSites)) {
                        break label207;
                     }
                  } else if (TreeCover.nearIceberg(this.seed, worldX, worldZ, blocks.trees(), canopy)) {
                     break label207;
                  }
               }

               var10000 = false;
               break label208;
            }

            var10000 = true;
         }

         boolean icebergSheet = var10000;
         boolean sheeted = icebergSheet || settings.waterFeatures() && TreeCover.frozen(this.seed, worldX, worldZ, blocks.frozenChance());
         int paintedBottom = brushed == null ? Integer.MAX_VALUE : brushed.spans()[0].bottom();
         int openWaterTop = Math.min(Math.min(keelBottom, paintedBottom), sheeted ? sea - 1 : sea);
         this.addWater(column, top, openWaterTop, biome, sea);
         top = Math.max(top, openWaterTop);
         if (floats) {
            top = this.addTrees(column, canopy, top, worldHeight, biome, canopySnow, this.water, sea);
         }

         if (brushed != null) {
            top = this.addPainted(column, brushed, top, worldHeight, biome, this.water, sea);
         }

         if (sheeted && top < sea) {
            this.addWater(column, top, sea - 1, biome, sea);
            column.add(Math.max(top, sea - 1), sea, this.ice, biome);
            top = sea;
         } else if (top < sea) {
            this.addWater(column, top, sea, biome, sea);
            top = sea;
         }
      } else if (settings.trees() && surfaceY >= blocks.minTreeY() && TreeCover.sample(this.seed, worldX, worldZ, top, blocks.trees(), treeGround, canopy, placedSites != null)) {
         if (rootsHere(canopy, cover.top)) {
            top = this.addTrees(column, canopy, top, worldHeight, biome, canopySnow, (BlockState)null, top);
         } else {
            canopy.present = false;
         }
      }

      if (settings.foliage() && stride == 1 && top <= surface + 1 && surface + 1 < worldHeight) {
         BlockState[] plant = FoliageCover.at(this.seed, worldX, surfaceY + 1, worldZ, snowTop != null ? snowTop : cover.top, BiomeTrees.foliageFor(biome));
         if (plant != null) {
            top = this.addFoliage(column, plant, Math.max(top, surface + 1), worldHeight, biome);
         }
      }

      TreeTemplate.Column standing = structures.isEmpty() ? null : structures.coverAt(worldX, worldZ, surface, structureBase);
      if (standing != null) {
         top = this.addStructure(column, standing, structureBase[0], top, worldHeight, biome);
      }

      if (brushed != null && surface + 1 >= sea) {
         top = this.addPainted(column, brushed, top, worldHeight, biome, (BlockState)null, top);
      }

      if (top < worldHeight) {
         column.add(top, worldHeight, this.air, biome);
      }

      if (timing) {
         long done = System.nanoTime();
         ColumnProfile.record(afterSurface - phaseStart, afterBiome - afterSurface, done - afterBiome);
      }

   }

   private int addFoliage(ColumnSpans column, BlockState[] plant, int bottom, int worldHeight, Holder<Biome> biome) {
      int cursor = bottom;

      for(BlockState state : plant) {
         if (cursor + 1 > worldHeight) {
            return cursor;
         }

         column.add(cursor, cursor + 1, state, biome);
         ++cursor;
      }

      return cursor;
   }

   private static boolean rootsHere(TreeCover.Canopy canopy, BlockState below) {
      if (canopy.species != null && canopy.species.log().getBlock() instanceof CactusBlock) {
         return below != null && below.is(BlockTags.SAND);
      } else {
         return true;
      }
   }

   private void addWater(ColumnSpans column, int bottom, int topExclusive, Holder<Biome> biome, int waterSurfaceTop) {
      if (topExclusive > bottom) {
         int litBottom = Mth.clamp(waterSurfaceTop - 15, bottom, topExclusive);
         if (litBottom > bottom) {
            column.add(bottom, litBottom, this.water, biome, 0);
         }

         int spanTop;
         for(int spanBottom = litBottom; spanBottom < topExclusive; spanBottom = spanTop) {
            spanTop = Math.min(topExclusive, spanBottom + 4);
            column.add(spanBottom, spanTop, this.water, biome, skyLightUnderWater(waterSurfaceTop - spanTop));
         }

      }
   }

   private static int skyLightUnderWater(int depth) {
      return Mth.clamp(15 - depth, 0, 15);
   }

   private void coverFor(BiomeSurfaces.Cover cover, SurfaceBlocks.Surface blocks, Holder<Biome> biome, int worldX, int surfaceY, int worldZ, int seaLevel) {
      BiomeSurfaces.Rule rule = blocks.rule();
      if (rule != null) {
         int waterHeight = surfaceY + 1 < seaLevel ? seaLevel : Integer.MIN_VALUE;
         rule.cover(biome, worldX, surfaceY, worldZ, waterHeight, cover);
         if (cover.top == null) {
            cover.top = this.stone;
         }

         if (cover.filler == null) {
            cover.filler = this.stone;
         }

      } else {
         cover.top = blocks.surfaceAt(surfaceY);
         cover.filler = blocks.fillerAt(surfaceY);
         cover.banded = blocks.bandedAt(surfaceY);
      }
   }

   private int addLowerLayers(ColumnSpans column, SeedColumnSampler sampler, SurfaceBlocks palette, BiomeSurfaces.Cover cover, int[] runs, int runCount, int worldX, int worldZ, int seaLevel, Holder<Biome> topBiome, int stride) {
      int sea = seaLevel - this.minY;
      int cursor = 0;
      Holder<Biome> below = null;

      for(int k = runCount - 1; k >= 1; --k) {
         int bottom = Math.max(cursor, runs[2 * k] - this.minY);
         int topY = runs[2 * k + 1];
         Holder<Biome> biome = sampler.biome(worldX, Math.max(topY, seaLevel), worldZ);
         this.addGap(column, cursor, bottom, below != null ? below : biome, sea);
         this.coverFor(cover, palette.surfaceFor(biome), biome, worldX, topY, worldZ, seaLevel);
         this.addGround(column, sampler, cover, worldX, worldZ, bottom, topY - this.minY, (BlockState)null, biome, sea, stride);
         cursor = topY - this.minY + 1;
         below = biome;
      }

      int base = Math.max(cursor, runs[0] - this.minY);
      this.addGap(column, cursor, base, below != null ? below : topBiome, sea);
      return base;
   }

   private void addGap(ColumnSpans column, int bottom, int top, Holder<Biome> biome, int sea) {
      if (top > bottom) {
         int waterTop = Math.min(top, sea);
         if (waterTop > bottom) {
            this.addWater(column, bottom, waterTop, biome, sea);
         }

         int airBottom = Math.max(bottom, waterTop);
         if (top > airBottom) {
            column.add(airBottom, top, this.air, biome);
         }

      }
   }

   private void addGround(ColumnSpans column, SeedColumnSampler sampler, BiomeSurfaces.Cover cover, int worldX, int worldZ, int from, int surface, BlockState topOverride, Holder<Biome> biome, int sea, int stride) {
      if (cover.banded) {
         this.addClayBands(column, sampler, worldX, worldZ, from, surface, topOverride, biome);
      } else {
         int surfaceDepth = Math.max(1, stride);
         int surfaceBottom = Math.max(from, surface + 1 - surfaceDepth);
         int fillerBottom = Math.max(from, surfaceBottom - 4);
         if (fillerBottom > from) {
            column.add(from, fillerBottom, this.stone, biome, 0);
         }

         if (surfaceBottom > fillerBottom) {
            column.add(fillerBottom, surfaceBottom, cover.filler, biome, 0);
         }

         BlockState surfaceBlock = topOverride != null ? topOverride : cover.top;
         column.add(surfaceBottom, surface + 1, surfaceBlock, biome, surface + 1 < sea ? skyLightUnderWater(sea - surface - 1) : 15);
      }
   }

   private static boolean acceptsSnow(BlockState state) {
      return !state.is(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON);
   }

   private static boolean coldEnoughToSnow(Holder<Biome> biome, BlockPos.MutableBlockPos at, int x, int y, int z, int seaLevel) {
      return ((Biome)biome.value()).coldEnoughToSnow(at.set(x, y, z));
   }

   private int addPainted(ColumnSpans column, TreeTemplate.Column brushed, int top, int worldHeight, Holder<Biome> biome, BlockState fluid, int fluidTop) {
      int cursor = top;

      for(TreeTemplate.Span span : brushed.spans()) {
         int bottom = span.bottom();
         int spanTop = Math.min(worldHeight - 1, span.top());
         if (spanTop > cursor) {
            if (bottom > cursor) {
               int submerged = Math.min(bottom, fluidTop);
               if (fluid != null && submerged > cursor) {
                  this.addWater(column, cursor, submerged, biome, fluidTop);
                  cursor = submerged;
               }

               if (bottom > cursor) {
                  column.add(cursor, bottom, this.air, biome);
                  cursor = bottom;
               }
            }

            column.add(cursor, spanTop, span.state(), biome);
            cursor = spanTop;
         }
      }

      return cursor;
   }

   private void addClayBands(ColumnSpans column, SeedColumnSampler sampler, int worldX, int worldZ, int from, int surface, BlockState topOverride, Holder<Biome> biome) {
      int bandBottom = Math.max(from, surface - 24);
      if (bandBottom > from) {
         column.add(from, bandBottom, this.stone, biome, 0);
      }

      int runStart = bandBottom;
      BlockState runState = sampler.clayBand(worldX, this.minY + bandBottom, worldZ);

      for(int y = bandBottom + 1; y <= surface; ++y) {
         BlockState here = sampler.clayBand(worldX, this.minY + y, worldZ);
         if (here != runState) {
            column.add(runStart, y, runState, biome, 0);
            runStart = y;
            runState = here;
         }
      }

      if (topOverride != null) {
         if (surface > runStart) {
            column.add(runStart, surface, runState, biome, 0);
         }

         column.add(surface, surface + 1, topOverride, biome);
      } else {
         column.add(runStart, surface + 1, runState, biome);
      }
   }

   private int addStructure(ColumnSpans column, TreeTemplate.Column standing, int base, int top, int worldHeight, Holder<Biome> biome) {
      int cursor = top;

      for(TreeTemplate.Span span : standing.spans()) {
         int bottom = base + span.bottom();
         int spanTop = Math.min(worldHeight - 1, base + span.top());
         if (spanTop > cursor) {
            if (bottom > cursor) {
               column.add(cursor, bottom, this.air, biome);
               cursor = bottom;
            }

            column.add(cursor, spanTop, span.state(), biome);
            cursor = spanTop;
         }
      }

      return cursor;
   }

   private int addTrees(ColumnSpans column, TreeCover.Canopy canopy, int top, int worldHeight, Holder<Biome> biome, boolean snowCapped, BlockState fluid, int fluidTop) {
      if (canopy.template != null) {
         return this.addCapturedTree(column, canopy, top, worldHeight, biome, snowCapped, fluid, fluidTop);
      } else {
         int leafTop = Math.min(canopy.leafTop, worldHeight - 2);
         if (leafTop <= top) {
            return top;
         } else {
            TreeShape species = canopy.species;
            int cursor = top;
            if (species == TreeSpecies.BAMBOO) {
               BambooStalks.add(column, top, leafTop, biome);
               return leafTop;
            } else {
               if (canopy.trunk) {
                  int trunkTop = Math.min(canopy.trunkTop, leafTop);
                  if (trunkTop > top) {
                     column.add(top, trunkTop, species.log(), biome);
                     cursor = trunkTop;
                  }
               }

               int leafBottom = Math.max(cursor, Math.min(canopy.leafBottom, leafTop - 1));
               if (leafBottom > cursor) {
                  column.add(cursor, leafBottom, this.air, biome);
                  cursor = leafBottom;
               }

               column.add(cursor, leafTop, species.leaves(), biome);
               if (snowCapped && leafTop + 1 < worldHeight) {
                  column.add(leafTop, leafTop + 1, this.snow, biome);
                  return leafTop + 1;
               } else {
                  return leafTop;
               }
            }
         }
      }
   }

   private int addCapturedTree(ColumnSpans column, TreeCover.Canopy canopy, int top, int worldHeight, Holder<Biome> biome, boolean snowCapped, BlockState fluid, int fluidTop) {
      int cursor = top;

      for(TreeTemplate.Span span : canopy.template.spans()) {
         int bottom = canopy.templateBase + span.bottom();
         int spanTop = Math.min(worldHeight - 1, canopy.templateBase + span.top());
         if (spanTop > cursor) {
            if (bottom > cursor) {
               int submerged = Math.min(bottom, fluidTop);
               if (fluid != null && submerged > cursor) {
                  this.addWater(column, cursor, submerged, biome, fluidTop);
                  cursor = submerged;
               }

               if (bottom > cursor) {
                  column.add(cursor, bottom, this.air, biome);
                  cursor = bottom;
               }
            }

            column.add(cursor, spanTop, span.state(), biome);
            cursor = spanTop;
         }
      }

      if (snowCapped && cursor > top && cursor + 1 < worldHeight) {
         column.add(cursor, cursor + 1, this.snow, biome);
         ++cursor;
      }

      return cursor;
   }
}
