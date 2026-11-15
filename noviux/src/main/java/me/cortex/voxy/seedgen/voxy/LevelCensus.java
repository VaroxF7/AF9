package me.cortex.voxy.seedgen.voxy;

import java.util.concurrent.atomic.AtomicLongArray;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class LevelCensus {
   public static final int LEVELS = 16;
   private static final AtomicLongArray MESHED = new AtomicLongArray(16);
   private static final AtomicLongArray EMPTY = new AtomicLongArray(16);
   private static final AtomicLongArray INSERTED = new AtomicLongArray(16);
   private static final int[] TRAVERSED = new int[16];
   private static final int[] ENQUEUED = new int[16];
   private static final int[] FRUSTUM = new int[16];
   private static final int[] HIZ = new int[16];
   private static final int[] FAR = new int[16];
   private static final int[] CHILD = new int[16];
   private static final int[] VISIBLE = new int[16];
   private static volatile long saidAt;

   private LevelCensus() {
   }

   public static void inserted(int level) {
      if (level >= 0 && level < 16) {
         INSERTED.incrementAndGet(level);
      }

   }

   public static void meshed(int level, boolean empty) {
      if (level >= 0 && level < 16) {
         MESHED.incrementAndGet(level);
         if (empty) {
            EMPTY.incrementAndGet(level);
         }
      }

   }

   public static void fromTraversal(int[][] arrays) {
      synchronized(TRAVERSED) {
         System.arraycopy(arrays[0], 0, TRAVERSED, 0, 16);
         System.arraycopy(arrays[1], 0, ENQUEUED, 0, 16);
         System.arraycopy(arrays[2], 0, FRUSTUM, 0, 16);
         System.arraycopy(arrays[3], 0, HIZ, 0, 16);
         System.arraycopy(arrays[4], 0, FAR, 0, 16);
         System.arraycopy(arrays[5], 0, CHILD, 0, 16);
      }
   }

   public static void fromCommandGen(int[] visible) {
      synchronized(TRAVERSED) {
         System.arraycopy(visible, 0, VISIBLE, 0, 16);
      }
   }

   public static void saySometimes(long everyMs) {
      long now = System.currentTimeMillis();
      if (now - saidAt >= everyMs) {
         saidAt = now;
         StringBuilder out = new StringBuilder("Voxy SeedGen per level, level: traversed -> enqueued -> visible, lost to (frustum/hiz/descended/farcorner), meshed:");
         boolean any = false;
         synchronized(TRAVERSED) {
            for(int level = 0; level < 16; ++level) {
               long meshed = MESHED.get(level);
               if (meshed != 0L || TRAVERSED[level] != 0) {
                  any = true;
                  out.append("  ").append(level).append(": ").append(TRAVERSED[level]).append("->").append(ENQUEUED[level]).append("->").append(VISIBLE[level]).append(" (").append(FRUSTUM[level]).append('/').append(HIZ[level]).append('/').append(CHILD[level]).append('/').append(FAR[level]).append(") ").append(meshed).append(" empty:").append(EMPTY.get(level)).append(" inserted:").append(INSERTED.get(level));
               }
            }
         }

         if (any) {
            VoxySeedGen.LOGGER.info(out.toString());
         }

      }
   }
}
