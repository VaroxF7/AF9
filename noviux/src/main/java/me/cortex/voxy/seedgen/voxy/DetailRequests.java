package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

public final class DetailRequests {
   private static final int MOST = 65536;
   private static final long[] NONE = new long[0];
   private static final LongOpenHashSet ASKED = new LongOpenHashSet();
   private static volatile boolean heard;

   private DetailRequests() {
   }

   public static void asked(long position) {
      heard = true;
      synchronized(ASKED) {
         if (ASKED.size() < 65536) {
            ASKED.add(position);
         }

      }
   }

   static long[] drain() {
      synchronized(ASKED) {
         if (ASKED.isEmpty()) {
            return NONE;
         } else {
            long[] positions = ASKED.toLongArray();
            ASKED.clear();
            return positions;
         }
      }
   }

   static boolean heardAnything() {
      return heard;
   }

   static void forget() {
      synchronized(ASKED) {
         ASKED.clear();
      }
   }
}
