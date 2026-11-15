package me.cortex.voxy.seedgen.sample;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

public final class SeedHeightSampler {
   private static final double SOLID_THRESHOLD = 0.0D;
   public static final int PRELIMINARY_MARGIN = Integer.getInteger("voxyseedgen.surfaceMargin", 16);
   private static final int MARGIN_CELLS = 2;
   private static final double PRELIMINARY_THRESHOLD = 0.390625D;
   private static final boolean SOLVE_CROSSING = "true".equalsIgnoreCase(System.getProperty("voxyseedgen.solveCrossing", "false"));
   static final int ESTIMATE_SPACING = 4;
   private static final int ESTIMATE_SLOTS = 4096;
   private final int[] estimateX = new int[4096];
   private final int[] estimateZ = new int[4096];
   private final int[] estimates = new int[4096];
   private final boolean[] estimateKnown = new boolean[4096];
   private final DensityFunction surfaceDensity;
   private final DensityFunction uncutDensity;
   private final DensityFunction preliminarySurfaceLevel;
   private final MutableFunctionContext ctx = new MutableFunctionContext();
   private final int minY;
   private final int maxY;
   private final int cellHeight;
   private final int seaLevel;
   private final int margin;
   private final int descentSanityGap;
   private final boolean cavesInDensity;
   private final int coarseStep;
   private TerrainLayers layers;
   long evaluations;
   long estimatesTaken;
   boolean ownEstimateWhenAlone;
   private static final boolean OWN_ESTIMATE = !"false".equalsIgnoreCase(System.getProperty("voxyseedgen.ownEstimate", "true"));
   private static final boolean NEEDS_EXACT_DENSITY = SurfaceCrossingCheck.ENABLED || SOLVE_CROSSING;

   private SeedHeightSampler(DensityFunction surfaceDensity, DensityFunction uncutDensity, NoiseRouter router, NoiseSettings noise, int seaLevel, int preliminaryCellHeight, boolean cavesInDensity) {
      this.ownEstimateWhenAlone = OWN_ESTIMATE;
      this.surfaceDensity = surfaceDensity;
      this.uncutDensity = uncutDensity;
      this.preliminarySurfaceLevel = router.initialDensityWithoutJaggedness();
      this.minY = noise.minY();
      this.maxY = noise.minY() + noise.height();
      this.cellHeight = noise.getCellHeight();
      this.seaLevel = seaLevel;
      this.margin = uncutDensity != null ? Math.max(PRELIMINARY_MARGIN / 2, preliminaryCellHeight) : Math.max(PRELIMINARY_MARGIN, preliminaryCellHeight * 2);
      this.descentSanityGap = Math.max(PRELIMINARY_MARGIN, preliminaryCellHeight);
      this.cavesInDensity = cavesInDensity;
      this.coarseStep = cavesInDensity ? Math.max(this.cellHeight, preliminaryCellHeight) : this.cellHeight;
   }

   public static SeedHeightSampler of(LodNoiseContext context, SurfaceDensity choice) {
      boolean cavesInDensity = choice == SurfaceDensity.TERRAIN && !context.hasTerrainDensity();
      DensityFunction uncut = choice == SurfaceDensity.TERRAIN ? context.uncutTerrainDensity() : null;
      return new SeedHeightSampler(context.densityFor(choice), uncut, context.router(), context.noiseSettings(), context.seaLevel(), context.preliminaryCellHeight(), cavesInDensity);
   }

   public static SeedHeightSampler of(LodNoiseContext context) {
      return of(context, SurfaceDensity.TERRAIN);
   }

   public static SeedHeightSampler create(RandomState randomState, NoiseGeneratorSettings settings) {
      return of(LodNoiseContext.create(randomState, settings));
   }

   public int preliminaryHeight(int x, int z) {
      ++this.estimatesTaken;

      for(int y = this.maxY; y >= this.minY; y -= this.cellHeight) {
         this.ctx.set(x, y, z);
         if (this.preliminarySurfaceLevel.compute(this.ctx) > 0.390625D) {
            return Mth.clamp(y, this.minY, this.maxY - 1);
         }
      }

      return this.maxY - 1;
   }

