package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SeedColumnSampler;

public final class EndGround {
   private static final int SIZE = 1024;
   private static final int MASK = 1023;
   public static final int VOID = Integer.MIN_VALUE;
   private final SeedColumnSampler sampler;
   private final int minY;
   private final boolean stacked;
   private final long[] keys = new long[1024];
   private final int[] heights = new int[1024];
   private boolean primed;
   private final EndFeatures.Cities cities;

   public EndGround(SeedColumnSampler sampler, int minY, EndFeatures.Cities cities, boolean stacked) {
      this.sampler = sampler;
      this.minY = minY;
      this.cities = cities;
      this.stacked = stacked;
   }

   EndFeatures.Cities cities() {
      return this.cities;
   }

   public int surfaceAt(int blockX, int blockZ) {
      long key = (long)blockX << 32 ^ (long)blockZ & 4294967295L;
      int slot = mix(key) & 1023;
      if (this.primed && this.keys[slot] == key) {
         return this.heights[slot];
      } else {
         int height = this.solve(blockX, blockZ);
         this.keys[slot] = key;
         this.heights[slot] = height;
         this.primed = true;
         return height;
      }
   }

   private int solve(int blockX, int blockZ) {
      if (this.stacked) {
         int top = this.sampler.floatingSurfaceHeight(blockX, blockZ);
         return top < this.minY ? Integer.MIN_VALUE : top;
      } else {
         double islandValue = this.sampler.endIslandValue(blockX, blockZ);
         if (islandValue <= -0.84365D) {
            return Integer.MIN_VALUE;
         } else {
            int top = this.sampler.floatingSurfaceHeight(blockX, blockZ, EndColumns.scanCeilingFor(islandValue));
            return top < this.minY ? Integer.MIN_VALUE : top;
         }
      }
   }

   private static int mix(long key) {
      long h = key * -49064778989728563L;
      h ^= h >>> 32;
      h *= -4265267296055464877L;
      return (int)(h ^ h >>> 32);
   }
}
