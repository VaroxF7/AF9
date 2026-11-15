package me.cortex.voxy.seedgen.terrain;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

public final class Structures {
   private static final long X_MUL = 341873128712L;
   private static final long Z_MUL = 132897987541L;
   private static final long LCG_MUL = 25214903917L;
   private static final long LCG_ADD = 11L;
   private static final long LCG_MASK = 281474976710655L;
   static final Structures.Set[] OVERWORLD = new Structures.Set[]{Structures.Set.VILLAGE, Structures.Set.DESERT_PYRAMID, Structures.Set.JUNGLE_TEMPLE, Structures.Set.SWAMP_HUT, Structures.Set.IGLOO, Structures.Set.WOODLAND_MANSION, Structures.Set.OCEAN_MONUMENT, Structures.Set.PILLAGER_OUTPOST};
   private static final Map<Structures.Set, TreeTemplate[]> TEMPLATES = new EnumMap(Structures.Set.class);
   private static final Map<String, TreeTemplate[]> VILLAGE_STYLES = new HashMap();
   private static int maxRadius;
   private static volatile boolean loaded;
   private static final int OUTPOST_VILLAGE_EXCLUSION = 10;

   private Structures() {
   }

   public static int maxRadius() {
      return maxRadius;
   }

   public static long siteInRegion(long seed, Structures.Set set, int regionX, int regionZ) {
      int range = set.range();
      long state = ((long)regionX * 341873128712L + (long)regionZ * 132897987541L + seed + (long)set.salt ^ 25214903917L) & 281474976710655L;
      long[] cursor = new long[]{state};
      int offsetX;
      int offsetZ;
      if (set.spread == Structures.Spread.TRIANGULAR) {
         offsetX = (nextInt(cursor, range) + nextInt(cursor, range)) / 2;
         offsetZ = (nextInt(cursor, range) + nextInt(cursor, range)) / 2;
      } else {
         offsetX = nextInt(cursor, range);
         offsetZ = nextInt(cursor, range);
      }

      int chunkX = regionX * set.spacing + offsetX;
      int chunkZ = regionZ * set.spacing + offsetZ;
      return (long)chunkX & 4294967295L | (long)chunkZ << 32;
   }

   private static int nextInt(long[] state, int bound) {
      int mask = bound - 1;
      if ((bound & mask) == 0) {
         return (int)((long)bound * (long)next31(state) >> 31);
      } else {
         int bits;
         int value;
         do {
            bits = next31(state);
            value = bits % bound;
         } while(bits - value + mask < 0);

         return value;
      }
   }

   private static int next31(long[] state) {
      state[0] = state[0] * 25214903917L + 11L & 281474976710655L;
      return (int)(state[0] >>> 17);
   }

   public static int chunkX(long site) {
      return (int)(site & 4294967295L);
   }

   public static int chunkZ(long site) {
      return (int)(site >> 32);
   }

