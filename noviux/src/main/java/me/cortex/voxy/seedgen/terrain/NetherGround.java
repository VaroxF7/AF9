package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SeedColumnSampler;

public final class NetherGround {
   public static final int NONE = Integer.MIN_VALUE;
   private static final int SIZE = 1024;
   private static final int MASK = 1023;
   private final SeedColumnSampler sampler;
   private final NetherColumns.Profile scratch = new NetherColumns.Profile();
   private final int minY;
   private final int maxY;
   private final long[] keys = new long[1024];
   private final int[] heights = new int[1024];
   private boolean primed;
   private final NetherFeatures.Complexes complexes;

   public NetherGround(SeedColumnSampler sampler, int minY, int maxY, NetherFeatures.Complexes complexes) {
      this.sampler = sampler;
      this.minY = minY;
      this.maxY = maxY;
      this.complexes = complexes;
   }

   NetherFeatures.Complexes complexes() {
      return this.complexes;
   }

   public int floorAt(int blockX, int blockZ) {
      long key = (long)blockX << 32 ^ (long)blockZ & 4294967295L;
      int slot = mix(key) & 1023;
      if (this.primed && this.keys[slot] == key) {
         return this.heights[slot];
      } else {
         int height = NetherColumns.floorOf(this.sampler, this.scratch, blockX, blockZ, this.minY, this.maxY);
         this.keys[slot] = key;
         this.heights[slot] = height;
         this.primed = true;
         return height;
      }
   }

   private static int mix(long key) {
      long h = key * -49064778989728563L;
      h ^= h >>> 32;
      h *= -4265267296055464877L;
      return (int)(h ^ h >>> 32);
   }
}
