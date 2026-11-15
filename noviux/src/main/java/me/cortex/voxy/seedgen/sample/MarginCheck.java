package me.cortex.voxy.seedgen.sample;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.terrain.ColumnProfile;

public final class MarginCheck {
   private static final int SAMPLE_EVERY = ColumnProfile.ENABLED ? 64 : Integer.getInteger("voxyseedgen.checkSurface", 0);
   private static final long REPORT_EVERY = 1000L;
   private static final int LOGGED_IN_FULL = 12;
   private static final ThreadLocal<int[]> COUNTER = ThreadLocal.withInitial(() -> new int[1]);
   private static final AtomicLong SAMPLES = new AtomicLong();
   private static final AtomicLong SEARCH_WRONG = new AtomicLong();
   private static final AtomicLong SEARCH_ERROR = new AtomicLong();
   private static final AtomicLong SEARCH_WORST = new AtomicLong();
   private static final AtomicLong OLD_SEARCH_WRONG = new AtomicLong();
   private static final AtomicLong SKY_SCAN_WRONG = new AtomicLong();
   private static final AtomicLong NO_MARGIN_WRONG = new AtomicLong();
   private static final AtomicLong HALF_MARGIN_WRONG = new AtomicLong();
   private static final AtomicInteger LOGGED = new AtomicInteger();

   private MarginCheck() {
   }

   public static boolean sampleThisColumn() {
      if (SAMPLE_EVERY <= 0) {
         return false;
      } else {
         int[] counter = (int[])COUNTER.get();
         int var10002 = counter[0]++;
         return counter[0] % SAMPLE_EVERY == 0;
      }
   }

   public static void record(int x, int z, int exact, int search, int oldSearch, int skyScan, int noMargin, int halfMargin, int lowestEstimate, int highestEstimate) {
      if (search != exact) {
         int error = Math.abs(search - exact);
         SEARCH_WRONG.incrementAndGet();
         SEARCH_ERROR.addAndGet((long)error);
         SEARCH_WORST.accumulateAndGet((long)error, Math::max);
         if (LOGGED.getAndIncrement() < 12) {
            VoxySeedGen.LOGGER.info("[surface] at {}, {}: exact {}, search {}, old search {}, sky scan {}, estimates {} to {}", new Object[]{x, z, exact, search, oldSearch, skyScan, lowestEstimate, highestEstimate});
         }
      }

      if (oldSearch != exact) {
         OLD_SEARCH_WRONG.incrementAndGet();
      }

      if (skyScan != exact) {
         SKY_SCAN_WRONG.incrementAndGet();
      }

      if (noMargin != exact) {
         NO_MARGIN_WRONG.incrementAndGet();
      }

      if (halfMargin != exact) {
         HALF_MARGIN_WRONG.incrementAndGet();
      }

      long samples = SAMPLES.incrementAndGet();
      if (samples % 1000L == 0L) {
         long wrong = SEARCH_WRONG.get();
         VoxySeedGen.LOGGER.info("[surface] {} checked against the exact surface | wrong: search {} (mean {} blocks, worst {}), old search {}, sky scan {}, no margin {}, half margin {}", new Object[]{samples, wrong, wrong == 0L ? "-" : String.format("%.1f", (double)SEARCH_ERROR.get() / (double)wrong), SEARCH_WORST.get(), OLD_SEARCH_WRONG.get(), SKY_SCAN_WRONG.get(), NO_MARGIN_WRONG.get(), HALF_MARGIN_WRONG.get()});
      }

   }
}
