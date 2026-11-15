package me.cortex.voxy.seedgen.terrain;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;

public final class EndFeatures {
   private static final int CHORUS_GRID = 8;
   private static final int CHORUS_JITTER = 3;
   private static final double CHORUS_CHANCE = 0.5D;
   private static final double GATEWAY_CHANCE = 0.0014285714285714286D;
   private static final int GATEWAY_MIN_LIFT = 3;
   private static final int GATEWAY_MAX_LIFT = 9;
   private static final int CITY_MIN_Y = 60;
   private static final int CITY_PROBE_SPAN = 5;
   private static final int CITY_ANCHOR_IN_CHUNK = 7;
   private static final long SALT_CHORUS_PRESENT = -7046029254386353131L;
   private static final long SALT_CHORUS_VARIANT = -4417276706812531889L;
   private static final long SALT_CHORUS_ROTATION = 1609587929392839161L;
   private static final long SALT_CHORUS_X = 2870177450012600261L;
   private static final long SALT_CHORUS_Z = -8796714831421723037L;
   private static final long SALT_GATEWAY = -2960836687051489901L;
   private static final long SALT_GATEWAY_LIFT = -6884282663029611473L;
   private static final long SALT_CITY_VARIANT = 2685821657736338717L;
   private static final List<TreeTemplate> CHORUS = new ArrayList();
   private static final List<TreeTemplate> CITIES = new ArrayList();
   private static TreeTemplate gateway;
   private static volatile boolean loaded;
   private static final AtomicLong COLUMNS = new AtomicLong();
   private static final AtomicLong HIGHLAND_COLUMNS = new AtomicLong();
   private static final AtomicLong CHORUS_PLACED = new AtomicLong();
   private static final AtomicLong GATEWAYS_PLACED = new AtomicLong();
   private static final AtomicLong CITIES_NEAR = new AtomicLong();
   private static final AtomicLong CITIES_REJECTED = new AtomicLong();
   private static final AtomicLong CITIES_PLACED = new AtomicLong();
   private static final int NO_CITY = Integer.MIN_VALUE;
   private static final EndFeatures.City NO_CITY_SITE = new EndFeatures.City(Integer.MIN_VALUE, 0, (TreeTemplate)null);

   private EndFeatures() {
   }

   public static synchronized void load() {
      if (!loaded) {
         for(int i = 1; i <= 5; ++i) {
            TreeTemplate template = read("chorus" + i);
            if (template != null) {
               CHORUS.add(template);
            }
         }

         for(String name : new String[]{"end_city_small", "end_city_mid"}) {
            TreeTemplate template = read(name);
            if (template != null) {
               CITIES.add(template);
            }
         }

         gateway = read("end_gateway");
         VoxySeedGen.LOGGER.debug("Voxy SeedGen loaded End captures: {} chorus (reach {}), {} cities (reach {}), gateway {}", new Object[]{CHORUS.size(), maxRadius(CHORUS), CITIES.size(), maxRadius(CITIES), gateway != null ? "yes" : "missing"});
         loaded = true;
      }
   }

   public static String summary() {
      return String.format("end features: %d cols, %d highlands, chorus %d, gateway %d, city %d placed of %d near (%d failed biome or y%d)", COLUMNS.get(), HIGHLAND_COLUMNS.get(), CHORUS_PLACED.get(), GATEWAYS_PLACED.get(), CITIES_PLACED.get(), CITIES_NEAR.get(), CITIES_REJECTED.get(), 60);
   }

