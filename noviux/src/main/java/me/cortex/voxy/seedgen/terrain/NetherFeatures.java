package me.cortex.voxy.seedgen.terrain;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;

public final class NetherFeatures {
   private static final int FUNGUS_GRID = 8;
   private static final int FUNGUS_JITTER = 3;
   private static final double FUNGUS_CHANCE = 0.5D;
   private static final int BASTION_Y = 33;
   private static final int COLUMN_GRID = 6;
   private static final int COLUMN_JITTER = 2;
   private static final double COLUMN_CHANCE = 0.85D;
   private static final double COLUMN_LARGE_SHARE = 0.3333333333333333D;
   private static final int COLUMN_SMALL_MIN_HEIGHT = 1;
   private static final int COLUMN_SMALL_MAX_HEIGHT = 4;
   private static final int COLUMN_SMALL_REACH = 1;
   private static final int COLUMN_LARGE_MIN_HEIGHT = 5;
   private static final int COLUMN_LARGE_MAX_HEIGHT = 10;
   private static final int COLUMN_LARGE_MIN_REACH = 2;
   private static final int COLUMN_LARGE_MAX_REACH = 3;
   private static final int FIRE_GRID = 8;
   private static final double FIRE_CHANCE = 0.6D;
   private static final int FORTRESS_WEIGHT = 2;
   private static final int BASTION_WEIGHT = 3;
   private static final int PICK_FORTRESS = 0;
   private static final long SALT_FUNGUS_PRESENT = -7046029254386353131L;
   private static final long SALT_FUNGUS_VARIANT = -4417276706812531889L;
   private static final long SALT_FUNGUS_ROTATION = 1609587929392839161L;
   private static final long SALT_FUNGUS_X = 2870177450012600261L;
   private static final long SALT_FUNGUS_Z = -8796714831421723037L;
   private static final long SALT_FOSSIL_VARIANT = 2685821657736338717L;
   private static final long SALT_FOSSIL_ROTATION = -7046029288634856825L;
   private static final long SALT_BASTION_VARIANT = -2960836687051489901L;
   private static final long SALT_COLUMN_PRESENT = 5723192343730189457L;
   private static final long SALT_COLUMN_SIZE = 2129725606500045391L;
   private static final long SALT_COLUMN_HEIGHT = -4658895280553007687L;
   private static final long SALT_COLUMN_X = -7723592293110705685L;
   private static final long SALT_COLUMN_Z = 2685821657736338718L;
   private static final long SALT_FIRE_PRESENT = -6752110988234923001L;
   private static final List<TreeTemplate> CRIMSON = new ArrayList();
   private static final List<TreeTemplate> WARPED = new ArrayList();
   private static final List<TreeTemplate> FOSSILS = new ArrayList();
   private static final List<TreeTemplate> BASTIONS = new ArrayList();
   private static volatile boolean loaded;
   private static final AtomicLong COLUMNS_PLACED = new AtomicLong();
   private static final AtomicLong FIRES_PLACED = new AtomicLong();
   private static final AtomicLong FUNGI_PLACED = new AtomicLong();
   private static final AtomicLong FOSSILS_PLACED = new AtomicLong();
   private static final AtomicLong BASTIONS_PLACED = new AtomicLong();
   private static final AtomicLong FORTRESS_SITES = new AtomicLong();
   private static final AtomicLong FORTRESS_COLUMNS = new AtomicLong();
   private static final AtomicLong FORTRESSES_SOLVED = new AtomicLong();
   private static final int FORTRESS_REACH = 131;
   private static final ThreadLocal<NetherFeatures.ComplexMemo> MEMOS = ThreadLocal.withInitial(NetherFeatures.ComplexMemo::new);
   private static final int COMPLEX_CACHE_LIMIT = 256;

   private NetherFeatures() {
   }

   public static synchronized void load() {
      if (!loaded) {
         for(int i = 1; i <= 3; ++i) {
            add(CRIMSON, read("crimson_tree_" + i));
            add(WARPED, read("warped_tree_" + i));
            add(FOSSILS, read("nether_fossil_" + i));
         }

         for(String name : new String[]{"bastion_housing", "bastion_hoglinstables", "bastion_treasure", "bastion_bridge"}) {
            add(BASTIONS, read(name));
         }

         VoxySeedGen.LOGGER.debug("Voxy SeedGen loaded Nether captures: {} crimson, {} warped, {} fossils, {} bastions (reach {})", new Object[]{CRIMSON.size(), WARPED.size(), FOSSILS.size(), BASTIONS.size(), maxRadius(BASTIONS)});
         loaded = true;
      }
   }

