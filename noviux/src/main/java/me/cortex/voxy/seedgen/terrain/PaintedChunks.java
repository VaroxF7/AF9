package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.SampleQuality;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public final class PaintedChunks {
   private static final int LIMIT = 16384;
   private static final TreeTemplate NOTHING = null;

   private PaintedChunks() {
   }

   static TreeGrower.Terrain terrain(SeedColumnSampler sampler, int seaLevel) {
      return new PaintedChunks.Terrain(sampler, seaLevel, false);
   }

   public static PaintedChunks.World read(WorldBasis basis, ChunkGenerator generator, Iterable<Holder<Biome>> biomes, int minY, int height, int seaLevel, boolean floating) {
      int features = 0;

      for(Holder<Biome> biome : biomes) {
         features += BiomeTrees.paintingFor(biome).size();
      }

      if (features == 0) {
         return null;
      } else {
         VoxySeedGen.LOGGER.info("Voxy SeedGen paints {} features of mods into the chunks of {} as they are drawn", features, basis.dimensionName());
         return new PaintedChunks.World(new TreeGrower.World(generator, minY, height, basis.level()), seaLevel, minY, basis.seed(), floating);
      }
   }

   private static final class Terrain implements TreeGrower.Terrain {
      private static final BlockState STONE = Blocks.STONE.defaultBlockState();
      private static final BlockState WATER = Blocks.WATER.defaultBlockState();
      private static final BlockState AIR = Blocks.AIR.defaultBlockState();
      private final SeedColumnSampler sampler;
      private final int seaLevel;
      private final boolean floating;
      private final Long2IntOpenHashMap heights = new Long2IntOpenHashMap();

      Terrain(SeedColumnSampler sampler, int seaLevel, boolean floating) {
         this.sampler = sampler;
         this.seaLevel = seaLevel;
         this.floating = floating;
         this.heights.defaultReturnValue(Integer.MIN_VALUE);
      }

      private int groundAt(int x, int z) {
         long key = BlockPos.asLong(x, 0, z);
         int known = this.heights.get(key);
         if (known != Integer.MIN_VALUE) {
            return known;
         } else {
            int surface = this.floating ? this.sampler.floatingSurfaceHeight(x, z) : this.sampler.surfaceHeight(x, z, SampleQuality.STANDARD, 1);
            this.heights.put(key, surface);
            return surface;
         }
      }

      public BlockState at(int x, int y, int z) {
         if (this.floating) {
            return this.sampler.solidAt(x, y, z) ? STONE : AIR;
         } else if (y <= this.groundAt(x, z)) {
            return STONE;
         } else {
            return y < this.seaLevel ? WATER : AIR;
         }
      }

      public int surface(Heightmap.Types type, int x, int z) {
         int ground = this.groundAt(x, z) + 1;
         int var10000;
         switch (type) {
            case OCEAN_FLOOR:
            case OCEAN_FLOOR_WG:
               var10000 = ground;
               break;
            default:
               var10000 = Math.max(ground, this.seaLevel);
         }

         return var10000;
      }
   }

   public static final class World {
      private final TreeGrower.World world;
      private final int seaLevel;
      private final int minY;
      private final long seed;
      private final ConcurrentHashMap<Long, Optional<TreeTemplate>> painted = new ConcurrentHashMap();
      private final Object brush = new Object();
      private static final boolean LOCK_EVERYTHING = "all".equalsIgnoreCase(System.getProperty("voxyseedgen.paintLock", ""));
      private final boolean floating;
      private static final AtomicLong ASKED = new AtomicLong();
      private static final AtomicLong SERIALISED = new AtomicLong();
      private static final AtomicLong SPAN_BEGAN = new AtomicLong();
      private static final long REPORT_EVERY = 4096L;
      private static final boolean PROBE = Boolean.getBoolean("voxyseedgen.paintProbe");

      World(TreeGrower.World world, int seaLevel, int minY, long seed, boolean floating) {
         this.world = world;
         this.floating = floating;
         this.seaLevel = seaLevel;
         this.minY = minY;
         this.seed = seed;
      }

      TreeTemplate at(SeedColumnSampler sampler, int chunkX, int chunkZ) {
         long key = (long)chunkX << 32 | (long)chunkZ & 4294967295L;
         Optional<TreeTemplate> known = (Optional)this.painted.get(key);
         if (known != null) {
            return (TreeTemplate)known.orElse(PaintedChunks.NOTHING);
         } else {
            Holder<Biome> biome = this.middleBiome(sampler, chunkX, chunkZ);
            List<Holder<PlacedFeature>> features = biome == null ? List.of() : BiomeTrees.paintingFor(biome);
            if (features.isEmpty()) {
               this.keep(key, Optional.empty());
               counted(false);
               return PaintedChunks.NOTHING;
            } else if (!LOCK_EVERYTHING && !BiomeTrees.paintingIsAMods(biome)) {
               known = Optional.ofNullable(this.paint(sampler, features, chunkX, chunkZ));
               this.keep(key, known);
               counted(false);
               return (TreeTemplate)known.orElse(PaintedChunks.NOTHING);
            } else {
               synchronized(this.brush) {
                  known = (Optional)this.painted.get(key);
                  if (known == null) {
                     known = Optional.ofNullable(this.paint(sampler, features, chunkX, chunkZ));
                     this.keep(key, known);
                  }

                  counted(true);
               }

               return (TreeTemplate)known.orElse(PaintedChunks.NOTHING);
            }
         }
      }

      private Holder<Biome> middleBiome(SeedColumnSampler sampler, int chunkX, int chunkZ) {
         int middleX = (chunkX << 4) + 8;
         int middleZ = (chunkZ << 4) + 8;
         int middleY = this.floating ? Math.max(sampler.floatingSurfaceHeight(middleX, middleZ), this.minY) : Math.max(sampler.surfaceHeight(middleX, middleZ, SampleQuality.STANDARD, 1), this.seaLevel);
         return sampler.biome(middleX, middleY, middleZ);
      }

      private static void counted(boolean underTheLock) {
         if (PROBE) {
            if (underTheLock) {
               SERIALISED.incrementAndGet();
            }

            long done = ASKED.incrementAndGet();
            long began = SPAN_BEGAN.get();
            if (began == 0L) {
               SPAN_BEGAN.compareAndSet(0L, System.nanoTime());
            } else if (done % 4096L == 0L) {
               long now = System.nanoTime();
               double seconds = Math.max(1.0E-9D, (double)(now - began) / 1.0E9D);
               SPAN_BEGAN.set(now);
               VoxySeedGen.LOGGER.info("[paint] {} chunks asked, {} painted one at a time ({}%), {} a second just now", new Object[]{done, SERIALISED.get(), Math.round(100.0D * (double)SERIALISED.get() / (double)done), Math.round(4096.0D / seconds)});
            }
         }
      }

      private void keep(long key, Optional<TreeTemplate> known) {
         if (this.painted.size() >= 16384) {
            this.painted.clear();
         }

         this.painted.put(key, known);
      }

      private TreeTemplate paint(SeedColumnSampler sampler, List<Holder<PlacedFeature>> features, int chunkX, int chunkZ) {
         TreeGrower.Grown grown = TreeGrower.paint(features, new PaintedChunks.Terrain(sampler, this.seaLevel, this.floating), this.world, (posx) -> sampler.biome(posx.getX(), posx.getY(), posx.getZ()), this.seed, chunkX, chunkZ);
         if (grown.isEmpty()) {
            return PaintedChunks.NOTHING;
         } else {
            List<BlockPos> positions = new ArrayList(grown.positions().size());

            for(BlockPos pos : grown.positions()) {
               positions.add(new BlockPos(pos.getX() - (chunkX << 4), pos.getY() - this.minY, pos.getZ() - (chunkZ << 4)));
            }

            return TreeTemplate.placed("painted chunk", positions, grown.states());
         }
      }
   }
}