   private static TreeTemplate read(String name) {
      String path = "/assets/voxyseedgen/end/" + name + ".nbt";

      try {
         InputStream in = EndFeatures.class.getResourceAsStream(path);

         TreeTemplate var8;
         label50: {
            try {
               if (in == null) {
                  VoxySeedGen.LOGGER.warn("Voxy SeedGen missing End capture {}", path);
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
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read End capture {}: {}", path, var7.toString());
         return null;
      }
   }

   public static boolean sample(long seed, SeedColumnSampler sampler, EndGround ground, int worldX, int worldZ, EndFeatures.Cover out, boolean vegetationEnabled, boolean structuresEnabled) {
      out.clear();
      if (loaded && (vegetationEnabled || structuresEnabled)) {
         COLUMNS.incrementAndGet();
         if (structuresEnabled && sampleCity(seed, sampler, ground, worldX, worldZ, out)) {
            return true;
         } else if (EndBiomes.at(sampler, worldX, worldZ) != EndBiomes.HIGHLANDS) {
            return false;
         } else {
            HIGHLAND_COLUMNS.incrementAndGet();
            if (structuresEnabled && sampleGateway(seed, ground, worldX, worldZ, out)) {
               return true;
            } else {
               return vegetationEnabled && sampleChorus(seed, ground, worldX, worldZ, out);
            }
         }
      } else {
         return false;
      }
   }

   public static boolean sampleOverVoid(long seed, SeedColumnSampler sampler, EndGround ground, int worldX, int worldZ, EndFeatures.Cover out, boolean structuresEnabled) {
      out.clear();
      return loaded && structuresEnabled && sampleCity(seed, sampler, ground, worldX, worldZ, out);
   }

   public static boolean cityReaches(long seed, SeedColumnSampler sampler, EndGround ground, int originX, int originZ, int spanBlocks) {
      if (loaded && !CITIES.isEmpty()) {
         int reach = maxRadius(CITIES);
         int spacing = Structures.Set.END_CITY.spacing;
         int minChunkX = originX - reach >> 4;
         int maxChunkX = originX + spanBlocks + reach >> 4;
         int minChunkZ = originZ - reach >> 4;
         int maxChunkZ = originZ + spanBlocks + reach >> 4;

         for(int regionX = Math.floorDiv(minChunkX, spacing); regionX <= Math.floorDiv(maxChunkX, spacing); ++regionX) {
            for(int regionZ = Math.floorDiv(minChunkZ, spacing); regionZ <= Math.floorDiv(maxChunkZ, spacing); ++regionZ) {
               long site = Structures.siteInRegion(seed, Structures.Set.END_CITY, regionX, regionZ);
               int originSiteX = (Structures.chunkX(site) << 4) + 7;
               int originSiteZ = (Structures.chunkZ(site) << 4) + 7;
               if (originSiteX + reach >= originX && originSiteX - reach < originX + spanBlocks && originSiteZ + reach >= originZ && originSiteZ - reach < originZ + spanBlocks && ground.cities().at(seed, sampler, ground, site).base() != Integer.MIN_VALUE) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static EndFeatures.City solveCity(long seed, SeedColumnSampler sampler, EndGround ground, long site) {
      int siteChunkX = Structures.chunkX(site);
      int siteChunkZ = Structures.chunkZ(site);
      int originX = (siteChunkX << 4) + 7;
      int originZ = (siteChunkZ << 4) + 7;
      if (!Structures.carriesStructure(seed, Structures.Set.END_CITY, siteChunkX, siteChunkZ)) {
         return NO_CITY_SITE;
      } else {
         EndBiomes biome = EndBiomes.at(sampler, originX, originZ);
         if (biome != EndBiomes.HIGHLANDS && biome != EndBiomes.MIDLANDS) {
            return NO_CITY_SITE;
         } else {
            int rotation = Structures.rotationAt(seed, siteChunkX, siteChunkZ);
            int base = lowestCorner(ground, originX, originZ, rotation);
            if (base < 60) {
               return NO_CITY_SITE;
            } else {
               TreeTemplate template = (TreeTemplate)CITIES.get((int)(hash01(seed, siteChunkX, siteChunkZ, 2685821657736338717L) * (double)CITIES.size()));
               return new EndFeatures.City(base, rotation, template);
            }
         }
      }
   }

   private static boolean sampleCity(long seed, SeedColumnSampler sampler, EndGround ground, int worldX, int worldZ, EndFeatures.Cover out) {
      if (CITIES.isEmpty()) {
         return false;
      } else {
         int reach = maxRadius(CITIES);
         int reachChunks = (reach >> 4) + 1;
         int spacing = Structures.Set.END_CITY.spacing;
         int chunkX = worldX >> 4;
         int chunkZ = worldZ >> 4;

         for(int regionX = Math.floorDiv(chunkX - reachChunks, spacing); regionX <= Math.floorDiv(chunkX + reachChunks, spacing); ++regionX) {
            for(int regionZ = Math.floorDiv(chunkZ - reachChunks, spacing); regionZ <= Math.floorDiv(chunkZ + reachChunks, spacing); ++regionZ) {
               long site = Structures.siteInRegion(seed, Structures.Set.END_CITY, regionX, regionZ);
               int siteChunkX = Structures.chunkX(site);
               int siteChunkZ = Structures.chunkZ(site);
               int originX = (siteChunkX << 4) + 7;
               int originZ = (siteChunkZ << 4) + 7;
               if (Math.abs(worldX - originX) <= reach && Math.abs(worldZ - originZ) <= reach) {
                  CITIES_NEAR.incrementAndGet();
                  EndFeatures.City city = ground.cities().at(seed, sampler, ground, site);
                  if (city.base() == Integer.MIN_VALUE) {
                     CITIES_REJECTED.incrementAndGet();
                  } else {
                     TreeTemplate.Column column = city.template().columnAt(city.rotation(), worldX - originX, worldZ - originZ);
                     if (column != null && column.spans().length != 0) {
                        out.spans = column;
                        out.base = city.base() + 1;
                        CITIES_PLACED.incrementAndGet();
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static int lowestCorner(EndGround ground, int originX, int originZ, int rotation) {
      int spanX = rotation != 1 && rotation != 2 ? 5 : -5;
      int spanZ = rotation != 2 && rotation != 3 ? 5 : -5;
      int lowest = Integer.MAX_VALUE;

      for(int stepX = 0; stepX <= 1; ++stepX) {
         for(int stepZ = 0; stepZ <= 1; ++stepZ) {
            int height = ground.surfaceAt(originX + stepX * spanX, originZ + stepZ * spanZ);
            if (height == Integer.MIN_VALUE) {
               return Integer.MIN_VALUE;
            }

            lowest = Math.min(lowest, height);
         }
      }

      return lowest;
   }

   private static boolean sampleChorus(long seed, EndGround ground, int worldX, int worldZ, EndFeatures.Cover out) {
      if (CHORUS.isEmpty()) {
         return false;
      } else {
         int reach = 3 + maxRadius(CHORUS);
         int minCellX = Math.floorDiv(worldX - reach, 8);
         int maxCellX = Math.floorDiv(worldX + reach, 8);
         int minCellZ = Math.floorDiv(worldZ - reach, 8);
         int maxCellZ = Math.floorDiv(worldZ + reach, 8);

         for(int cellX = minCellX; cellX <= maxCellX; ++cellX) {
            for(int cellZ = minCellZ; cellZ <= maxCellZ; ++cellZ) {
               if (!(hash01(seed, cellX, cellZ, -7046029254386353131L) >= 0.5D)) {
                  int centreX = cellX * 8 + jitter(seed, cellX, cellZ, 2870177450012600261L);
                  int centreZ = cellZ * 8 + jitter(seed, cellX, cellZ, -8796714831421723037L);
                  TreeTemplate template = (TreeTemplate)CHORUS.get((int)(hash01(seed, cellX, cellZ, -4417276706812531889L) * (double)CHORUS.size()));
                  int rotation = (int)(hash01(seed, cellX, cellZ, 1609587929392839161L) * 4.0D);
                  TreeTemplate.Column column = template.columnAt(rotation, worldX - centreX, worldZ - centreZ);
                  if (column != null && column.spans().length != 0) {
                     int base = ground.surfaceAt(centreX, centreZ);
                     if (base != Integer.MIN_VALUE) {
                        out.spans = column;
                        out.base = base + 1;
                        CHORUS_PLACED.incrementAndGet();
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static boolean sampleGateway(long seed, EndGround ground, int worldX, int worldZ, EndFeatures.Cover out) {
      if (gateway == null) {
         return false;
      } else {
         int chunkX = worldX >> 4;
         int chunkZ = worldZ >> 4;
         if (hash01(seed, chunkX, chunkZ, -2960836687051489901L) >= 0.0014285714285714286D) {
            return false;
         } else {
            int centreX = (chunkX << 4) + 8;
            int centreZ = (chunkZ << 4) + 8;
            TreeTemplate.Column column = gateway.columnAt(0, worldX - centreX, worldZ - centreZ);
            if (column != null && column.spans().length != 0) {
               int base = ground.surfaceAt(centreX, centreZ);
               if (base == Integer.MIN_VALUE) {
                  return false;
               } else {
                  int lift = 3 + (int)(hash01(seed, chunkX, chunkZ, -6884282663029611473L) * 7.0D);
                  out.spans = column;
                  out.base = base + 1 + lift;
                  GATEWAYS_PLACED.incrementAndGet();
                  return true;
               }
            } else {
               return false;
            }
         }
      }
   }

   public static int maxChorusRadius() {
      return maxRadius(CHORUS) + 3;
   }

   private static int maxRadius(List<TreeTemplate> templates) {
      int max = 0;

      for(TreeTemplate template : templates) {
         max = Math.max(max, template.maxRadius());
      }

      return max;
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

   public static final class Cities {
      private static final int LIMIT = 16384;
      private final ConcurrentHashMap<Long, EndFeatures.City> solved = new ConcurrentHashMap();

      EndFeatures.City at(long seed, SeedColumnSampler sampler, EndGround ground, long site) {
         EndFeatures.City city = (EndFeatures.City)this.solved.get(site);
         if (city == null) {
            city = EndFeatures.solveCity(seed, sampler, ground, site);
            if (this.solved.size() >= 16384) {
               this.solved.clear();
            }

            this.solved.putIfAbsent(site, city);
         }

         return city;
      }
   }

   private static record City(int base, int rotation, TreeTemplate template) {
   }

   public static final class Cover {
      public TreeTemplate.Column spans;
      public int base;
      public TreeCover.Canopy canopy;

      void clear() {
         this.spans = null;
         this.base = 0;
         this.canopy = null;
      }
   }
}
