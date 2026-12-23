package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.WorldUpdater;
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

   /**
    * The finest level the tile has to be stored with when it is wanted from {@code finest} up. The renderer goes down to the finest data there is in a section and takes
    * the rest of it for empty, so where a visited chunk has put finer data the whole tile needs it.
    */
   static int finestAllowed(WorldEngine engine, int tileX, int tileZ, int minY, int maxY, int finest) {
      while (finest > 0 && hasFiner(engine, tileX, tileZ, minY, maxY, finest)) --finest;
      return finest;
   }

   private static boolean hasFiner(WorldEngine engine, int tileX, int tileZ, int minY, int maxY, int level) {
      int across = level == 1 ? 2 : 1; // a tile is as wide as a section of level 2
      for (int y = minY >> 5 + level; y <= maxY - 1 >> 5 + level; ++y) {
         for (int z = 0; z < across; ++z) {
            for (int x = 0; x < across; ++x) {
               WorldSection section = engine.acquireIfExists(level, level == 1 ? tileX * 2 + x : tileX >> level - 2, y, level == 1 ? tileZ * 2 + z : tileZ >> level - 2);
               if (section == null) continue;
               boolean finer = section.getNonEmptyChildren() != 0;
               section.release();
               if (finer) return true;
            }
         }
      }
      return false;
   }

   /**
    * Works the coarser levels of real chunks out again from their blocks. Something SeedGen put there before the chunk was visited could stay in them: a chunk without
    * anything at some height did not clear it.
    *
    * @param chunks the chunks of the tile, bit {@code z * 8 + x}
    */
   static void refreshCoarseLevels(WorldEngine engine, int tileX, int tileZ, int minY, int maxY, long chunks) {
      VoxelizedSection voxels = VoxelizedSection.createEmpty();
      for (long left = chunks; left != 0L; left &= left - 1L) {
         int bit = Long.numberOfTrailingZeros(left);
         int chunkX = tileX * 8 + (bit & 7);
         int chunkZ = tileZ * 8 + (bit >> 3);
         for (int y = minY >> 4; y <= maxY - 1 >> 4; ++y) {
            voxels.zero().setPosition(chunkX, y, chunkZ);
            WorldSection section = engine.acquireIfExists(0, chunkX >> 1, y >> 1, chunkZ >> 1);
            if (section != null) {
               try {
                  long[] stored = section._unsafeGetRawDataArray();
                  int corner = (y & 1) << 14 | (chunkZ & 1) << 9 | (chunkX & 1) << 4;
                  int solid = 0;
                  for (int row = 0; row < 256; ++row) {
                     int from = corner | (row >> 4) << 10 | (row & 15) << 5;
                     System.arraycopy(stored, from, voxels.section, row << 4, 16);
                     for (int x = 0; x < 16; ++x) solid += Mapper.isNotAirInt(stored[from + x]);
                  }
                  voxels.lvl0NonAirCount = solid;
               } finally {
                  section.release();
               }
               WorldVoxilizedSectionMipper.mipSection(voxels, engine.getMapper());
            }
            WorldUpdater.insertUpdate(engine, voxels);
         }
      }
   }

   /** the chunks of the tile that are stored block for block, {@code known} among them */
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
                     if ((found & bit) == 0L && hasDetail(voxels, chunkX * 16, chunkZ * 16)) {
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

   /** whether anything here is finer than two blocks: what was only made from a coarser level to stand in for the chunk (LodPyramid) is not */
   private static boolean hasDetail(long[] voxels, int fromX, int fromZ) {
      for (int y = 0; y < 32; y += 2) {
         for (int z = fromZ; z < fromZ + 16; z += 2) {
            int row = y << 10 | z << 5;
            for (int x = fromX; x < fromX + 16; x += 2) {
               int at = row | x;
               long voxel = voxels[at];
               if (voxels[at + 1] != voxel || voxels[at + 32] != voxel || voxels[at + 33] != voxel || voxels[at + 1024] != voxel || voxels[at + 1025] != voxel
                       || voxels[at + 1056] != voxel || voxels[at + 1057] != voxel) return true;
            }
         }
      }
      return false;
   }
}