   public static boolean carriesStructure(long seed, Structures.Set set, int chunkX, int chunkZ) {
      if (set.frequency < 1.0F) {
         Random rng = new Random((long)(chunkX >> 4 ^ chunkZ >> 4 << 4) ^ seed);
         rng.nextInt();
         if (rng.nextInt((int)(1.0F / set.frequency)) != 0) {
            return false;
         }
      }

      if (set == Structures.Set.PILLAGER_OUTPOST) {
         int villageRegionX = Math.floorDiv(chunkX, Structures.Set.VILLAGE.spacing);
         int villageRegionZ = Math.floorDiv(chunkZ, Structures.Set.VILLAGE.spacing);

         for(int dz = -1; dz <= 1; ++dz) {
            for(int dx = -1; dx <= 1; ++dx) {
               long village = siteInRegion(seed, Structures.Set.VILLAGE, villageRegionX + dx, villageRegionZ + dz);
               int dcx = Math.abs(chunkX(village) - chunkX);
               int dcz = Math.abs(chunkZ(village) - chunkZ);
               if (dcx <= 10 && dcz <= 10) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   public static boolean allowedIn(Structures.Set set, Holder<Biome> biome) {
      boolean var10000;
      switch (set.ordinal()) {
         case 0:
            var10000 = biome.is(Biomes.PLAINS) || biome.is(Biomes.MEADOW) || biome.is(Biomes.DESERT) || biome.is(Biomes.SAVANNA) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.TAIGA);
            break;
         case 1:
            var10000 = biome.is(Biomes.DESERT);
            break;
         case 2:
            var10000 = biome.is(Biomes.JUNGLE) || biome.is(Biomes.BAMBOO_JUNGLE);
            break;
         case 3:
            var10000 = biome.is(Biomes.SWAMP);
            break;
         case 4:
            var10000 = biome.is(Biomes.SNOWY_TAIGA) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_SLOPES);
            break;
         case 5:
            var10000 = biome.is(Biomes.DARK_FOREST);
            break;
         case 6:
            var10000 = biome.is(BiomeTags.IS_DEEP_OCEAN);
            break;
         case 7:
            var10000 = biome.is(Biomes.DESERT) || biome.is(Biomes.PLAINS) || biome.is(Biomes.SAVANNA) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.TAIGA) || biome.is(Biomes.GROVE) || biome.is(BiomeTags.IS_MOUNTAIN);
            break;
         case 8:
            var10000 = biome.is(Biomes.END_HIGHLANDS) || biome.is(Biomes.END_MIDLANDS);
            break;
         case 9:
            var10000 = biome.is(BiomeTags.IS_NETHER);
            break;
         case 10:
            var10000 = biome.is(Biomes.SOUL_SAND_VALLEY);
            break;
         default:
            throw new IncompatibleClassChangeError();
      }

      return var10000;
   }

   public static int weightedPick(long seed, int chunkX, int chunkZ, int... weights) {
      int total = 0;

      for(int weight : weights) {
         total += weight;
      }

      Random rng = new Random(seed);
      long a = rng.nextLong();
      long b = rng.nextLong();
      rng.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ seed);
      int draw = rng.nextInt(total);

      for(int index = 0; index < weights.length; ++index) {
         draw -= weights[index];
         if (draw < 0) {
            return index;
         }
      }

      return weights.length - 1;
   }

