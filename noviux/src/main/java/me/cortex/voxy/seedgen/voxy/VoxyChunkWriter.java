package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.Arrays;
import me.cortex.voxy.common.voxelization.VoxelizedSection;
import me.cortex.voxy.common.voxelization.WorldVoxilizedSectionMipper;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldUpdater;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.seedgen.terrain.ColumnSpans;
import me.cortex.voxy.seedgen.terrain.SeedTerrain;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

final class VoxyChunkWriter implements SeedTerrain.ColumnSink {
   private static final long OPEN_AIR = Mapper.airWithLight(15);
   private static final int POSITIONS = 256;
   private static final int LEVEL_ZERO_VOXELS = 4096;
   private final WorldEngine engine;
   private final Mapper mapper;
   private final Runnable beforeWrite;
   private final FillStats stats;
   private final int minY;
   private final int minSectionY;
   private int tileChunkX;
   private int tileChunkZ;
   private long skippedChunks;
   /** when set, the chunk's mipped sections are written to levels fromLevel..4 only, through this writer (far tiles: no level-0 data is stored) */
   private LadderWriter levelsInto;
   private int fromLevel;
   private final VoxelizedSection section = VoxelizedSection.createEmpty();
   private final int[] positionColumn = new int[256];
   private final int[] columnFirstSpan = new int[256];
   private final int[] columnEndSpan = new int[256];
   private final int[] columnBottom = new int[256];
   private final int[] columnPositions = new int[256];
   private final int[] columnOrigin = new int[256];
   private final int[] columnStride = new int[256];
   private int columns;
   private int[] spanTops = new int[4096];
   private long[] spanVoxels = new long[4096];
   private int spans;
   private int occupiedTop;
   private final int[] cursor = new int[256];
   private final long[] layerVoxels = new long[256];
   private final int firstBlockY;
   private final int[] waiting;
   private final int[] nextWaiting = new int[256];
   private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap();
   private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap();
   private BlockState lastState;
   private Holder<Biome> lastBiome;
   private int lastBlockId;
   private int lastBiomeId;

   VoxyChunkWriter(WorldEngine engine, int minY, int maxY, Runnable beforeWrite, FillStats stats) {
      this.engine = engine;
      this.mapper = engine.getMapper();
      this.beforeWrite = beforeWrite;
      this.stats = stats;
      this.minY = minY;
      this.minSectionY = minY >> 4;
      this.firstBlockY = this.minSectionY << 4;
      this.waiting = new int[maxY - this.firstBlockY + 1];
      this.blockIds.defaultReturnValue(-1);
      this.biomeIds.defaultReturnValue(-1);
      this.startChunk();
   }

   void beginTile(int chunkX, int chunkZ, long skipped) {
      this.beginTile(chunkX, chunkZ, skipped, null, 0);
   }

   /**
    * @param levelsInto null writes every level 0..4 like a real chunk; a ladder writer writes only levels fromLevel..4. Both go through the same
    *                   level-0 voxels and Voxy's own section mipper, so the coarse levels are exactly what real chunks would give
    */
   void beginTile(int chunkX, int chunkZ, long skipped, LadderWriter levelsInto, int fromLevel) {
      this.tileChunkX = chunkX;
      this.tileChunkZ = chunkZ;
      this.skippedChunks = skipped;
      this.levelsInto = fromLevel > 0 ? levelsInto : null;
      this.fromLevel = fromLevel;
   }

   public boolean wantsChunk(int chunkX, int chunkZ) {
      int bit = (chunkZ - this.tileChunkZ) * 8 + chunkX - this.tileChunkX;
      return (this.skippedChunks >>> bit & 1L) == 0L;
   }

   public void column(int worldX, int worldZ, int stride, ColumnSpans columnSpans) {
      int column = this.columns++;
      int count = columnSpans.count();
      if (this.spans + count > this.spanTops.length) {
         this.spanTops = Arrays.copyOf(this.spanTops, Math.max(this.spanTops.length * 2, this.spans + count));
         this.spanVoxels = Arrays.copyOf(this.spanVoxels, this.spanTops.length);
      }

      this.columnFirstSpan[column] = this.spans;
      this.columnBottom[column] = count == 0 ? Integer.MAX_VALUE : this.minY + columnSpans.bottom(0);

      for(int span = 0; span < count; ++span) {
         long voxel = this.voxelFor(columnSpans.state(span), columnSpans.biome(span), columnSpans.light(span));
         int top = this.minY + columnSpans.top(span);
         this.spanTops[this.spans] = top;
         this.spanVoxels[this.spans] = voxel;
         ++this.spans;
         if (voxel != OPEN_AIR && top > this.occupiedTop) {
            this.occupiedTop = top;
         }
      }

      this.columnEndSpan[column] = this.spans;
      int localX = worldX & 15;
      int localZ = worldZ & 15;

      for(int z = localZ; z < localZ + stride; ++z) {
         for(int x = localX; x < localX + stride; ++x) {
            this.positionColumn[z << 4 | x] = column;
         }
      }

      this.columnPositions[column] = stride * stride;
      this.columnOrigin[column] = localZ << 4 | localX;
      this.columnStride[column] = stride;
   }

