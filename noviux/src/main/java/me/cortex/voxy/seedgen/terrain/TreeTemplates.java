package me.cortex.voxy.seedgen.terrain;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import me.cortex.voxy.seedgen.VoxySeedGen;

public final class TreeTemplates {
   private static final double RARE = 0.1D;
   private static final double ISLAND_ONLY = 0.17647058823529413D;
   private static final double UNCOMMON = 0.45D;
   private static final Map<TreeSpecies, TreeTemplates.Set> SETS = new EnumMap(TreeSpecies.class);
   private static volatile boolean loaded;

   private TreeTemplates() {
   }

   public static TreeTemplates.Set of(TreeSpecies species) {
      return (TreeTemplates.Set)SETS.get(species);
   }

   public static int maxRadiusOf(TreeSpecies species) {
      TreeTemplates.Set set = (TreeTemplates.Set)SETS.get(species);
      return set == null ? 0 : set.maxRadius();
   }

   public static synchronized void load() {
      if (!loaded) {
         loaded = true;
         define(TreeSpecies.OAK, "oak", 3, new double[]{0.1D, 1.0D, 1.0D});
         define(TreeSpecies.BIRCH, "birch", 3, new double[]{1.0D, 1.0D, 0.1D});
         define(TreeSpecies.CHERRY, "cherry", 3, (double[])null);
         define(TreeSpecies.DARK_OAK, "dark_oak", 2, (double[])null);
         define(TreeSpecies.PALE_OAK, "pale_oak", 2, (double[])null);
         define(TreeSpecies.ACACIA, "acacia", 3, (double[])null);
         define(TreeSpecies.JUNGLE, "jungle_small", 2, (double[])null);
         define(TreeSpecies.MEGA_JUNGLE, "jungle_big", 2, (double[])null);
         define(TreeSpecies.MANGROVE, "mangrove", 2, (double[])null);
         define(TreeSpecies.SPRUCE, "spruce_small", 2, (double[])null);
         define(TreeSpecies.MEGA_SPRUCE, "spruce_big", 3, new double[]{1.0D, 1.0D, 0.1D});
         define(TreeSpecies.SWAMP_OAK, "swamp_oak", 2, (double[])null);
         define(TreeSpecies.ICE_SPIKE, "ice_spike", 3, new double[]{0.1D, 1.0D, 1.0D});
         define(TreeSpecies.RED_MUSHROOM, "red_mushroom", 1, (double[])null);
         define(TreeSpecies.ISLAND_RED_MUSHROOM, "red_mushroom", 2, new double[]{1.0D, 0.17647058823529413D});
         define(TreeSpecies.ICEBERG, "iceberg", 7, new double[]{0.1D, 1.0D, 0.1D, 1.0D, 1.0D, 1.0D, 0.45D}, TreeTemplate.Anchor.WATERLINE);
         define(TreeSpecies.BLUE_ICEBERG, "iceberg", 7, new double[]{0.1D, 1.0D, 0.1D, 1.0D, 1.0D, 1.0D, 0.45D}, TreeTemplate.Anchor.WATERLINE);
         VoxySeedGen.LOGGER.debug("Voxy SeedGen loaded {} tree templates", SETS.size());
      }
   }

   private static void define(TreeSpecies species, String folder, int count, double[] weights) {
      define(species, folder, count, weights, TreeTemplate.Anchor.TRUNK);
   }

   private static void define(TreeSpecies species, String folder, int count, double[] weights, TreeTemplate.Anchor anchor) {
      List<TreeTemplate> loadedVariants = new ArrayList(count);
      List<Double> loadedWeights = new ArrayList(count);

      for(int i = 1; i <= count; ++i) {
         String path = "/assets/voxyseedgen/trees/" + folder + "_" + i + ".nbt";

         try {
            InputStream in = TreeTemplates.class.getResourceAsStream(path);

            label75: {
               try {
                  if (in != null) {
                     loadedVariants.add(TreeTemplate.load(folder + "_" + i, in, anchor));
                     loadedWeights.add(weights == null ? 1.0D : weights[i - 1]);
                     break label75;
                  }

                  VoxySeedGen.LOGGER.warn("Voxy SeedGen missing tree template {}", path);
               } catch (Throwable var15) {
                  if (in != null) {
                     try {
                        in.close();
                     } catch (Throwable var14) {
                        var15.addSuppressed(var14);
                     }
                  }

                  throw var15;
               }

               if (in != null) {
                  in.close();
               }
               continue;
            }

            if (in != null) {
               in.close();
            }
         } catch (Exception var16) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read tree template {}: {}", path, var16.toString());
         }
      }

      if (!loadedVariants.isEmpty()) {
         double total = 0.0D;

         for(double weight : loadedWeights) {
            total += weight;
         }

         double[] cumulative = new double[loadedVariants.size()];
         double running = 0.0D;
         int maxRadius = 0;

         for(int i = 0; i < loadedVariants.size(); ++i) {
            running += loadedWeights.get(i) / total;
            cumulative[i] = running;
            maxRadius = Math.max(maxRadius, ((TreeTemplate)loadedVariants.get(i)).maxRadius());
         }

         SETS.put(species, new TreeTemplates.Set((TreeTemplate[])loadedVariants.toArray(new TreeTemplate[0]), cumulative, maxRadius));
      }
   }

   public static record Set(TreeTemplate[] variants, double[] cumulativeWeights, int maxRadius) {
      public TreeTemplate pick(double roll) {
         for(int i = 0; i < this.cumulativeWeights.length; ++i) {
            if (roll < this.cumulativeWeights[i]) {
               return this.variants[i];
            }
         }

         return this.variants[this.variants.length - 1];
      }
   }
}
