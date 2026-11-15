package me.cortex.voxy.seedgen.sample;

public enum SampleQuality {
   DRAFT,
   STANDARD,
   EXACT;

   public SurfaceDensity density() {
      return this == EXACT ? SurfaceDensity.FULL : SurfaceDensity.TERRAIN;
   }

   public static SampleQuality forDetailLevel(byte detailLevel) {
      return STANDARD;
   }
}