   public void chunkFinished(int chunkX, int chunkZ) {
      this.beforeWrite.run();
      long startedAt = System.nanoTime();
      Arrays.fill(this.waiting, 0);
      long[] voxels = this.section.section;
      int topSectionY = this.occupiedTop == Integer.MIN_VALUE ? this.minSectionY - 1 : this.occupiedTop - 1 >> 4;
      int layerNonAir = 0;
      int occupiedColumns = 0;
      boolean layerUniform = false;
      long layerValue = 0L;

      for(int sectionY = this.minSectionY; sectionY <= topSectionY; ++sectionY) {
         long fillStartedAt = System.nanoTime();
         int nonAir = 0;
         boolean occupied = false;
         boolean uniformSection = true;
         long sectionValue = 0L;

         for(int layer = 0; layer < 16; ++layer) {
            int blockY = (sectionY << 4) + layer;
            int base = layer << 8;
            if (blockY == this.firstBlockY) {
               layerNonAir = 0;
               occupiedColumns = 0;

               for(int column = 0; column < this.columns; ++column) {
                  this.cursor[column] = this.columnFirstSpan[column];
                  long voxel = this.voxelAt(column, blockY);
                  this.layerVoxels[column] = voxel;
                  if (!Mapper.isAir(voxel)) {
                     layerNonAir += this.columnPositions[column];
                  }

                  if (voxel != OPEN_AIR) {
                     ++occupiedColumns;
                  }
               }

               layerUniform = this.layerIsUniform();
               layerValue = this.layerVoxels[0];
               if (layerUniform) {
                  Arrays.fill(voxels, base, base + 256, layerValue);
               } else {
                  for(int position = 0; position < 256; ++position) {
                     voxels[base | position] = this.layerVoxels[this.positionColumn[position]];
                  }
               }
            } else {
               System.arraycopy(voxels, layer == 0 ? 3840 : base - 256, voxels, base, 256);
               int height = blockY - this.firstBlockY;
               int listed = this.waiting[height];
               if (listed != 0) {
                  this.waiting[height] = 0;
                  boolean changed = false;

                  int following;
                  for(int column = listed - 1; column >= 0; column = following) {
                     following = this.nextWaiting[column] - 1;
                     long previous = this.layerVoxels[column];
                     long voxel = this.voxelAt(column, blockY);
                     if (voxel != previous) {
                        changed = true;
                        this.layerVoxels[column] = voxel;
                        int positions = this.columnPositions[column];
                        layerNonAir += (Mapper.isAir(voxel) ? 0 : positions) - (Mapper.isAir(previous) ? 0 : positions);
                        occupiedColumns += (voxel != OPEN_AIR ? 1 : 0) - (previous != OPEN_AIR ? 1 : 0);
                        this.writeColumn(voxels, base, column, voxel);
                     }
                  }

                  if (changed) {
                     layerUniform = this.layerIsUniform();
                     layerValue = this.layerVoxels[0];
                  }
               }
            }

            nonAir += layerNonAir;
            occupied |= occupiedColumns > 0;
            if (layer == 0) {
               sectionValue = layerValue;
            }

            uniformSection &= layerUniform && layerValue == sectionValue;
         }

         this.stats.fillNanos.add(System.nanoTime() - fillStartedAt);
         if (occupied) {
            this.section.lvl0NonAirCount = nonAir;
            if (uniformSection) {
               Arrays.fill(voxels, 4096, voxels.length, sectionValue);
            } else {
               WorldVoxilizedSectionMipper.mipSection(this.section, this.mapper);
            }

            this.section.setPosition(chunkX, sectionY, chunkZ);
            if (this.levelsInto != null) {
               this.levelsInto.writeVoxelized(this.section, this.fromLevel);
            } else {
               WorldUpdater.insertUpdate(this.engine, this.section);
            }
            this.stats.sectionsWritten.increment();
         }
      }

      this.stats.chunksWritten.increment();
      this.stats.writeNanos.add(System.nanoTime() - startedAt);
      this.startChunk();
   }

   private long voxelAt(int column, int blockY) {
      int span = this.cursor[column];

      int end;
      for(end = this.columnEndSpan[column]; span < end && this.spanTops[span] <= blockY; ++span) {
      }

      this.cursor[column] = span;
      long voxel;
      int changesAt;
      if (blockY < this.columnBottom[column]) {
         voxel = OPEN_AIR;
         changesAt = this.columnBottom[column];
      } else if (span < end) {
         voxel = this.spanVoxels[span];
         changesAt = this.spanTops[span];
      } else {
         voxel = OPEN_AIR;
         changesAt = Integer.MAX_VALUE;
      }

      if (changesAt < this.firstBlockY + this.waiting.length) {
         int height = changesAt - this.firstBlockY;
         this.nextWaiting[column] = this.waiting[height];
         this.waiting[height] = column + 1;
      }

      return voxel;
   }

   private boolean layerIsUniform() {
      long first = this.layerVoxels[0];

      for(int column = 1; column < this.columns; ++column) {
         if (this.layerVoxels[column] != first) {
            return false;
         }
      }

      return true;
   }

   private void writeColumn(long[] voxels, int base, int column, long voxel) {
      int origin = this.columnOrigin[column];
      int stride = this.columnStride[column];
      if (stride == 1) {
         voxels[base | origin] = voxel;
      } else {
         int originX = origin & 15;
         int originZ = origin >> 4;

         for(int z = originZ; z < originZ + stride; ++z) {
            for(int x = originX; x < originX + stride; ++x) {
               voxels[base | z << 4 | x] = voxel;
            }
         }

      }
   }

   private void startChunk() {
      this.columns = 0;
      this.spans = 0;
      this.occupiedTop = Integer.MIN_VALUE;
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
}
