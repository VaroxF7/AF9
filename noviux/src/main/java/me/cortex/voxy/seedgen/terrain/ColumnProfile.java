package me.cortex.voxy.seedgen.terrain;

import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class ColumnProfile {
   public static final boolean ENABLED = Boolean.getBoolean("voxyseedgen.profileColumns");
   private static final int SAMPLE_EVERY = Integer.getInteger("voxyseedgen.profileColumnSample", 64);
   private static final long REPORT_EVERY = (long)Integer.getInteger("voxyseedgen.profileColumnReport", 100000).intValue();
   private static final AtomicLong COLUMNS = new AtomicLong();
   private static final AtomicLong SURFACE_NANOS = new AtomicLong();
   private static final AtomicLong BIOME_NANOS = new AtomicLong();
   private static final AtomicLong REST_NANOS = new AtomicLong();
   private static final ThreadLocal<int[]> COUNTER = ThreadLocal.withInitial(() -> new int[1]);

   private ColumnProfile() {
   }

   public static boolean sampleThisColumn() {
      if (!ENABLED) {
         return false;
      } else {
         int[] counter = (int[])COUNTER.get();
         int var10002 = counter[0]++;
         return counter[0] % SAMPLE_EVERY == 0;
      }
   }

   public static void record(long surfaceNanos, long biomeNanos, long restNanos) {
      SURFACE_NANOS.addAndGet(surfaceNanos);
      BIOME_NANOS.addAndGet(biomeNanos);
      REST_NANOS.addAndGet(restNanos);
      long columns = COLUMNS.incrementAndGet();
      if (columns % REPORT_EVERY == 0L) {
         long surface = SURFACE_NANOS.get();
         long biome = BIOME_NANOS.get();
         long rest = REST_NANOS.get();
         long total = Math.max(1L, surface + biome + rest);
         VoxySeedGen.LOGGER.info("[column] {} sampled | surface {}% ({}us) | biome {}% ({}us) | rest {}% ({}us)", new Object[]{columns, 100L * surface / total, String.format("%.2f", (double)surface / (double)columns / 1000.0D), 100L * biome / total, String.format("%.2f", (double)biome / (double)columns / 1000.0D), 100L * rest / total, String.format("%.2f", (double)rest / (double)columns / 1000.0D)});
      }

   }
}
