package me.cortex.voxy.seedgen.sample;

import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class SurfaceCrossingCheck {
   public static final boolean ENABLED = Boolean.getBoolean("voxyseedgen.checkCrossing");
   private static final long REPORT_EVERY = 200000L;
   private static final AtomicLong SAMPLES = new AtomicLong();
   private static final AtomicLong EXACT = new AtomicLong();
   private static final AtomicLong WITHIN_ONE = new AtomicLong();
   private static final AtomicLong TOTAL_ERROR = new AtomicLong();
   private static final AtomicLong WORST_ERROR = new AtomicLong();

   private SurfaceCrossingCheck() {
   }

   public static void record(int solidY, int airY, double solidDensity, double airDensity, double threshold, int searched) {
      double span = solidDensity - airDensity;
      if (!(span <= 0.0D)) {
         double fraction = (solidDensity - threshold) / span;
         int solved = solidY + (int)Math.floor(fraction * (double)(airY - solidY));
         int error = Math.abs(solved - searched);
         if (error == 0) {
            EXACT.incrementAndGet();
         }

         if (error <= 1) {
            WITHIN_ONE.incrementAndGet();
         }

         TOTAL_ERROR.addAndGet((long)error);
         WORST_ERROR.accumulateAndGet((long)error, Math::max);
         long samples = SAMPLES.incrementAndGet();
         if (samples % 200000L == 0L) {
            VoxySeedGen.LOGGER.info("[crossing] {} samples | exact {}% | within 1 block {}% | mean error {} | worst {}", new Object[]{samples, String.format("%.2f", 100.0D * (double)EXACT.get() / (double)samples), String.format("%.2f", 100.0D * (double)WITHIN_ONE.get() / (double)samples), String.format("%.3f", (double)TOTAL_ERROR.get() / (double)samples), WORST_ERROR.get()});
         }

      }
   }
}
