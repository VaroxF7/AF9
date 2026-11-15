package me.cortex.voxy.seedgen.voxy;

import java.util.concurrent.ConcurrentHashMap;

final class WrittenTiles {
   private static final int PATCH = 32;
   private static final byte NOTHING = 0;
   private final ConcurrentHashMap<Long, WrittenTiles.Patch> patches = new ConcurrentHashMap();

   void wrote(int tileX, int tileZ, int level) {
      WrittenTiles.Patch patch = (WrittenTiles.Patch)this.patches.computeIfAbsent(patchOf(tileX, tileZ), (fresh) -> new WrittenTiles.Patch());
      int index = within(tileX, tileZ);
      synchronized(patch) {
         byte held = patch.levels[index];
         if (held == 0) {
            ++patch.held;
         } else if (held - 1 <= level) {
            return;
         }

         patch.levels[index] = (byte)(level + 1);
      }
   }

   int levelOf(int tileX, int tileZ, int unwritten) {
      WrittenTiles.Patch patch = (WrittenTiles.Patch)this.patches.get(patchOf(tileX, tileZ));
      if (patch == null) {
         return unwritten;
      } else {
         byte written = patch.levels[within(tileX, tileZ)];
         return written == 0 ? unwritten : written - 1;
      }
   }

   boolean holds(int tileX, int tileZ) {
      WrittenTiles.Patch patch = (WrittenTiles.Patch)this.patches.get(patchOf(tileX, tileZ));
      return patch != null && patch.levels[within(tileX, tileZ)] != 0;
   }

   boolean patchFull(int tileX, int tileZ) {
      WrittenTiles.Patch patch = (WrittenTiles.Patch)this.patches.get(patchOf(tileX, tileZ));
      return patch != null && patch.held == patch.levels.length;
   }

   private static long patchOf(int tileX, int tileZ) {
      return (long)Math.floorDiv(tileX, 32) << 32 | (long)Math.floorDiv(tileZ, 32) & 4294967295L;
   }

   private static int within(int tileX, int tileZ) {
      return Math.floorMod(tileZ, 32) * 32 + Math.floorMod(tileX, 32);
   }

   private static final class Patch {
      private final byte[] levels = new byte[1024];
      private volatile int held;
   }
}
