package me.cortex.voxy.seedgen.terrain;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;

final class TreeCheck {
   private static final int SAMPLE_EVERY = Integer.getInteger("voxyseedgen.checkTrees", 0);
   private static final long REPORT_EVERY = 100000L;
   private static final int LOGGED_IN_FULL = 12;
   private static final ThreadLocal<int[]> COUNTER = ThreadLocal.withInitial(() -> new int[1]);
   private static final ThreadLocal<TreeCover.Canopy> SEARCHED = ThreadLocal.withInitial(TreeCover.Canopy::new);
   private static final AtomicLong CHECKED = new AtomicLong();
   private static final AtomicLong DIFFERENT = new AtomicLong();
   private static final AtomicInteger LOGGED = new AtomicInteger();
   private static final long ICE_REPORT_EVERY = 10000L;
   private static final AtomicLong ICE_CHECKED = new AtomicLong();
   private static final AtomicLong ICE_DIFFERENT = new AtomicLong();

   private TreeCheck() {
   }

   static boolean sampleThisColumn() {
      if (SAMPLE_EVERY <= 0) {
         return false;
      } else {
         int[] counter = (int[])COUNTER.get();
         int var10002 = counter[0]++;
         return counter[0] % SAMPLE_EVERY == 0;
      }
   }

   static TreeCover.Canopy searched() {
      return (TreeCover.Canopy)SEARCHED.get();
   }

   static void record(int blockX, int blockZ, TreeCover.Canopy placed, TreeCover.Canopy searched) {
      if (!looksTheSame(placed, searched)) {
         DIFFERENT.incrementAndGet();
         if (LOGGED.getAndIncrement() < 12) {
            VoxySeedGen.LOGGER.info("[trees] at {}, {}: placed {}, searched {}", new Object[]{blockX, blockZ, describe(placed), describe(searched)});
         }
      }

      long checked = CHECKED.incrementAndGet();
      if (checked % 100000L == 0L) {
         VoxySeedGen.LOGGER.info("[trees] {} columns checked against their own search | {} look different", checked, DIFFERENT.get());
      }

   }

   static void recordIce(int blockX, int blockZ, boolean found, boolean exact) {
      if (found != exact) {
         ICE_DIFFERENT.incrementAndGet();
         if (LOGGED.getAndIncrement() < 12) {
            VoxySeedGen.LOGGER.info("[ice] at {}, {}: found {}, worked out {}", new Object[]{blockX, blockZ, found, exact});
         }
      }

      long checked = ICE_CHECKED.incrementAndGet();
      if (checked % 10000L == 0L) {
         VoxySeedGen.LOGGER.info("[ice] {} columns checked against their plates worked out in full | {} differ", checked, ICE_DIFFERENT.get());
      }

   }

   private static boolean looksTheSame(TreeCover.Canopy a, TreeCover.Canopy b) {
      if (a.present != b.present) {
         return false;
      } else if (!a.present) {
         return true;
      } else if (a.template != b.template) {
         return false;
      } else if (a.template != null) {
         return a.templateBase == b.templateBase;
      } else {
         return a.species == b.species && a.trunk == b.trunk && a.trunkTop == b.trunkTop && a.leafBottom == b.leafBottom && a.leafTop == b.leafTop;
      }
   }

   private static String describe(TreeCover.Canopy canopy) {
      if (!canopy.present) {
         return "nothing";
      } else {
         return canopy.template != null ? "capture from " + canopy.templateBase : String.valueOf(canopy.species) + " trunk " + canopy.trunk + " to " + canopy.trunkTop + ", leaves " + canopy.leafBottom + " to " + canopy.leafTop;
      }
   }
}
