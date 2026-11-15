package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SeedColumnSampler;

public enum EndBiomes {
   THE_END,
   HIGHLANDS,
   MIDLANDS,
   BARRENS,
   SMALL_ISLANDS;

   private static final long CENTRE_SECTION_RADIUS_SQUARED = 4096L;

   public static EndBiomes at(SeedColumnSampler sampler, int blockX, int blockZ) {
      int sectionX = blockX >> 4;
      int sectionZ = blockZ >> 4;
      if ((long)sectionX * (long)sectionX + (long)sectionZ * (long)sectionZ <= 4096L) {
         return THE_END;
      } else {
         double erosion = sampler.endIslandValue((sectionX * 2 + 1) * 8, (sectionZ * 2 + 1) * 8);
         if (erosion > 0.25D) {
            return HIGHLANDS;
         } else if (erosion >= -0.0625D) {
            return MIDLANDS;
         } else {
            return erosion < -0.21875D ? SMALL_ISLANDS : BARRENS;
         }
      }
   }
}
