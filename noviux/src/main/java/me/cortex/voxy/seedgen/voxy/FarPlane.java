package me.cortex.voxy.seedgen.voxy;

public final class FarPlane {
   public static final float VOXY_OWN = 48000.0F;
   private static final float MARGIN = 1024.0F;
   private static volatile float blocks = 48000.0F;
   private static volatile double fromDistance;
   private static volatile double fromRings;

   private FarPlane() {
   }

   public static float blocks() {
      return blocks;
   }

   public static boolean moved() {
      return blocks > 48000.0F;
   }

   static void admitDistance(double reachBlocks) {
      fromDistance = reachBlocks;
      settle();
   }

   static void admitRings(double reachBlocks) {
      fromRings = reachBlocks;
      settle();
   }

   private static void settle() {
      blocks = (float)Math.max(48000.0D, Math.max(fromDistance, fromRings) + 1024.0D);
   }

   static double visibleChunks() {
      return (double)(blocks - 1024.0F) / 16.0D;
   }
}
