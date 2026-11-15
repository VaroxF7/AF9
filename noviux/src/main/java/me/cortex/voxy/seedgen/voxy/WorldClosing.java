package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class WorldClosing {
   private static final long WAIT_NANOS = 5000000000L;
   private static final long WORTH_SAYING_NANOS = 100000000L;
   private static volatile boolean leaving;

   private WorldClosing() {
   }

   public static boolean leaving() {
      return leaving;
   }

   public static void opened() {
      leaving = false;
   }

   public static void closed() {
      FillProgress.forget();
   }

   public static void leavingForDelete() {
      leaving = true;
   }

   public static void closing() {
      leaving = true;
      if (SeedFill.stopForWorldClosing()) {
         long from = System.nanoTime();
         long deadline = from + 5000000000L;

         while(SeedFill.stillWorking()) {
            if (System.nanoTime() >= deadline) {
               VoxySeedGen.LOGGER.warn("Voxy SeedGen is still writing after {} ms of a world closing; leaving it to finish on its own, which may hold up saving", 5000L);
               return;
            }

            prodVoxy();

            try {
               Thread.sleep(10L);
            } catch (InterruptedException var6) {
               Thread.currentThread().interrupt();
               return;
            }
         }

         long waited = System.nanoTime() - from;
         if (waited >= 100000000L) {
            VoxySeedGen.LOGGER.debug("Voxy SeedGen let go of the world in {} ms", waited / 1000000L);
         }

      }
   }

   private static void prodVoxy() {
      try {
         VoxyInstance instance = VoxyCommon.getInstance();
         if (instance != null && instance.isRunning()) {
            instance.cleanIdle();
         }
      } catch (LinkageError | RuntimeException var1) {
      }

   }
}