   public int surfaceHeight(int x, int z) {
      return this.surfaceHeight(x, z, false);
   }

   public int surfaceHeight(int x, int z, boolean alone) {
      if (this.layers != null) {
         return this.layeredTop(x, z, this.cellHeight, this.preliminaryHeight(x, z));
      } else if (this.cavesInDensity) {
         return this.surfaceHeightFull(x, z);
      } else {
         int cornerX = x & -4;
         int cornerZ = z & -4;
         int e00 = this.estimateAt(cornerX, cornerZ);
         int estimate;
         int highestEstimate;
         if (alone && this.ownEstimateWhenAlone && cornerX == x && cornerZ == z) {
            estimate = e00;
            highestEstimate = e00;
         } else {
            int e10 = this.estimateAt(cornerX + 4, cornerZ);
            int e01 = this.estimateAt(cornerX, cornerZ + 4);
            int e11 = this.estimateAt(cornerX + 4, cornerZ + 4);
            estimate = Math.min(Math.min(e00, e10), Math.min(e01, e11));
            highestEstimate = Math.max(Math.max(e00, e10), Math.max(e01, e11));
         }

         int surface = this.searchedSurface(x, z, estimate, highestEstimate, this.margin);
         SearchCost.endColumn();
         if (MarginCheck.sampleThisColumn()) {
            this.checkSurface(x, z, estimate, highestEstimate, surface);
         }

         return surface;
      }
   }

   void useLayers(TerrainLayers layers) {
      this.layers = this.cavesInDensity ? null : layers;
   }

   public boolean layered() {
      return this.layers != null;
   }

   public int layeredSurface(int x, int z, int step) {
      return this.layeredTop(x, z, step, this.preliminaryHeight(x, z));
   }

   public int layeredColumn(int x, int z, int step, int[] runs) {
      int estimate = this.preliminaryHeight(x, z);
      int runTop = this.layeredTop(x, z, step, estimate);
      if (runTop < this.minY) {
         return 0;
      } else {
         int floor = Math.max(this.minY, estimate - this.layers.reachDown());
         int capacity = runs.length / 2;
         int count = 0;

         do {
            int bottom = count + 1 < capacity ? this.runBottom(x, z, runTop, step, floor) : this.minY;
            runs[2 * count] = bottom;
            runs[2 * count + 1] = runTop;
            ++count;
            if (bottom <= this.minY) {
               return count;
            }

            runTop = this.topBelow(x, z, bottom - 1, step);
         } while(runTop >= this.minY);

         return count;
      }
   }

   private int layeredTop(int x, int z, int step, int estimate) {
      int top = this.maxY - 1;
      int start = this.alignedAtOrBelow(Math.min(top, estimate + this.layers.reachUp()), step);
      int air = Integer.MIN_VALUE;

      for(int y = start; y >= this.minY; y -= step) {
         if (this.densityAt(this.surfaceDensity, x, y, z) > 0.0D) {
            if (air != Integer.MIN_VALUE) {
               return this.binarySearchSurface(this.surfaceDensity, x, z, y, air);
            }

            int above;
            for(int solid = y; solid < top; solid = above) {
               above = Math.min(top, solid + step);
               if (!this.isSolid(this.surfaceDensity, x, above, z)) {
                  return this.binarySearchSurface(this.surfaceDensity, x, z, solid, above);
               }
            }

            return top;
         }

         air = y;
      }

      return this.minY - 1;
   }

   private int runBottom(int x, int z, int runTop, int step, int floor) {
      int solid = runTop;

      for(int y = this.alignedAtOrBelow(runTop - 1, step); y >= floor; y -= step) {
         if (!this.isSolid(this.surfaceDensity, x, y, z)) {
            return this.binarySearchSlabBottom(x, z, y, solid);
         }

         solid = y;
      }

      return this.minY;
   }

