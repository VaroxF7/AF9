package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.seedgen.terrain.ColumnSpans;
import me.cortex.voxy.seedgen.terrain.SeedTerrain;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

final class LadderWriter implements SeedTerrain.ColumnSink {
   private static final int SECTION_VOXELS = 32;
   private static final long OPEN_AIR = Mapper.airWithLight(15);
   private static final int FACE_DOWN = 1;
   private static final int FACE_UP = 2;
   private static final int FACE_WEST = 4;
   private static final int FACE_EAST = 8;
   private static final int FACE_NORTH = 16;
   private static final int FACE_SOUTH = 32;
   private static final int MAX_HELD = 64;
   private static final int TILE_SIZED_LEVEL = 2;
   private final WorldEngine engine;
   private final Mapper mapper;
   private final FillStats stats;
   private final int minY;
   private final int maxY;
   private int tileChunkX;
   private int tileChunkZ;
   private long skippedChunks;
   private int finest;
   private int coarsest;
   private final WorldSection[] heldSections = new WorldSection[64];
   private final int[] heldLevels = new int[64];
   private final int[] heldX = new int[64];
   private final int[] heldY = new int[64];
   private final int[] heldZ = new int[64];
   private final int[] heldFaces = new int[64];
   private final boolean[] heldSolid = new boolean[64];
   private int heldCount;
   private int lastHeld;
   private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap();
   private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap();
   private final Int2IntOpenHashMap opacities = new Int2IntOpenHashMap();
   private BlockState lastState;
   private Holder<Biome> lastBiome;
   private int lastBlockId;
   private int lastBiomeId;
   private final boolean declareUp;
   private final Runnable waitForVoxy;

   LadderWriter(WorldEngine engine, int minY, int maxY, FillStats stats) {
      this(engine, minY, maxY, stats, true, (Runnable)null);
   }

   LadderWriter(WorldEngine engine, int minY, int maxY, FillStats stats, boolean declareUp, Runnable waitForVoxy) {
      this.declareUp = declareUp;
      this.waitForVoxy = waitForVoxy;
      this.engine = engine;
      this.mapper = engine.getMapper();
      this.stats = stats;
      this.minY = minY;
      this.maxY = maxY;
      this.blockIds.defaultReturnValue(-1);
      this.biomeIds.defaultReturnValue(-1);
      this.opacities.defaultReturnValue(-1);
   }

   void beginTile(int chunkX, int chunkZ, long skipped, int finest, int coarsest) {
      this.tileChunkX = chunkX;
      this.tileChunkZ = chunkZ;
      this.skippedChunks = skipped;
      this.finest = finest;
      this.coarsest = coarsest;
   }

   int stride() {
      return 1 << this.finest;
   }

   public boolean wantsChunk(int chunkX, int chunkZ) {
      int bit = (chunkZ - this.tileChunkZ) * 8 + chunkX - this.tileChunkX;
      return (this.skippedChunks >>> bit & 1L) == 0L;
   }

   public void column(int worldX, int worldZ, int stride, ColumnSpans spans) {
      long startedAt = System.nanoTime();

      for(int level = this.finest; level <= this.coarsest; ++level) {
         this.writeStack(level, worldX, worldZ, spans, level != this.finest);
      }

      this.stats.fillNanos.add(System.nanoTime() - startedAt);
   }

   public void chunkFinished(int chunkX, int chunkZ) {
      this.stats.chunksWritten.increment();
   }

   /**
    * Writes the levels from..4 of a chunk section that was voxelized at level 0 and mipped with Voxy's own section mipper (what real chunks go through),
    * into the sections this writer holds. Same voxels as {@code WorldUpdater.insertUpdate} stores at those levels, without storing level 0 (or finer) data.
    */
   void writeVoxelized(VoxelizedSection voxelized, int from) {
      long startedAt = System.nanoTime();
      for(int level = Math.max(from, 0); level <= 4; ++level) {
         int sectionX = voxelized.x >> level + 1;
         int sectionY = voxelized.y >> level + 1;
         int sectionZ = voxelized.z >> level + 1;
         int held = this.hold(level, sectionX, sectionY, sectionZ);
         WorldUpdater.insertSectionLvlIntoWorld(voxelized, this.heldSections[held]);
         int base = VoxelizedSection.getBaseIndexForLevel(level);
         int count = 4096 >> level * 3;
         boolean solid = false;
         for(int i = base; i < base + count; ++i) {
            if (!Mapper.isAir(voxelized.section[i])) {
               solid = true;
               break;
            }
         }

         if (solid) {
            if (!this.heldSolid[held] && this.heldLevels[held] > 4) {
               CoarseRings.hasGround(WorldEngine.getWorldSectionId(this.heldLevels[held], this.heldX[held], this.heldY[held], this.heldZ[held]));
            }

            this.heldSolid[held] = true;
            // the neighbours may show new faces: tell all sides
            this.heldFaces[held] |= 63;
         }
      }

      this.stats.fillNanos.add(System.nanoTime() - startedAt);
   }

