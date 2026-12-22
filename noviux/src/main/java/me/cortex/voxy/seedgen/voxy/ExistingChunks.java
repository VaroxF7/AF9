package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.lodsync.client.LodOrigin;

final class ExistingChunks {
   private static final int SECTIONS_ACROSS = 4;
   private static final int CHUNK_VOXELS = 16;

   private ExistingChunks() {
   }

   /**
    * The chunks of {@code found} whose LODs may come from the real chunk, which are never built over. LODs that are known to be made up (an older SeedGen, the server's
    * copy) are built again. Where the store cannot tell, the saved world of a single player game does.
    *
    * @param saved null when the world is somewhere else
    */
   static long real(WorldEngine engine, int tileX, int tileZ, int minY, int maxY, long found, SavedChunks saved) {
      long maybe = 0L;
      for (int sectionZ = 0; sectionZ < 4; ++sectionZ) {
         for (int sectionX = 0; sectionX < 4; ++sectionX) {
            long four = 0x303L << sectionZ * 16 + sectionX * 2;
            if ((found & four) == 0L) continue;
            for (int sectionY = minY >> 5; sectionY <= maxY - 1 >> 5; ++sectionY) {
               long id = WorldEngine.getWorldSectionId(0, tileX * 4 + sectionX, sectionY, tileZ * 4 + sectionZ);
               if (!LodOrigin.madeUp(engine, id) && stored(engine, id)) {
                  maybe |= found & four;
                  break;
               }
            }
         }
      }
      return saved == null || maybe == 0L ? maybe : saved.finished(tileX * 8, tileZ * 8, maybe);
   }

   private static boolean stored(WorldEngine engine, long id) {
      WorldSection section = engine.acquireIfExists(id);
      if (section == null) return false;
      section.release();
      return true;
   }

   static long find(WorldEngine engine, int tileX, int tileZ, int minY, int maxY, long known) {
      long found = known;
      int lowestSectionY = minY >> 5;
      int highestSectionY = maxY - 1 >> 5;

      for(int slabY = minY >> 7; slabY <= maxY - 1 >> 7 && found != -1L; ++slabY) {
         WorldSection slab = engine.acquireIfExists(2, tileX, slabY, tileZ);
         if (slab != null) {
            boolean anythingBelow = slab.getNonEmptyChildren() != 0;
            slab.release();
            if (anythingBelow) {
               int fromY = Math.max(lowestSectionY, slabY * 4);
               int toY = Math.min(highestSectionY, slabY * 4 + 4 - 1);

               for(int sectionY = fromY; sectionY <= toY && found != -1L; ++sectionY) {
                  for(int sectionZ = 0; sectionZ < 4; ++sectionZ) {
                     for(int sectionX = 0; sectionX < 4; ++sectionX) {
                        found = findInSection(engine, tileX, tileZ, sectionX, sectionY, sectionZ, found);
                     }
                  }
               }
            }
         }
      }

      return found;
   }

   private static long findInSection(WorldEngine engine, int tileX, int tileZ, int sectionX, int sectionY, int sectionZ, long found) {
      int firstBit = sectionZ * 2 * 8 + sectionX * 2;
      long allFour = 3L << firstBit | 3L << firstBit + 8;
      if ((found & allFour) == allFour) {
         return found;
      } else {
         WorldSection section = engine.acquireIfExists(0, tileX * 4 + sectionX, sectionY, tileZ * 4 + sectionZ);
         if (section == null) {
            return found;
         } else {
            try {
               long[] voxels = section._unsafeGetRawDataArray();

               for(int chunkZ = 0; chunkZ < 2; ++chunkZ) {
                  for(int chunkX = 0; chunkX < 2; ++chunkX) {
                     long bit = 1L << firstBit + chunkZ * 8 + chunkX;
                     if ((found & bit) == 0L && hasBlock(voxels, chunkX * 16, chunkZ * 16)) {
                        found |= bit;
                     }
                  }
               }
            } finally {
               section.release();
            }

            return found;
         }
      }
   }

   private static boolean hasBlock(long[] voxels, int fromX, int fromZ) {
      for(int y = 0; y < 32; ++y) {
         for(int z = fromZ; z < fromZ + 16; ++z) {
            int row = y << 10 | z << 5;

            for(int x = fromX; x < fromX + 16; ++x) {
               if (!Mapper.isAir(voxels[row | x])) {
                  return true;
               }
            }
         }
      }

      return false;
   }
}