   private int topBelow(int x, int z, int airY, int step) {
      int air = airY;

      for(int y = this.alignedAtOrBelow(airY - 1, step); y >= this.minY; y -= step) {
         if (this.densityAt(this.surfaceDensity, x, y, z) > 0.0D) {
            return this.binarySearchSurface(this.surfaceDensity, x, z, y, air);
         }

         air = y;
      }

      return this.minY - 1;
   }

   private int alignedAtOrBelow(int y, int step) {
      return this.minY + Math.floorDiv(y - this.minY, step) * step;
   }

   private int searchedSurface(int x, int z, int estimate, int highestEstimate, int margin) {
      int start = Math.min(this.maxY - 1, -Math.floorDiv(-(highestEstimate + margin), this.cellHeight) * this.cellHeight);
      return this.uncutDensity == null ? this.seededSurface(this.surfaceDensity, x, z, start, estimate) : this.cutSurface(x, z, this.seededSurface(this.uncutDensity, x, z, start, estimate));
   }

   private int seededSurface(DensityFunction field, int x, int z, int start, int estimate) {
      int top = start;

      double density;
      for(density = this.densityAt(field, x, start, z); top < this.maxY - 1 && density > 0.0D; density = this.densityAt(field, x, top, z)) {
         SearchCost.countClimb();
         top = Math.min(this.maxY - 1, top + this.cellHeight);
      }

      int surface = this.surfaceHeightFrom(field, x, z, top, density, top + 1);
      if (surface < estimate - this.descentSanityGap) {
         surface = this.surfaceHeightFull(field, x, z);
      }

      return surface;
   }

   private int cutSurface(int x, int z, int uncut) {
      if (uncut >= this.minY && !(this.densityAt(this.surfaceDensity, x, uncut, z) > 0.0D)) {
         int below = Math.floorDiv(uncut, this.cellHeight) * this.cellHeight;
         if (below == uncut) {
            below -= this.cellHeight;
         }

         return this.surfaceHeightFrom(this.surfaceDensity, x, z, Math.max(below, this.minY), Double.NaN, uncut);
      } else {
         return uncut;
      }
   }

   private void checkSurface(int x, int z, int estimate, int highestEstimate, int surface) {
      int exact = this.exactSurface(x, z);
      int start = Math.min(this.maxY - 1, -Math.floorDiv(-(highestEstimate + this.margin), this.cellHeight) * this.cellHeight);
      int oldSearch = this.uncutDensity == null ? surface : this.seededSurface(this.surfaceDensity, x, z, start, estimate);
      MarginCheck.record(x, z, exact, surface, oldSearch, this.surfaceHeightFull(this.surfaceDensity, x, z), this.searchedSurface(x, z, estimate, highestEstimate, 0), this.searchedSurface(x, z, estimate, highestEstimate, this.margin / 2), estimate, highestEstimate);
   }

   int exactSurface(int x, int z) {
      for(int y = this.maxY - 1; y >= this.minY; --y) {
         if (this.isSolid(this.surfaceDensity, x, y, z)) {
            return y;
         }
      }

      return this.minY - 1;
   }

   private int estimateAt(int cornerX, int cornerZ) {
      int slot = cornerX >> 2 & 63 | (cornerZ >> 2 & 63) << 6;
      if (this.estimateKnown[slot] && this.estimateX[slot] == cornerX && this.estimateZ[slot] == cornerZ) {
         return this.estimates[slot];
      } else {
         int estimate = this.preliminaryHeight(cornerX, cornerZ);
         this.estimateX[slot] = cornerX;
         this.estimateZ[slot] = cornerZ;
         this.estimates[slot] = estimate;
         this.estimateKnown[slot] = true;
         return estimate;
      }
   }

   public int surfaceHeightFull(int x, int z) {
      return this.surfaceHeightFull(this.surfaceDensity, x, z);
   }

   private int surfaceHeightFull(DensityFunction field, int x, int z) {
      if (this.coarseStep <= this.cellHeight) {
         return this.surfaceHeightFrom(field, x, z, this.maxY - 1, Double.NaN, this.maxY);
      } else {
         for(int y = this.maxY - 1; y > this.minY; y -= this.coarseStep) {
            if (this.densityAt(field, x, y, z) > 0.0D) {
               int restart = Math.min(this.maxY - 1, y + this.coarseStep);
               return this.surfaceHeightFrom(field, x, z, restart, Double.NaN, restart + 1);
            }

            SearchCost.countDescent();
         }

         return this.surfaceHeightFrom(field, x, z, this.minY, Double.NaN, this.minY + 1);
      }
   }

