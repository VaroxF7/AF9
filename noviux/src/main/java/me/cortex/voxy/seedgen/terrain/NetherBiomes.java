package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

public enum NetherBiomes {
   WASTES(0.0D, 0.0D, 0.0D),
   SOUL_SAND_VALLEY(0.0D, -0.5D, 0.0D),
   CRIMSON_FOREST(0.4D, 0.0D, 0.0D),
   WARPED_FOREST(0.0D, 0.5D, 0.375D),
   BASALT_DELTAS(-0.5D, 0.0D, 0.175D);

   private final double temperature;
   private final double humidity;
   private final double offsetSquared;
   private static final NetherBiomes[] ALL = values();

   private NetherBiomes(double temperature, double humidity, double offset) {
      this.temperature = temperature;
      this.humidity = humidity;
      this.offsetSquared = offset * offset;
   }

   static NetherBiomes of(Holder<Biome> biome) {
      if (biome.is(Biomes.NETHER_WASTES)) {
         return WASTES;
      } else if (biome.is(Biomes.SOUL_SAND_VALLEY)) {
         return SOUL_SAND_VALLEY;
      } else if (biome.is(Biomes.CRIMSON_FOREST)) {
         return CRIMSON_FOREST;
      } else if (biome.is(Biomes.WARPED_FOREST)) {
         return WARPED_FOREST;
      } else {
         return biome.is(Biomes.BASALT_DELTAS) ? BASALT_DELTAS : null;
      }
   }

   public static NetherBiomes at(SeedColumnSampler sampler, int blockX, int blockZ) {
      double temperature = sampler.netherTemperature(blockX, blockZ);
      double humidity = sampler.netherHumidity(blockX, blockZ);
      NetherBiomes best = WASTES;
      double bestFitness = Double.MAX_VALUE;

      for(NetherBiomes candidate : ALL) {
         double dt = temperature - candidate.temperature;
         double dh = humidity - candidate.humidity;
         double fitness = dt * dt + dh * dh + candidate.offsetSquared;
         if (fitness < bestFitness) {
            bestFitness = fitness;
            best = candidate;
         }
      }

      return best;
   }
}
