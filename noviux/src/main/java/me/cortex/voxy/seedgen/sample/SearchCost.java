package me.cortex.voxy.seedgen.sample;

import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.terrain.ColumnProfile;

public final class SearchCost {
   private static final long REPORT_EVERY = 200000L;
   private static final ThreadLocal<int[]> PER_COLUMN = ThreadLocal.withInitial(() -> new int[1]);
   private static final AtomicLong COLUMNS = new AtomicLong();
   private static final AtomicLong EVALUATIONS = new AtomicLong();
   private static final AtomicLong DESCENTS = new AtomicLong();
   private static final AtomicLong CLIMBS = new AtomicLong();
   private static final AtomicLong CLIMBED_COLUMNS = new AtomicLong();

   private SearchCost() {
   }

   public static void countEvaluation() {
      if (ColumnProfile.ENABLED) {
         int var10002 = ((int[])PER_COLUMN.get())[0]++;
      }

   }

   public static void countDescent() {
      if (ColumnProfile.ENABLED) {
         DESCENTS.incrementAndGet();
      }

   }

   public static void countClimb() {
      if (ColumnProfile.ENABLED) {
         CLIMBS.incrementAndGet();
      }

   }

   public static void endColumn() {
      if (ColumnProfile.ENABLED) {
         int[] perColumn = (int[])PER_COLUMN.get();
         EVALUATIONS.addAndGet((long)perColumn[0]);
         perColumn[0] = 0;
         long columns = COLUMNS.incrementAndGet();
         if (columns % 200000L == 0L) {
            VoxySeedGen.LOGGER.info("[search] {} columns | {} evaluations each | {} descent steps | {} climb steps", new Object[]{columns, String.format("%.2f", (double)EVALUATIONS.get() / (double)columns), String.format("%.2f", (double)DESCENTS.get() / (double)columns), String.format("%.3f", (double)CLIMBS.get() / (double)columns)});
         }

      }
   }
}
