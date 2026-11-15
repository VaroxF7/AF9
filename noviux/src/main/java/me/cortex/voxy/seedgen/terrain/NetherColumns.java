package me.cortex.voxy.seedgen.terrain;

import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public final class NetherColumns {
   private static final int SKY_LIGHT = 0;
   private static final int LAVA_LIGHT = 15;
   private static final int AMBIENT_LIGHT = 0;
   private static final int LAVA_LEVEL = 32;
   private static final int MAX_RUNS = 20;
   private static final AtomicLong COLUMNS = new AtomicLong();
   private static final AtomicLong RUNS = new AtomicLong();
   private static final AtomicLong SAMPLES = new AtomicLong();

   private NetherColumns() {
   }

   public static String summary() {
      long columns = Math.max(1L, COLUMNS.get());
      return String.format("nether: %d columns, %.1f runs, %.1f samples each", COLUMNS.get(), (double)RUNS.get() / (double)columns, (double)SAMPLES.get() / (double)columns);
   }

   public static void build(ColumnSpans column, SeedColumnSampler sampler, NetherColumns.Profile profile, NetherGround ground, NetherBiomes biome, NetherFeatures.Cover cover, NetherColumns.BlockWrapping blocks, TerrainSettings settings, long seed, int worldX, int worldZ, int minY, int maxY, NetherColumns.Palette palette, BlockState air, BlockState lava, BlockState bedrock, BlockState basalt, BlockState fire, BlockState brick, NetherColumns.ReadGround read, NetherFeatures.ReadTrees readTrees, TreeTemplate.Column built, int builtBase) {
      COLUMNS.incrementAndGet();
      march(sampler, profile, worldX, worldZ, minY, maxY);
      boolean found;
      if (built != null) {
         cover.clear();
         cover.spans = built;
         cover.base = builtBase;
         found = true;
      } else {
         found = NetherFeatures.sample(seed, sampler, ground, biome, worldX, worldZ, cover, settings.trees(), settings.structures(), readTrees);
      }

      boolean covered = found && (cover.spans != null || cover.fortress != null || cover.canopy != null || cover.shape != NetherFeatures.Shape.NONE);
      int coverBottom = covered ? cover.base : Integer.MAX_VALUE;
      if (covered && cover.spans == null && cover.canopy != null) {
         coverBottom = cover.canopy.trunk ? cover.canopy.trunkTop - 1 : cover.canopy.leafBottom;
      }

      int coverTop = !covered ? Integer.MIN_VALUE : (cover.spans != null ? cover.base + cover.spans.top() : (cover.canopy != null ? cover.canopy.leafTop : cover.shapeTop));
      boolean supported = cover.fortress != null && NetherFortressShapes.supportsAt(cover.fortress, worldX, worldZ);
      if (supported) {
         coverBottom = openRunFloor(profile, coverBottom);
      }

      for(int run = 0; run < profile.count; ++run) {
         int fromY = profile.bounds[run];
         int toY = profile.bounds[run + 1];
         if (toY > fromY) {
            RUNS.incrementAndGet();
            if (profile.solidRun(run)) {
               emitSolid(column, profile, fromY, toY, minY, maxY, palette, bedrock, read, worldX, worldZ);
            } else {
               int floor = fromY;
               if (settings.foliage() && run > 0 && profile.solidRun(run - 1)) {
                  BlockState[] plant = FoliageCover.at(seed, worldX, fromY, worldZ, palette.floor(), BiomeTrees.foliageFor(palette.biome()));
                  if (plant != null) {
                     for(BlockState state : plant) {
                        if (floor >= toY) {
                           break;
                        }

                        column.add(floor - minY, floor + 1 - minY, blocks.wrap(state), palette.biome(), lightAt(floor), 0);
                        ++floor;
                     }
                  }
               }

               if (covered && coverTop > floor && coverBottom < toY) {
                  emitOpen(column, profile, floor, Math.max(floor, coverBottom), minY, palette, air, lava);
                  int cursor = emitCover(column, cover, profile, supported, Math.max(floor, coverBottom), Math.min(toY, coverTop), minY, palette, air, blocks, basalt, fire, brick, worldX, worldZ);
                  emitOpen(column, profile, cursor, toY, minY, palette, air, lava);
               } else {
                  emitOpen(column, profile, floor, toY, minY, palette, air, lava);
               }
            }
         }
      }

   }

   static int floorOf(SeedColumnSampler sampler, NetherColumns.Profile profile, int worldX, int worldZ, int minY, int maxY) {
      march(sampler, profile, worldX, worldZ, minY, maxY);

      for(int run = profile.count - 2; run >= 0; --run) {
         if (profile.solidRun(run)) {
            int top = profile.bounds[run + 1] - 1;
            return top < 32 ? Integer.MIN_VALUE : top;
         }
      }

      return Integer.MIN_VALUE;
   }

   private static int emitCover(ColumnSpans column, NetherFeatures.Cover cover, NetherColumns.Profile profile, boolean supported, int fromY, int toY, int minY, NetherColumns.Palette palette, BlockState air, NetherColumns.BlockWrapping blocks, BlockState basalt, BlockState fire, BlockState brick, int worldX, int worldZ) {
      if (cover.fortress != null) {
         return NetherFortressShapes.emit(column, cover.fortress, supported, worldX, worldZ, fromY, toY, minY, brick, air, palette.biome(), lightAt(fromY), 0);
      } else if (cover.shape != NetherFeatures.Shape.NONE) {
         if (toY <= fromY) {
            return fromY;
         } else {
            boolean isFire = cover.shape == NetherFeatures.Shape.FIRE;
            column.add(fromY - minY, toY - minY, isFire ? fire : basalt, palette.biome(), isFire ? 15 : lightAt(fromY), 0);
            return toY;
         }
      } else if (cover.spans == null) {
         TreeCover.Canopy tree = cover.canopy;
         if (tree != null && tree.species != null) {
            int cursor = fromY;
            if (tree.trunk) {
               int trunkTop = Math.min(toY, tree.trunkTop);
               if (trunkTop > fromY) {
                  column.add(fromY - minY, trunkTop - minY, blocks.wrap(tree.species.log()), palette.biome(), lightAt(fromY), 0);
                  cursor = trunkTop;
               }
            }

            int leafBottom = Math.max(cursor, tree.leafBottom);
            int leafTop = Math.min(toY, tree.leafTop);
            if (leafTop > leafBottom) {
               if (leafBottom > cursor) {
                  column.add(cursor - minY, leafBottom - minY, air, palette.biome(), lightAt(cursor), 0);
               }

               column.add(leafBottom - minY, leafTop - minY, blocks.wrap(tree.species.leaves()), palette.biome(), lightAt(leafBottom), 0);
               cursor = leafTop;
            }

            return cursor;
         } else {
            return fromY;
         }
      } else {
         int cursor = fromY;

         for(TreeTemplate.Span span : cover.spans.spans()) {
            int spanBottom = Math.max(cursor, cover.base + span.bottom());
            int spanTop = Math.min(toY, cover.base + span.top());
            if (spanTop > spanBottom) {
               if (spanBottom > cursor) {
                  column.add(cursor - minY, spanBottom - minY, air, palette.biome(), lightAt(cursor), 0);
               }

               column.add(spanBottom - minY, spanTop - minY, blocks.wrap(span.state()), palette.biome(), lightAt(spanBottom), 0);
               cursor = spanTop;
            }
         }

         return cursor;
      }
   }

   private static void march(SeedColumnSampler sampler, NetherColumns.Profile profile, int worldX, int worldZ, int minY, int maxY) {
      int step = sampler.cellHeight();
      int top = maxY - 1;
      boolean solid = sampler.solidAt(worldX, minY, worldZ);
      profile.startsSolid = solid;
      profile.count = 0;
      profile.bounds[0] = minY;
      int samples = 1;

      int next;
      for(int y = minY; y < top && profile.count < 19; y = next) {
         next = Math.min(y + step, top);
         boolean nextSolid = sampler.solidAt(worldX, next, worldZ);
         ++samples;
         if (nextSolid != solid) {
            profile.bounds[++profile.count] = crossing(sampler, worldX, worldZ, y, next, solid);
            samples += crossingSamples(step);
            solid = nextSolid;
         }
      }

      profile.bounds[++profile.count] = maxY;
      SAMPLES.addAndGet((long)samples);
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

   private static int crossingSamples(int step) {
      return 32 - Integer.numberOfLeadingZeros(Math.max(1, step - 1));
   }

   private static void emitOpen(ColumnSpans column, NetherColumns.Profile profile, int fromY, int toY, int minY, NetherColumns.Palette palette, BlockState air, BlockState lava) {
      if (toY > fromY) {
         int lavaTop = Math.min(toY, 32);
         if (lavaTop > fromY) {
            column.add(fromY - minY, lavaTop - minY, lava, palette.biome(), 15, 0);
         }

         if (toY > lavaTop) {
            int airBottom = Math.max(fromY, lavaTop);
            column.add(airBottom - minY, toY - minY, air, palette.biome(), lightAt(airBottom), 0);
         }

      }
   }

   private static void emitSolid(ColumnSpans column, NetherColumns.Profile profile, int fromY, int toY, int minY, int maxY, NetherColumns.Palette palette, BlockState bedrock, NetherColumns.ReadGround read, int worldX, int worldZ) {
      BlockState underside = palette.ceiling();
      BlockState inside = palette.filler();
      BlockState top = palette.floor();
      if (read != null) {
         int thickness = toY - fromY;
         int fluidTop = toY < 32 ? 32 : Integer.MIN_VALUE;
         underside = read.at(worldX, fromY, worldZ, thickness, 1, Integer.MIN_VALUE);
         inside = read.at(worldX, Math.max(fromY, toY - 2), worldZ, 2, Math.max(1, thickness - 1), fluidTop);
         top = read.at(worldX, toY - 1, worldZ, 1, thickness, fluidTop);
      }

      column.add(fromY - minY, fromY + 1 - minY, fromY == minY ? bedrock : underside, palette.biome(), lightAt(fromY), 0);
      int var16 = fromY + 1;
      int skinTop = Math.max(var16, toY - 1);
      if (skinTop > var16) {
         column.add(var16 - minY, skinTop - minY, inside, palette.biome(), lightAt(var16), 0);
         var16 = skinTop;
      }

      if (toY > var16) {
         column.add(var16 - minY, toY - minY, toY == maxY ? bedrock : top, palette.biome(), lightAt(var16), 0);
      }

   }

   private static int openRunFloor(NetherColumns.Profile profile, int blockY) {
      for(int run = 0; run < profile.count; ++run) {
         if (!profile.solidRun(run) && blockY > profile.bounds[run] && blockY <= profile.bounds[run + 1]) {
            return profile.bounds[run];
         }
      }

      return blockY;
   }

   private static int lightAt(int blockY) {
      int distance = Math.abs(blockY - 32);
      return distance >= 15 ? 0 : 15 - distance;
   }

   public interface BlockWrapping {
      BlockState wrap(BlockState var1);
   }

   public static record Palette(BlockState floor, BlockState ceiling, BlockState filler, Holder<Biome> biome) {
   }

   public static final class Profile {
      private final int[] bounds = new int[21];
      private int count;
      private boolean startsSolid;

      private boolean solidRun(int index) {
         return this.startsSolid == ((index & 1) == 0);
      }
   }

   public static final class ReadGround {
      public BiomeSurfaces.Rule rule;
      public Holder<Biome> biome;
      public NetherColumns.BlockWrapping blocks;
      public BlockState fallback;

      private BlockState at(int worldX, int y, int worldZ, int above, int below, int fluidTop) {
         BlockState state = this.rule.blockAt(this.biome, worldX, y, worldZ, above, below, fluidTop);
         return state == null ? this.fallback : this.blocks.wrap(state);
      }
   }
}