   public static int rotationAt(long seed, int chunkX, int chunkZ) {
      Random rng = new Random(seed);
      long a = rng.nextLong();
      long b = rng.nextLong();
      rng.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ seed);
      return rng.nextInt(4);
   }

   public static TreeTemplate templateFor(Structures.Set set, Holder<Biome> biome, long siteHash) {
      TreeTemplate[] options = set == Structures.Set.VILLAGE ? villageStyle(biome) : (TreeTemplate[])TEMPLATES.get(set);
      return options != null && options.length != 0 ? options[Math.floorMod((int)siteHash, options.length)] : null;
   }

   public static TreeTemplate villageCentre(Holder<Biome> biome, long siteHash) {
      TreeTemplate[] style = villageStyle(biome);
      if (style == null) {
         return null;
      } else {
         int centres = 0;

         for(TreeTemplate piece : style) {
            if (piece.name().contains("_center_")) {
               ++centres;
            }
         }

         if (centres == 0) {
            return style[0];
         } else {
            int wanted = Math.floorMod((int)siteHash, centres);

            for(TreeTemplate piece : style) {
               if (piece.name().contains("_center_") && wanted-- == 0) {
                  return piece;
               }
            }

            return style[0];
         }
      }
   }

   public static TreeTemplate villageHouse(Holder<Biome> biome, long hash) {
      TreeTemplate[] style = villageStyle(biome);
      if (style == null) {
         return null;
      } else {
         int houses = 0;

         for(TreeTemplate piece : style) {
            if (piece.name().contains("_house_")) {
               ++houses;
            }
         }

         if (houses == 0) {
            return null;
         } else {
            int wanted = Math.floorMod((int)hash, houses);

            for(TreeTemplate piece : style) {
               if (piece.name().contains("_house_") && wanted-- == 0) {
                  return piece;
               }
            }

            return null;
         }
      }
   }

   private static TreeTemplate[] villageStyle(Holder<Biome> biome) {
      if (biome.is(Biomes.DESERT)) {
         return (TreeTemplate[])VILLAGE_STYLES.get("desert");
      } else if (biome.is(Biomes.SAVANNA)) {
         return (TreeTemplate[])VILLAGE_STYLES.get("savanna");
      } else if (!biome.is(Biomes.SNOWY_PLAINS) && !biome.is(Biomes.SNOWY_TAIGA)) {
         return biome.is(Biomes.TAIGA) ? (TreeTemplate[])VILLAGE_STYLES.get("taiga") : (TreeTemplate[])VILLAGE_STYLES.get("plains");
      } else {
         return (TreeTemplate[])VILLAGE_STYLES.get("snowy");
      }
   }

   public static synchronized void load() {
      if (!loaded) {
         loaded = true;
         define(Structures.Set.DESERT_PYRAMID, "desert_pyramid");
         define(Structures.Set.JUNGLE_TEMPLE, "jungle_temple");
         define(Structures.Set.SWAMP_HUT, "swamp_hut");
         define(Structures.Set.WOODLAND_MANSION, "woodland_mansion");
         define(Structures.Set.OCEAN_MONUMENT, "ocean_monument");
         define(Structures.Set.PILLAGER_OUTPOST, "pillager_outpost");
         define(Structures.Set.IGLOO, "igloo");

         for(String style : new String[]{"plains", "desert", "savanna", "snowy", "taiga"}) {
            List<TreeTemplate> pieces = new ArrayList();
            load(style + "_center_1", pieces);
            load(style + "_center_2", pieces);

            for(int i = 1; i <= 6; ++i) {
               load(style + "_house_" + i, pieces);
            }

            if (!pieces.isEmpty()) {
               VILLAGE_STYLES.put(style, (TreeTemplate[])pieces.toArray(new TreeTemplate[0]));
            }
         }

         VoxySeedGen.LOGGER.debug("Voxy SeedGen loaded {} structure sets and {} village styles, widest reach {} blocks", new Object[]{TEMPLATES.size(), VILLAGE_STYLES.size(), maxRadius});
      }
   }

   private static void define(Structures.Set set, String name) {
      List<TreeTemplate> loaded = new ArrayList(1);
      load(name, loaded);
      if (!loaded.isEmpty()) {
         TEMPLATES.put(set, (TreeTemplate[])loaded.toArray(new TreeTemplate[0]));
      }

   }

   private static void load(String name, List<TreeTemplate> into) {
      String path = "/assets/voxyseedgen/structures/" + name + ".nbt";

      try {
         InputStream in = Structures.class.getResourceAsStream(path);

         label54: {
            try {
               if (in == null) {
                  break label54;
               }

               TreeTemplate template = TreeTemplate.load(name, in, TreeTemplate.Anchor.FOOTPRINT);
               into.add(template);
               maxRadius = Math.max(maxRadius, template.maxRadius());
            } catch (Throwable var7) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var6) {
                     var7.addSuppressed(var6);
                  }
               }

               throw var7;
            }

            if (in != null) {
               in.close();
            }

            return;
         }

         if (in != null) {
            in.close();
         }

      } catch (Exception var8) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read structure {}: {}", path, var8.toString());
      }
   }

   public static enum Set {
      VILLAGE(34, 8, 10387312, Structures.Spread.LINEAR, 1.0F),
      DESERT_PYRAMID(32, 8, 14357617, Structures.Spread.LINEAR, 1.0F),
      JUNGLE_TEMPLE(32, 8, 14357619, Structures.Spread.LINEAR, 1.0F),
      SWAMP_HUT(32, 8, 14357620, Structures.Spread.LINEAR, 1.0F),
      IGLOO(32, 8, 14357618, Structures.Spread.LINEAR, 1.0F),
      WOODLAND_MANSION(80, 20, 10387319, Structures.Spread.TRIANGULAR, 1.0F),
      OCEAN_MONUMENT(32, 5, 10387313, Structures.Spread.TRIANGULAR, 1.0F),
      PILLAGER_OUTPOST(32, 8, 165745296, Structures.Spread.LINEAR, 0.2F),
      END_CITY(20, 11, 10387313, Structures.Spread.TRIANGULAR, 1.0F),
      NETHER_COMPLEX(27, 4, 30084232, Structures.Spread.LINEAR, 1.0F),
      NETHER_FOSSIL(2, 1, 14357921, Structures.Spread.LINEAR, 1.0F);

      final int spacing;
      final int separation;
      final int salt;
      final Structures.Spread spread;
      final float frequency;

      private Set(int spacing, int separation, int salt, Structures.Spread spread, float frequency) {
         this.spacing = spacing;
         this.separation = separation;
         this.salt = salt;
         this.spread = spread;
         this.frequency = frequency;
      }

      int range() {
         return this.spacing - this.separation;
      }
   }

   private static enum Spread {
      LINEAR,
      TRIANGULAR;
   }
}