   void endTile() {
      for(int i = this.heldCount - 1; i >= 0; --i) {
         if (this.heldLevels[i] <= 2) {
            this.release(i);
         }
      }

   }

   void endPass() {
      for(int i = this.heldCount - 1; i >= 0; --i) {
         this.release(i);
      }

   }

   private void writeStack(int level, int worldX, int worldZ, ColumnSpans spans, boolean shared) {
      int voxelBlocks = 1 << level;
      int voxelX = Math.floorDiv(worldX, voxelBlocks);
      int voxelZ = Math.floorDiv(worldZ, voxelBlocks);
      int lowest = Math.floorDiv(this.minY, voxelBlocks);
      int highest = Math.floorDiv(this.maxY - 1, voxelBlocks);
      int sectionX = voxelX >> 5;
      int sectionZ = voxelZ >> 5;
      int x = voxelX & 31;
      int z = voxelZ & 31;
      int lift = level > 4 ? voxelBlocks : 0;
      int span = spans.count() - 1;
      int voxelY = highest;

      while(voxelY >= lowest) {
         int sectionY = voxelY >> 5;
         int held = this.hold(level, sectionX, sectionY, sectionZ);
         int until = Math.max(lowest, sectionY << 5);
         WorldSection section = this.heldSections[held];
         int faces = 0;

         boolean solidHere;
         for(solidHere = false; voxelY >= until; --voxelY) {
            int slabBottom = voxelY * voxelBlocks - this.minY + lift;

            for(int slabTop = slabBottom + voxelBlocks; span >= 0 && spans.bottom(span) >= slabTop; --span) {
            }

            long voxel = OPEN_AIR;

            for(int scan = span; scan >= 0 && spans.top(scan) > slabBottom; --scan) {
               if (!spans.state(scan).isAir()) {
                  voxel = this.voxelFor(spans.state(scan), spans.biome(scan), spans.light(scan));
                  break;
               }

               if (scan == span) {
                  voxel = this.voxelFor(spans.state(scan), spans.biome(scan), spans.light(scan));
               }
            }

            int y = voxelY & 31;
            long standing = section.set(x, y, z, voxel);
            if (shared && !this.beats(voxel, standing)) {
               section.set(x, y, z, standing);
               voxel = standing;
            }

            if (!Mapper.isAir(voxel)) {
               solidHere = true;
               faces |= y == 0 ? 1 : (y == 31 ? 2 : 0);
            }
         }

         if (solidHere) {
            if (!this.heldSolid[held] && this.heldLevels[held] > 4) {
               CoarseRings.hasGround(WorldEngine.getWorldSectionId(this.heldLevels[held], this.heldX[held], this.heldY[held], this.heldZ[held]));
            }

            this.heldSolid[held] = true;
            this.heldFaces[held] |= faces | (x == 0 ? 4 : (x == 31 ? 8 : 0)) | (z == 0 ? 16 : (z == 31 ? 32 : 0));
         }
      }

   }

   private int hold(int level, int sx, int sy, int sz) {
      if (this.lastHeld < this.heldCount && this.heldLevels[this.lastHeld] == level && this.heldX[this.lastHeld] == sx && this.heldY[this.lastHeld] == sy && this.heldZ[this.lastHeld] == sz) {
         return this.lastHeld;
      } else {
         for(int i = 0; i < this.heldCount; ++i) {
            if (this.heldLevels[i] == level && this.heldX[i] == sx && this.heldY[i] == sy && this.heldZ[i] == sz) {
               this.lastHeld = i;
               return i;
            }
         }

         if (this.heldCount == 64) {
            this.crowdOut();
         }

         WorldSection section = this.engine.acquire(level, sx, sy, sz);
         int slot = this.heldCount++;
         this.heldSections[slot] = section;
         this.heldLevels[slot] = level;
         this.heldX[slot] = sx;
         this.heldY[slot] = sy;
         this.heldZ[slot] = sz;
         this.heldFaces[slot] = 0;
         this.heldSolid[slot] = false;
         this.lastHeld = slot;
         return slot;
      }
   }