   public int surfaceHeightBelow(int x, int z, int ceilingY) {
      int top = this.maxY - 1;
      int wanted = Math.min(ceilingY, top);
      int start = Math.max(top - (top - wanted + this.cellHeight - 1) / this.cellHeight * this.cellHeight, this.minY);
      return this.surfaceHeightFrom(this.surfaceDensity, x, z, start, Double.NaN, start + 1);
   }

   private int surfaceHeightFrom(DensityFunction field, int x, int z, int startY, double startDensity, int airAbove) {
      int air = airAbove;
      int y = startY;
      double airDensity = Double.NaN;
      double known = startDensity;

      while(true) {
         double density = Double.isNaN(known) ? this.densityAt(field, x, y, z) : known;
         known = Double.NaN;
         if (density > 0.0D) {
            if (SurfaceCrossingCheck.ENABLED && !Double.isNaN(airDensity) && air - y > 1) {
               SurfaceCrossingCheck.record(y, air, density, airDensity, 0.0D, this.binarySearchSurface(field, x, z, y, air));
            }

            if (SOLVE_CROSSING && !Double.isNaN(airDensity) && air - y > 1) {
               return solvedSurface(y, air, density, airDensity);
            }

            return this.binarySearchSurface(field, x, z, y, air);
         }

         air = y;
         airDensity = density;
         if (y == this.minY) {
            return this.minY - 1;
         }

         SearchCost.countDescent();
         y = Math.max(this.minY, y - this.cellHeight);
      }
   }

   private static int solvedSurface(int solidY, int airY, double solidDensity, double airDensity) {
      double span = solidDensity - airDensity;
      if (span <= 0.0D) {
         return solidY;
      } else {
         double fraction = (solidDensity - 0.0D) / span;
         return solidY + (int)Math.floor(fraction * (double)(airY - solidY));
      }
   }

   private int binarySearchSurface(DensityFunction field, int x, int z, int solidY, int airY) {
      int solid = solidY;
      int air = airY;

      while(air - solid > 1) {
         int mid = solid + (air - solid) / 2;
         if (this.isSolid(field, x, mid, z)) {
            solid = mid;
         } else {
            air = mid;
         }
      }

      return solid;
   }

   public int slabBottom(int x, int z, int topY) {
      int solid = topY;

      for(int y = topY; y > this.minY; solid = y) {
         y = Math.max(this.minY, y - this.cellHeight);
         if (!this.isSolid(this.surfaceDensity, x, y, z)) {
            return this.binarySearchSlabBottom(x, z, y, solid);
         }
      }

      return this.minY;
   }

   private int binarySearchSlabBottom(int x, int z, int airY, int solidY) {
      int air = airY;
      int solid = solidY;

      while(solid - air > 1) {
         int mid = air + (solid - air) / 2;
         if (this.isSolid(this.surfaceDensity, x, mid, z)) {
            solid = mid;
         } else {
            air = mid;
         }
      }

      return solid;
   }

   public boolean solidAt(int x, int y, int z) {
      return this.isSolid(this.surfaceDensity, x, y, z);
   }

   private double densityAt(DensityFunction field, int x, int y, int z) {
      SearchCost.countEvaluation();
      ++this.evaluations;
      this.ctx.set(x, y, z);
      if (NEEDS_EXACT_DENSITY) {
         return field.compute(this.ctx);
      } else {
         return CompiledField.solid(field, this.ctx) ? 1.0D : -1.0D;
      }
   }

   private boolean isSolid(DensityFunction field, int x, int y, int z) {
      ++this.evaluations;
      this.ctx.set(x, y, z);
      return CompiledField.solid(field, this.ctx);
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

   public int cellHeight() {
      return this.cellHeight;
   }
}
