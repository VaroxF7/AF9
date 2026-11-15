package me.cortex.voxy.seedgen.terrain;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public final class EndColumns {
   private static final int FILLER_DEPTH = 4;
   private static final int END_LIGHT = 15;
   private static final double VOID_EPSILON = 1.0E-4D;
   private static final int SCAN_CEILING = 96;
   private static final int GRADIENT_FROM_Y = 56;
   private static final int GRADIENT_SPAN = 256;
   private static final double GRADIENT_PIVOT = 23.4375D;
   private static final double NOISE_HEADROOM = 1.5D;
   private static final int CELL_MARGIN = 4;
   private static final AtomicLong SOLID_COLUMNS = new AtomicLong();
   private static final AtomicLong CEILING_CHECKS = new AtomicLong();
   private static final AtomicLong CEILING_MISSES = new AtomicLong();
   private static final AtomicInteger CEILING_WORST = new AtomicInteger();
   private static final AtomicInteger HIGHEST_TOP = new AtomicInteger(Integer.MIN_VALUE);
   private static final AtomicInteger LOWEST_BOTTOM = new AtomicInteger(Integer.MAX_VALUE);
   private static final AtomicLong VOID_SKIPS = new AtomicLong();
   private static final AtomicLong VOID_CHECKS = new AtomicLong();
   private static final AtomicLong VOID_MISSES = new AtomicLong();
   private static final AtomicLong SECTIONS = new AtomicLong();
   private static final AtomicLong SECTIONS_SKIPPED = new AtomicLong();
   private static final int ISLAND_CELL = 8;
   private static final int MAX_STACKED_RUNS = 12;
   private static final ThreadLocal<int[]> STACKED_RUNS = ThreadLocal.withInitial(() -> new int[24]);

   static int scanCeilingFor(double islandValue) {
      double reach = islandValue + 1.5D;
      if (reach <= 0.0D) {
         return 60;
      } else {
         int ceiling = 60 + (int)Math.ceil(256.0D * reach / (23.4375D + reach));
         return Math.min(ceiling, 96);
      }
   }

   private EndColumns() {
   }

   public static String summary() {
      int highest = HIGHEST_TOP.get();
      int lowest = LOWEST_BOTTOM.get();
      return String.format("end: %d/%d sections empty, %d void skipped, %d wrong of %d checked, ceiling %d wrong of %d (worst %d blocks), islands y%s..y%s", SECTIONS_SKIPPED.get(), SECTIONS.get(), VOID_SKIPS.get(), VOID_MISSES.get(), VOID_CHECKS.get(), CEILING_MISSES.get(), CEILING_CHECKS.get(), CEILING_WORST.get(), lowest == Integer.MAX_VALUE ? "?" : Integer.toString(lowest), highest == Integer.MIN_VALUE ? "?" : Integer.toString(highest));
   }

   public static boolean sectionIsVoid(SeedColumnSampler sampler, long seed, int originX, int originZ, int spanBlocks, int columnWidth, EndSpikes spikes, EndGround ground, boolean structuresEnabled, boolean stacked) {
      SECTIONS.incrementAndGet();
      if (stacked) {
         return false;
      } else if (spikes.mayReach(originX, originZ, spanBlocks)) {
         return false;
      } else {
         double floor = -0.84365D;
         if (columnWidth >= 8) {
            for(int x = originX; x < originX + spanBlocks; x += columnWidth) {
               for(int z = originZ; z < originZ + spanBlocks; z += columnWidth) {
                  if (sampler.endIslandValue(x, z) > floor) {
                     return false;
                  }
               }
            }
         } else {
            int fromX = originX / 8;
            int toX = (originX + spanBlocks - 1) / 8;
            int fromZ = originZ / 8;
            int toZ = (originZ + spanBlocks - 1) / 8;

            for(int cellX = fromX; cellX <= toX; ++cellX) {
               for(int cellZ = fromZ; cellZ <= toZ; ++cellZ) {
                  if (sampler.endIslandValue(cellX * 8, cellZ * 8) > floor) {
                     return false;
                  }
               }
            }
         }

         if (structuresEnabled && EndFeatures.cityReaches(seed, sampler, ground, originX, originZ, spanBlocks)) {
            return false;
         } else {
            SECTIONS_SKIPPED.incrementAndGet();
            return true;
         }
      }
   }

   public static boolean build(ColumnSpans column, SeedColumnSampler sampler, long seed, int worldX, int worldZ, int minY, int maxY, BlockState endStone, BlockState obsidian, BlockState air, Holder<Biome> biome, EndSpikes spikes, EndFeatures.Cover cover, EndColumns.BlockWrapping blocks, TerrainSettings settings, EndGround ground, EndColumns.ReadBiome read, boolean stacked, TreeTemplate.Column built, int builtBase, TreeTemplate.Column painted) {
      int pillarTop = spikes.pillarTopAt(worldX, worldZ);
      if (pillarTop > minY) {
         int top = Math.min(pillarTop, maxY - 1);
         column.add(0, top - minY, obsidian, biome, 15);
         fillAir(column, top, maxY, minY, air, biome);
         return true;
      } else if (stacked) {
         return buildStacked(column, sampler, seed, worldX, worldZ, minY, maxY, endStone, air, biome, cover, blocks, settings, ground, read, built, builtBase, painted);
      } else {
         double islandValue = sampler.endIslandValue(worldX, worldZ);
         if (islandValue <= -0.84365D) {
            VOID_SKIPS.incrementAndGet();
            if ((VOID_SKIPS.get() & 1023L) == 0L) {
               VOID_CHECKS.incrementAndGet();
               if (sampler.floatingSurfaceHeight(worldX, worldZ) >= minY) {
                  VOID_MISSES.incrementAndGet();
               }
            }

            return buildOverVoid(column, sampler, seed, worldX, worldZ, minY, maxY, air, biome, cover, blocks, settings, ground, built, builtBase);
         } else {
            int topY = sampler.floatingSurfaceHeight(worldX, worldZ, scanCeilingFor(islandValue));
            if ((SOLID_COLUMNS.incrementAndGet() & 4095L) == 0L) {
               CEILING_CHECKS.incrementAndGet();
               int fromTrueCeiling = sampler.floatingSurfaceHeight(worldX, worldZ);
               if (fromTrueCeiling != topY) {
                  CEILING_MISSES.incrementAndGet();
                  CEILING_WORST.accumulateAndGet(Math.abs(fromTrueCeiling - topY), Math::max);
               }
            }

            if (topY < minY) {
               return buildOverVoid(column, sampler, seed, worldX, worldZ, minY, maxY, air, biome, cover, blocks, settings, ground, built, builtBase);
            } else {
               topY = Mth.clamp(topY, minY, maxY - 2);
               int bottomY = Mth.clamp(sampler.slabBottom(worldX, worldZ, topY), minY, topY);
               HIGHEST_TOP.accumulateAndGet(topY, Math::max);
               LOWEST_BOTTOM.accumulateAndGet(bottomY, Math::min);
               fillAir(column, minY, bottomY, minY, air, biome);
               emitSlab(column, bottomY, topY, worldX, worldZ, minY, endStone, biome, blocks, read, painted);
               int cursor = emitPainted(column, painted, topY + 1, minY, maxY, air, biome, blocks);
               boolean modded = read != null && read.biome != null;
               boolean found = standsHere(cover, built, builtBase);
               if (!found) {
                  found = EndFeatures.sample(seed, sampler, ground, worldX, worldZ, cover, settings.trees() && !modded, settings.structures()) && cover.spans != null;
               }

               if (!found && modded && settings.trees()) {
                  found = read.sampleTree(seed, worldX, worldZ, cover);
               }

               if (found) {
                  cursor = emitCover(column, cover, minY, maxY, cursor, air, blocks, biome);
               }

               fillAir(column, cursor, maxY, minY, air, biome);
               return true;
            }
         }
      }
   }

   private static boolean standsHere(EndFeatures.Cover cover, TreeTemplate.Column built, int builtBase) {
      if (built == null) {
         return false;
      } else {
         cover.clear();
         cover.spans = built;
         cover.base = builtBase;
         return true;
      }
   }

   private static void emitSlab(ColumnSpans column, int bottomY, int topY, int worldX, int worldZ, int minY, BlockState endStone, Holder<Biome> biome, EndColumns.BlockWrapping blocks, EndColumns.ReadBiome read, TreeTemplate.Column painted) {
      BlockState paintedTop = paintedAt(painted, topY, minY);
      BlockState paintedUnder = paintedAt(painted, topY - 1, minY);
      if ((read == null || read.rule == null) && paintedTop == null && paintedUnder == null) {
         column.add(bottomY - minY, topY - minY + 1, endStone, biome, 15);
      } else {
         int thickness = topY - bottomY + 1;
         BlockState top = paintedTop != null ? blocks.wrap(paintedTop) : (read != null && read.rule != null ? read.at(blocks, worldX, topY, worldZ, 1, thickness, endStone) : endStone);
         BlockState under = paintedUnder != null ? blocks.wrap(paintedUnder) : (read != null && read.rule != null ? read.at(blocks, worldX, topY - 1, worldZ, 2, Math.max(1, thickness - 1), endStone) : endStone);
         int underBottom = Math.max(bottomY, topY - 4);
         if (underBottom > bottomY) {
            column.add(bottomY - minY, underBottom - minY, endStone, biome, 15);
         }

         if (topY > underBottom) {
            column.add(underBottom - minY, topY - minY, under, biome, 15);
         }

         column.add(topY - minY, topY - minY + 1, top, biome, 15);
      }
   }

   private static int emitCanopy(ColumnSpans column, TreeCover.Canopy tree, int minY, int maxY, int cursor, BlockState air, EndColumns.BlockWrapping blocks, Holder<Biome> biome) {
      if (tree != null && tree.species != null) {
         if (tree.trunk) {
            int trunkTop = Math.min(tree.trunkTop, maxY - 1);
            if (trunkTop > cursor) {
               column.add(cursor - minY, trunkTop - minY, blocks.wrap(tree.species.log()), biome, 15);
               cursor = trunkTop;
            }
         }

         int leafBottom = Math.max(cursor, tree.leafBottom);
         int leafTop = Math.min(maxY - 1, tree.leafTop);
         if (leafTop > leafBottom) {
            fillAir(column, cursor, leafBottom, minY, air, biome);
            column.add(leafBottom - minY, leafTop - minY, blocks.wrap(tree.species.leaves()), biome, 15);
            cursor = leafTop;
         }

         return cursor;
      } else {
         return cursor;
      }
   }

   private static BlockState paintedAt(TreeTemplate.Column painted, int y, int minY) {
      if (painted == null) {
         return null;
      } else {
         int height = y - minY;

         for(TreeTemplate.Span span : painted.spans()) {
            if (height >= span.bottom() && height < span.top()) {
               return span.state();
            }
         }

         return null;
      }
   }

   static int emitPainted(ColumnSpans column, TreeTemplate.Column painted, int cursor, int minY, int maxY, BlockState air, Holder<Biome> biome, EndColumns.BlockWrapping blocks) {
      if (painted == null) {
         return cursor;
      } else {
         for(TreeTemplate.Span span : painted.spans()) {
            int bottom = span.bottom() + minY;
            int top = Math.min(maxY - 1, span.top() + minY);
            if (top > cursor) {
               if (bottom > cursor) {
                  fillAir(column, cursor, bottom, minY, air, biome);
                  cursor = bottom;
               }

               column.add(cursor - minY, top - minY, blocks.wrap(span.state()), biome, 15);
               cursor = top;
            }
         }

         return cursor;
      }
   }

   private static boolean buildStacked(ColumnSpans column, SeedColumnSampler sampler, long seed, int worldX, int worldZ, int minY, int maxY, BlockState endStone, BlockState air, Holder<Biome> biome, EndFeatures.Cover cover, EndColumns.BlockWrapping blocks, TerrainSettings settings, EndGround ground, EndColumns.ReadBiome read, TreeTemplate.Column built, int builtBase, TreeTemplate.Column painted) {
      int[] runs = (int[])STACKED_RUNS.get();
      int count = stackedRuns(sampler, worldX, worldZ, minY, maxY, runs);
      if (count == 0) {
         return buildOverVoid(column, sampler, seed, worldX, worldZ, minY, maxY, air, biome, cover, blocks, settings, ground, built, builtBase);
      } else {
         int cursor = minY;

         for(int run = 0; run < count; ++run) {
            int bottom = Math.max(cursor, runs[2 * run]);
            int topY = Math.min(runs[2 * run + 1], maxY - 2);
            if (topY >= bottom) {
               fillAir(column, cursor, bottom, minY, air, biome);
               emitSlab(column, bottom, topY, worldX, worldZ, minY, endStone, biome, blocks, read, run == count - 1 ? painted : null);
               cursor = topY + 1;
               HIGHEST_TOP.accumulateAndGet(topY, Math::max);
               LOWEST_BOTTOM.accumulateAndGet(bottom, Math::min);
            }
         }

         cursor = emitPainted(column, painted, cursor, minY, maxY, air, biome, blocks);
         boolean modded = read != null && read.biome != null;
         boolean found = standsHere(cover, built, builtBase);
         if (!found) {
            found = EndFeatures.sample(seed, sampler, ground, worldX, worldZ, cover, settings.trees() && !modded, settings.structures()) && cover.spans != null;
         }

         if (!found && modded && settings.trees()) {
            found = read.sampleTree(seed, worldX, worldZ, cover);
         }

         if (found) {
            cursor = emitCover(column, cover, minY, maxY, cursor, air, blocks, biome);
         }

         fillAir(column, cursor, maxY, minY, air, biome);
         return true;
      }
   }

   private static int stackedRuns(SeedColumnSampler sampler, int worldX, int worldZ, int minY, int maxY, int[] runs) {
      int step = Math.max(1, sampler.cellHeight());
      int top = maxY - 1;
      int count = 0;
      int y = minY;
      boolean solid = sampler.solidAt(worldX, minY, worldZ);

      int runBottom;
      int next;
      for(runBottom = minY; y < top; y = next) {
         next = Math.min(y + step, top);
         boolean nextSolid = sampler.solidAt(worldX, next, worldZ);
         if (nextSolid != solid) {
            int edge = crossing(sampler, worldX, worldZ, y, next, solid);
            if (solid) {
               count = addRun(runs, count, runBottom, edge - 1);
            } else {
               runBottom = edge;
            }

            solid = nextSolid;
         }
      }

      if (solid) {
         count = addRun(runs, count, runBottom, top);
      }

      return count;
   }

   static int stackedRunsForCheck(SeedColumnSampler sampler, int worldX, int worldZ, int minY, int maxY, int[] runs) {
      return stackedRuns(sampler, worldX, worldZ, minY, maxY, runs);
   }

   private static int addRun(int[] runs, int count, int bottom, int top) {
      if (count == 12) {
         System.arraycopy(runs, 2, runs, 0, runs.length - 2);
         --count;
      }

      runs[2 * count] = bottom;
      runs[2 * count + 1] = top;
      return count + 1;
   }

   private static int crossing(SeedColumnSampler sampler, int worldX, int worldZ, int low, int high, boolean state) {
      int below = low;
      int above = high;

      while(above - below > 1) {
         int mid = below + (above - below >> 1);
         if (sampler.solidAt(worldX, mid, worldZ) == state) {
            below = mid;
         } else {
            above = mid;
         }
      }

      return above;
   }

   private static boolean buildOverVoid(ColumnSpans column, SeedColumnSampler sampler, long seed, int worldX, int worldZ, int minY, int maxY, BlockState air, Holder<Biome> biome, EndFeatures.Cover cover, EndColumns.BlockWrapping blocks, TerrainSettings settings, EndGround ground, TreeTemplate.Column built, int builtBase) {
      int cursor = minY;
      boolean solid = false;
      if (standsHere(cover, built, builtBase) || EndFeatures.sampleOverVoid(seed, sampler, ground, worldX, worldZ, cover, settings.structures()) && cover.spans != null) {
         int after = emitCover(column, cover, minY, maxY, minY, air, blocks, biome);
         solid = after != minY;
         cursor = after;
      }

      fillAir(column, cursor, maxY, minY, air, biome);
      return solid;
   }

   private static void fillAir(ColumnSpans column, int fromY, int toY, int minY, BlockState air, Holder<Biome> biome) {
      if (toY > fromY) {
         column.add(fromY - minY, toY - minY, air, biome, 15);
      }

   }

   private static int emitCover(ColumnSpans column, EndFeatures.Cover cover, int minY, int maxY, int cursor, BlockState air, EndColumns.BlockWrapping blocks, Holder<Biome> biome) {
      if (cover.spans == null) {
         return emitCanopy(column, cover.canopy, minY, maxY, cursor, air, blocks, biome);
      } else {
         for(TreeTemplate.Span span : cover.spans.spans()) {
            int spanBottom = Math.max(cursor, cover.base + span.bottom());
            int spanTop = Math.min(maxY - 1, cover.base + span.top());
            if (spanTop > spanBottom) {
               fillAir(column, cursor, spanBottom, minY, air, biome);
               column.add(spanBottom - minY, spanTop - minY, blocks.wrap(span.state()), biome, 15);
               cursor = spanTop;
            }
         }

         return cursor;
      }
   }

   public interface BlockWrapping {
      BlockState wrap(BlockState var1);
   }

   public static final class ReadBiome implements TreeCover.Ground {
      private final EndGround ground;
      private final DimensionBiomes biomes;
      private final TreeCover.Canopy canopy = new TreeCover.Canopy();
      public BiomeSurfaces.Rule rule;
      public Holder<Biome> biome;

      public ReadBiome(EndGround ground, DimensionBiomes biomes) {
         this.ground = ground;
         this.biomes = biomes;
      }

      public int surfaceTopAt(int blockX, int blockZ) {
         int top = this.ground.surfaceAt(blockX, blockZ);
         return top == Integer.MIN_VALUE ? Integer.MIN_VALUE : top + 1;
      }

      public int waterTop() {
         return Integer.MIN_VALUE;
      }

      public TreeCover.Rule rulesAt(int blockX, int blockZ) {
         return BiomeTrees.ruleFor(this.biomes.at(blockX, blockZ));
      }

      private BlockState at(EndColumns.BlockWrapping blocks, int worldX, int y, int worldZ, int above, int below, BlockState fallback) {
         BlockState state = this.rule.blockAt(this.biome, worldX, y, worldZ, above, below, Integer.MIN_VALUE);
         return state == null ? fallback : blocks.wrap(state);
      }

      private boolean sampleTree(long seed, int worldX, int worldZ, EndFeatures.Cover out) {
         if (!TreeCover.sample(seed, worldX, worldZ, 0, (TreeCover.Rule)null, this, this.canopy)) {
            return false;
         } else if (this.canopy.template != null) {
            out.spans = this.canopy.template;
            out.base = this.canopy.templateBase;
            return true;
         } else if (this.canopy.species != null && this.canopy.leafTop > this.canopy.leafBottom) {
            out.canopy = this.canopy;
            return true;
         } else {
            return false;
         }
      }
   }
}
