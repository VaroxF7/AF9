package me.cortex.voxy.seedgen.voxy;

import java.util.LinkedHashMap;
import java.util.Map;

public final class FillProgress {
   private static final int MOST = 16;
   private static final Map<FillProgress.Key, FillProgress.Held> KEPT = new LinkedHashMap<FillProgress.Key, FillProgress.Held>(16, 0.75F, true) {
      protected boolean removeEldestEntry(Map.Entry<FillProgress.Key, FillProgress.Held> eldest) {
         return this.size() > 16;
      }
   };

   private FillProgress() {
   }

   static synchronized FillProgress.Held resume(FillProgress.Key key) {
      return (FillProgress.Held)KEPT.computeIfAbsent(key, (fresh) -> new FillProgress.Held());
   }

   public static synchronized void forget() {
      KEPT.clear();
   }

   public static final class Held {
      final WrittenTiles written = new WrittenTiles();
      volatile int swept;
   }

   static record Key(String world, String dimension, String settings, boolean detailByDistance, boolean continuous, int originChunkX, int originChunkZ) {
   }
}