   public static String summary() {
      return String.format("nether features: fungi %d, fossils %d, basalt %d, fire %d, bastion %d, fortress %d cols from %d solved", FUNGI_PLACED.get(), FOSSILS_PLACED.get(), COLUMNS_PLACED.get(), FIRES_PLACED.get(), BASTIONS_PLACED.get(), FORTRESS_COLUMNS.get(), FORTRESSES_SOLVED.get());
   }

   private static void add(List<TreeTemplate> into, TreeTemplate template) {
      if (template != null) {
         into.add(template);
      }

   }

   private static TreeTemplate read(String name) {
      String path = "/assets/voxyseedgen/nether/" + name + ".nbt";

      try {
         InputStream in = NetherFeatures.class.getResourceAsStream(path);

         TreeTemplate var8;
         label50: {
            try {
               if (in == null) {
                  VoxySeedGen.LOGGER.warn("Voxy SeedGen missing Nether capture {}", path);
                  var8 = null;
                  break label50;
               }

               var8 = TreeTemplate.load(name, in);
            } catch (Throwable var6) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var5) {
                     var6.addSuppressed(var5);
                  }
               }

               throw var6;
            }

            if (in != null) {
               in.close();
            }

            return var8;
         }

         if (in != null) {
            in.close();
         }

         return var8;
      } catch (Exception var7) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read Nether capture {}: {}", path, var7.toString());
         return null;
      }
   }

   public static boolean sample(long seed, SeedColumnSampler sampler, NetherGround ground, NetherBiomes biome, int worldX, int worldZ, NetherFeatures.Cover out, boolean vegetationEnabled, boolean structuresEnabled, NetherFeatures.ReadTrees readTrees) {
      out.clear();
      if (loaded && (vegetationEnabled || structuresEnabled)) {
         if (structuresEnabled && sampleComplex(seed, sampler, ground, worldX, worldZ, out)) {
            return true;
         } else if (biome == null) {
            return vegetationEnabled && readTrees != null && readTrees.sample(seed, worldX, worldZ, out);
         } else if (vegetationEnabled && biome == NetherBiomes.BASALT_DELTAS && sampleBasaltColumn(seed, ground, worldX, worldZ, out)) {
            return true;
         } else if (structuresEnabled && biome == NetherBiomes.SOUL_SAND_VALLEY && sampleFossil(seed, ground, worldX, worldZ, out)) {
            return true;
         } else if (vegetationEnabled && sampleFungus(seed, ground, biome, worldX, worldZ, out)) {
            return true;
         } else {
            return vegetationEnabled && sampleFire(seed, ground, worldX, worldZ, out);
         }
      } else {
         return false;
      }
   }

   private static boolean sampleBasaltColumn(long seed, NetherGround ground, int worldX, int worldZ, NetherFeatures.Cover out) {
      int reach = 5;
      int minCellX = Math.floorDiv(worldX - reach, 6);
      int maxCellX = Math.floorDiv(worldX + reach, 6);
      int minCellZ = Math.floorDiv(worldZ - reach, 6);
      int maxCellZ = Math.floorDiv(worldZ + reach, 6);

      for(int cellX = minCellX; cellX <= maxCellX; ++cellX) {
         for(int cellZ = minCellZ; cellZ <= maxCellZ; ++cellZ) {
            if (!(hash01(seed, cellX, cellZ, 5723192343730189457L) >= 0.85D)) {
               boolean large = hash01(seed, cellX, cellZ, 2129725606500045391L) < 0.3333333333333333D;
               double roll = hash01(seed, cellX, cellZ, -4658895280553007687L);
               int radius = large ? 2 + (int)(roll * 2.0D) : 1;
               int height = large ? 5 + (int)(roll * 6.0D) : 1 + (int)(roll * 4.0D);
               int centreX = cellX * 6 + columnJitter(seed, cellX, cellZ, -7723592293110705685L);
               int centreZ = cellZ * 6 + columnJitter(seed, cellX, cellZ, 2685821657736338718L);
               int dx = worldX - centreX;
               int dz = worldZ - centreZ;
               if (dx * dx + dz * dz <= radius * radius) {
                  int floor = ground.floorAt(centreX, centreZ);
                  if (floor != Integer.MIN_VALUE) {
                     out.shape = NetherFeatures.Shape.BASALT_COLUMN;
                     out.base = floor + 1;
                     out.shapeTop = floor + 1 + height;
                     COLUMNS_PLACED.incrementAndGet();
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private static boolean sampleFire(long seed, NetherGround ground, int worldX, int worldZ, NetherFeatures.Cover out) {
      int cellX = Math.floorDiv(worldX, 8);
      int cellZ = Math.floorDiv(worldZ, 8);
      if (hash01(seed, cellX, cellZ, -6752110988234923001L) >= 0.6D) {
         return false;
      } else if (worldX == cellX * 8 && worldZ == cellZ * 8) {
         int floor = ground.floorAt(worldX, worldZ);
         if (floor == Integer.MIN_VALUE) {
            return false;
         } else {
            out.shape = NetherFeatures.Shape.FIRE;
            out.base = floor + 1;
            out.shapeTop = floor + 2;
            FIRES_PLACED.incrementAndGet();
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean sampleFungus(long seed, NetherGround ground, NetherBiomes biome, int worldX, int worldZ, NetherFeatures.Cover out) {
      List<TreeTemplate> templates = biome == NetherBiomes.CRIMSON_FOREST ? CRIMSON : (biome == NetherBiomes.WARPED_FOREST ? WARPED : null);
      if (templates != null && !templates.isEmpty()) {
         int reach = 3 + maxRadius(templates);
         int minCellX = Math.floorDiv(worldX - reach, 8);
         int maxCellX = Math.floorDiv(worldX + reach, 8);
         int minCellZ = Math.floorDiv(worldZ - reach, 8);
         int maxCellZ = Math.floorDiv(worldZ + reach, 8);

         for(int cellX = minCellX; cellX <= maxCellX; ++cellX) {
            for(int cellZ = minCellZ; cellZ <= maxCellZ; ++cellZ) {
               if (!(hash01(seed, cellX, cellZ, -7046029254386353131L) >= 0.5D)) {
                  int centreX = cellX * 8 + jitter(seed, cellX, cellZ, 2870177450012600261L);
                  int centreZ = cellZ * 8 + jitter(seed, cellX, cellZ, -8796714831421723037L);
                  TreeTemplate template = (TreeTemplate)templates.get((int)(hash01(seed, cellX, cellZ, -4417276706812531889L) * (double)templates.size()));
                  int rotation = (int)(hash01(seed, cellX, cellZ, 1609587929392839161L) * 4.0D);
                  TreeTemplate.Column spans = template.columnAt(rotation, worldX - centreX, worldZ - centreZ);
                  if (spans != null && spans.spans().length != 0) {
                     int floor = ground.floorAt(centreX, centreZ);
                     if (floor != Integer.MIN_VALUE) {
                        out.spans = spans;
                        out.base = floor + 1;
                        FUNGI_PLACED.incrementAndGet();
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean sampleFossil(long seed, NetherGround ground, int worldX, int worldZ, NetherFeatures.Cover out) {
      if (FOSSILS.isEmpty()) {
         return false;
      } else {
         int reach = maxRadius(FOSSILS);
         int reachChunks = (reach >> 4) + 1;
         int spacing = Structures.Set.NETHER_FOSSIL.spacing;
         int chunkX = worldX >> 4;
         int chunkZ = worldZ >> 4;

         for(int regionX = Math.floorDiv(chunkX - reachChunks, spacing); regionX <= Math.floorDiv(chunkX + reachChunks, spacing); ++regionX) {
            for(int regionZ = Math.floorDiv(chunkZ - reachChunks, spacing); regionZ <= Math.floorDiv(chunkZ + reachChunks, spacing); ++regionZ) {
               long site = Structures.siteInRegion(seed, Structures.Set.NETHER_FOSSIL, regionX, regionZ);
               int siteChunkX = Structures.chunkX(site);
               int siteChunkZ = Structures.chunkZ(site);
               int centreX = (siteChunkX << 4) + 8;
               int centreZ = (siteChunkZ << 4) + 8;
               if (Math.abs(worldX - centreX) <= reach && Math.abs(worldZ - centreZ) <= reach) {
                  TreeTemplate template = (TreeTemplate)FOSSILS.get((int)(hash01(seed, siteChunkX, siteChunkZ, 2685821657736338717L) * (double)FOSSILS.size()));
                  int rotation = (int)(hash01(seed, siteChunkX, siteChunkZ, -7046029288634856825L) * 4.0D);
                  TreeTemplate.Column spans = template.columnAt(rotation, worldX - centreX, worldZ - centreZ);
                  if (spans != null && spans.spans().length != 0) {
                     int floor = ground.floorAt(centreX, centreZ);
                     if (floor != Integer.MIN_VALUE) {
                        out.spans = spans;
                        out.base = floor + 1;
                        FOSSILS_PLACED.incrementAndGet();
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static boolean sampleComplex(long seed, SeedColumnSampler sampler, NetherGround ground, int worldX, int worldZ, NetherFeatures.Cover out) {
      int reach = Math.max(maxRadius(BASTIONS), 131);
      int reachChunks = (reach >> 4) + 1;
      int spacing = Structures.Set.NETHER_COMPLEX.spacing;
      int chunkX = worldX >> 4;
      int chunkZ = worldZ >> 4;

      for(int regionX = Math.floorDiv(chunkX - reachChunks, spacing); regionX <= Math.floorDiv(chunkX + reachChunks, spacing); ++regionX) {
         for(int regionZ = Math.floorDiv(chunkZ - reachChunks, spacing); regionZ <= Math.floorDiv(chunkZ + reachChunks, spacing); ++regionZ) {
            NetherFeatures.Complex complex = complexIn(seed, sampler, ground, regionX, regionZ);
            if (complex.bastion) {
               if (!BASTIONS.isEmpty() && Math.abs(worldX - complex.centreX) <= maxRadius(BASTIONS) && Math.abs(worldZ - complex.centreZ) <= maxRadius(BASTIONS) && placeBastion(seed, complex.siteChunkX, complex.siteChunkZ, complex.centreX, complex.centreZ, worldX, worldZ, out)) {
                  return true;
               }
            } else {
               NetherFortress.Placed piece = complex.layout.pieceAt(worldX, worldZ);
               if (piece != null) {
                  out.fortress = piece;
                  out.base = NetherFortressShapes.bottomOf(piece);
                  out.shapeTop = NetherFortressShapes.topOf(piece);
                  FORTRESS_COLUMNS.incrementAndGet();
                  return true;
               }
            }
         }
      }

      return false;
   }

   private static NetherFeatures.Complex complexIn(long seed, SeedColumnSampler sampler, NetherGround ground, int regionX, int regionZ) {
      long key = (long)regionX << 32 ^ (long)regionZ & 4294967295L;
      NetherFeatures.Complexes complexes = ground.complexes();
      NetherFeatures.ComplexMemo memo = (NetherFeatures.ComplexMemo)MEMOS.get();
      NetherFeatures.Complex memoed = memo.get(complexes, key);
      if (memoed != null) {
         return memoed;
      } else {
         NetherFeatures.Complex shared = (NetherFeatures.Complex)complexes.solved.get(key);
         if (shared == null) {
            long site = Structures.siteInRegion(seed, Structures.Set.NETHER_COMPLEX, regionX, regionZ);
            int siteChunkX = Structures.chunkX(site);
            int siteChunkZ = Structures.chunkZ(site);
            boolean bastion = bastionWins(seed, sampler, siteChunkX, siteChunkZ, (siteChunkX << 4) + 8, (siteChunkZ << 4) + 8);
            shared = new NetherFeatures.Complex(siteChunkX, siteChunkZ, bastion, bastion ? null : NetherFortress.solve(seed, siteChunkX, siteChunkZ));
            if (!bastion) {
               FORTRESSES_SOLVED.incrementAndGet();
            }

            if (complexes.solved.size() > 256) {
               complexes.solved.clear();
            }

            complexes.solved.put(key, shared);
         }

         memo.put(complexes, key, shared);
         return shared;
      }
   }

   private static boolean placeBastion(long seed, int siteChunkX, int siteChunkZ, int centreX, int centreZ, int worldX, int worldZ, NetherFeatures.Cover out) {
      TreeTemplate template = (TreeTemplate)BASTIONS.get((int)(hash01(seed, siteChunkX, siteChunkZ, -2960836687051489901L) * (double)BASTIONS.size()));
      int rotation = Structures.rotationAt(seed, siteChunkX, siteChunkZ);
      TreeTemplate.Column spans = template.columnAt(rotation, worldX - centreX, worldZ - centreZ);
      if (spans != null && spans.spans().length != 0) {
         out.spans = spans;
         out.base = 33;
         BASTIONS_PLACED.incrementAndGet();
         return true;
      } else {
         return false;
      }
   }

   private static boolean bastionWins(long seed, SeedColumnSampler sampler, int siteChunkX, int siteChunkZ, int centreX, int centreZ) {
      int pick = Structures.weightedPick(seed, siteChunkX, siteChunkZ, 2, 3);
      if (NetherBiomes.at(sampler, centreX, centreZ) == NetherBiomes.BASALT_DELTAS) {
         FORTRESS_SITES.incrementAndGet();
         return false;
      } else if (pick == 0) {
         FORTRESS_SITES.incrementAndGet();
         return false;
      } else {
         return true;
      }
   }

   private static int maxRadius(List<TreeTemplate> templates) {
      int max = 0;

      for(TreeTemplate template : templates) {
         max = Math.max(max, template.maxRadius());
      }

      return max;
   }

   private static int columnJitter(long seed, int cellX, int cellZ, long salt) {
      return (int)(hash01(seed, cellX, cellZ, salt) * 5.0D) - 2;
   }

   private static int jitter(long seed, int cellX, int cellZ, long salt) {
      return (int)(hash01(seed, cellX, cellZ, salt) * 7.0D) - 3;
   }

   private static double hash01(long seed, int cellX, int cellZ, long salt) {
      long h = seed ^ salt;
      h ^= (long)cellX * -7046029254386353131L;
      h ^= (long)cellZ * -4417276706812531889L;
      h ^= h >>> 33;
      h *= -49064778989728563L;
      h ^= h >>> 33;
      h *= -4265267296055464877L;
      h ^= h >>> 33;
      return (double)(h >>> 11) * (double)1.110223E-16F;
   }

   private static final class Complex {
      final int siteChunkX;
      final int siteChunkZ;
      final int centreX;
      final int centreZ;
      final boolean bastion;
      final NetherFortress.Layout layout;

      Complex(int siteChunkX, int siteChunkZ, boolean bastion, NetherFortress.Layout layout) {
         this.siteChunkX = siteChunkX;
         this.siteChunkZ = siteChunkZ;
         this.centreX = (siteChunkX << 4) + 8;
         this.centreZ = (siteChunkZ << 4) + 8;
         this.bastion = bastion;
         this.layout = layout;
      }
   }

   private static final class ComplexMemo {
      private final long[] keys = new long[4];
      private final NetherFeatures.Complex[] values = new NetherFeatures.Complex[4];
      private NetherFeatures.Complexes owner;

      NetherFeatures.Complex get(NetherFeatures.Complexes complexes, long key) {
         if (this.owner != complexes) {
            return null;
         } else {
            for(int i = 0; i < this.keys.length; ++i) {
               if (this.keys[i] == key && this.values[i] != null) {
                  return this.values[i];
               }
            }

            return null;
         }
      }

      void put(NetherFeatures.Complexes complexes, long key, NetherFeatures.Complex value) {
         if (this.owner != complexes) {
            Arrays.fill(this.values, (Object)null);
            this.owner = complexes;
         }

         int slot = (int)(key ^ key >>> 32) & 3;
         this.keys[slot] = key;
         this.values[slot] = value;
      }
   }

   public static final class Complexes {
      private final ConcurrentHashMap<Long, NetherFeatures.Complex> solved = new ConcurrentHashMap();
   }

   public static final class Cover {
      public TreeTemplate.Column spans;
      public int base;
      public NetherFeatures.Shape shape = NetherFeatures.Shape.NONE;
      public int shapeTop;
      public NetherFortress.Placed fortress;
      public TreeCover.Canopy canopy;

      void clear() {
         this.spans = null;
         this.base = 0;
         this.shape = NetherFeatures.Shape.NONE;
         this.shapeTop = 0;
         this.fortress = null;
         this.canopy = null;
      }
   }

   public static final class ReadTrees implements TreeCover.Ground {
      private final NetherGround ground;
      private final DimensionBiomes biomes;
      private final TreeCover.Canopy canopy = new TreeCover.Canopy();

      ReadTrees(NetherGround ground, DimensionBiomes biomes) {
         this.ground = ground;
         this.biomes = biomes;
      }

      public int surfaceTopAt(int blockX, int blockZ) {
         int floor = this.ground.floorAt(blockX, blockZ);
         return floor == Integer.MIN_VALUE ? Integer.MIN_VALUE : floor + 1;
      }

      public int waterTop() {
         return Integer.MIN_VALUE;
      }

      public TreeCover.Rule rulesAt(int blockX, int blockZ) {
         return BiomeTrees.ruleFor(this.biomes.at(blockX, blockZ));
      }

      boolean sample(long seed, int worldX, int worldZ, NetherFeatures.Cover out) {
         if (!TreeCover.sample(seed, worldX, worldZ, 0, (TreeCover.Rule)null, this, this.canopy)) {
            return false;
         } else if (this.canopy.template != null) {
            out.spans = this.canopy.template;
            out.base = this.canopy.templateBase;
            return true;
         } else if (this.canopy.species != null && this.canopy.leafTop > this.canopy.leafBottom) {
            out.canopy = this.canopy;
            return true;
         } else {
            return false;
         }
      }
   }

   public static enum Shape {
      NONE,
      BASALT_COLUMN,
      FIRE;
   }
}
