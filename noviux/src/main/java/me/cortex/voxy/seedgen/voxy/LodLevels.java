package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.client.config.VoxyConfig;
import net.minecraft.util.Mth;

final class LodLevels {
   static final int MAX_LEVEL = 4;
   static final int COARSEST_LEVEL = 15;
   private static final int SECTION_BLOCKS = 32;
   private static final double SILHOUETTE = 1.5D;
   private static final double DEFAULT_SUBDIVISION = 64.0D;

   private LodLevels() {
   }

   static int levelAt(double blocksAway) {
      return levelAt(blocksAway, ViewDetail.focalPixels());
   }

   static int levelAt(double blocksAway, double focal) {
      return Mth.clamp(rawLevelAt(blocksAway, focal), 0, 4);
   }

   private static int rawLevelAt(double blocksAway, double focal) {
      double reach = reachOfLevelZero(focal);
      return !(reach <= 0.0D) && !(blocksAway <= 0.0D) ? (int)Math.floor(Math.log(blocksAway / reach) / Math.log(2.0D)) : 0;
   }

   static double renderReach() {
      try {
         return (double)VoxyConfig.CONFIG.sectionRenderDistance * 16.0D * 32.0D;
      } catch (LinkageError | RuntimeException var1) {
         return 0.0D;
      }
   }

   static double reachOf(int level) {
      return reachOfLevelZero(ViewDetail.focalPixels()) * (double)(1 << Mth.clamp(level, 0, 4));
   }

   static double reachOfLevelZero() {
      return reachOfLevelZero(ViewDetail.focalPixels());
   }

   static double restingReachOfLevelZero() {
      double resting = ViewDetail.restingFocalPixels();
      return reachOfLevelZero(resting > 0.0D ? resting : ViewDetail.focalPixels());
   }

   private static double reachOfLevelZero(double focal) {
      double subdivision = subdivisionPixels();
      return !(focal <= 0.0D) && !(subdivision <= 0.0D) ? 32.0D * focal * 1.5D / subdivision : 0.0D;
   }

   private static double subdivisionPixels() {
      try {
         return (double)VoxyConfig.CONFIG.baseSubDivisionSize();
      } catch (LinkageError | RuntimeException var1) {
         return 64.0D;
      }
   }
}