   private void crowdOut() {
      this.stats.crowdedOut.increment();
      int going = -1;

      for(int i = 0; i < this.heldCount; ++i) {
         if (i != this.lastHeld && (going == -1 || this.heldLevels[i] < this.heldLevels[going])) {
            going = i;
         }
      }

      this.release(going == -1 ? 0 : going);
   }

   private void release(int slot) {
      WorldSection section = this.heldSections[slot];
      if (this.heldLevels[slot] > 4) {
         CoarseRings.wasWritten(WorldEngine.getWorldSectionId(this.heldLevels[slot], this.heldX[slot], this.heldY[slot], this.heldZ[slot]));
      }

      try {
         if (this.heldSolid[slot]) {
            CoarseRings.hasGround(WorldEngine.getWorldSectionId(this.heldLevels[slot], this.heldX[slot], this.heldY[slot], this.heldZ[slot]));
            this.markDirty(section, 1, this.heldFaces[slot]);
            this.stats.lodSections[this.heldLevels[slot]].increment();
            if (this.declareUp) {
               this.declareToParent(this.heldLevels[slot], this.heldX[slot], this.heldY[slot], this.heldZ[slot]);
            }
         }
      } finally {
         section.release();
      }

      int last = --this.heldCount;
      this.heldSections[slot] = this.heldSections[last];
      this.heldLevels[slot] = this.heldLevels[last];
      this.heldX[slot] = this.heldX[last];
      this.heldY[slot] = this.heldY[last];
      this.heldZ[slot] = this.heldZ[last];
      this.heldFaces[slot] = this.heldFaces[last];
      this.heldSolid[slot] = this.heldSolid[last];
      this.heldSections[last] = null;
   }

   private void markDirty(WorldSection section, int type, int faces) {
      if (this.waitForVoxy != null) {
         this.waitForVoxy.run();
      }

      this.engine.markDirty(section, type, faces);
      this.engine.saveSection(section, false, false);
   }

   private void declareToParent(int level, int sx, int sy, int sz) {
      if (level < 4) {
         WorldSection parent = this.engine.acquire(level + 1, sx >> 1, sy >> 1, sz >> 1);

         try {
            if (SectionChildren.include(parent, WorldSection.getChildIndex(sx, sy, sz))) {
               this.markDirty(parent, 2, 0);
            }
         } finally {
            parent.release();
         }

      }
   }

   private long voxelFor(BlockState state, Holder<Biome> biome, int light) {
      if (state.isAir()) {
         return Mapper.airWithLight(light);
      } else {
         if (state != this.lastState) {
            int blockId = this.blockIds.getInt(state);
            if (blockId < 0) {
               blockId = this.mapper.getIdForBlockState(state);
               this.blockIds.put(state, blockId);
            }

            this.lastState = state;
            this.lastBlockId = blockId;
         }

         if (biome != this.lastBiome) {
            int biomeId = this.biomeIds.getInt(biome);
            if (biomeId < 0) {
               biomeId = this.mapper.getIdForBiome(biome);
               this.biomeIds.put(biome, biomeId);
            }

            this.lastBiome = biome;
            this.lastBiomeId = biomeId;
         }

         return Mapper.composeMappingId((byte)light, this.lastBlockId, this.lastBiomeId);
      }
   }

   private boolean beats(long voxel, long standing) {
      if (Mapper.isAir(standing)) {
         return !Mapper.isAir(voxel) || Mapper.getLightId(voxel) > Mapper.getLightId(standing);
      } else {
         return !Mapper.isAir(voxel) && this.opacityOf(voxel) > this.opacityOf(standing);
      }
   }

   private int opacityOf(long voxel) {
      int blockId = Mapper.getBlockId(voxel);
      int opacity = this.opacities.get(blockId);
      if (opacity < 0) {
         opacity = this.mapper.getBlockStateOpacity(blockId);
         this.opacities.put(blockId, opacity);
      }

      return opacity;
   }
}
