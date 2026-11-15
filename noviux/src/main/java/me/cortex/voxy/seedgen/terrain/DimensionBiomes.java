package me.cortex.voxy.seedgen.terrain;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

final class DimensionBiomes {
   private static final int SIZE = 1024;
   private static final int MASK = 1023;
   private static final int QUART_Y = 16;
   private final BiomeSource source;
   private final Climate.Sampler climate;
   private final long[] keys = new long[1024];
   private final Holder<Biome>[] biomes = new Holder[1024];

   DimensionBiomes(BiomeSource source, Climate.Sampler climate) {
      this.source = source;
      this.climate = climate;
   }

   static boolean hasModdedBiomes(BiomeSource source) {
      for(Holder<Biome> biome : source.possibleBiomes()) {
         if (biome.unwrapKey().map((key) -> !"minecraft".equals(key.location().getNamespace())).orElse(true)) {
            return true;
         }
      }

      return false;
   }

   Holder<Biome> at(int blockX, int blockZ) {
      int quartX = blockX >> 2;
      int quartZ = blockZ >> 2;
      long key = (long)quartX << 32 ^ (long)quartZ & 4294967295L;
      int slot = mix(key) & 1023;
      Holder<Biome> cached = this.biomes[slot];
      if (cached != null && this.keys[slot] == key) {
         return cached;
      } else {
         Holder<Biome> biome = this.source.getNoiseBiome(quartX, 16, quartZ, this.climate);
         this.keys[slot] = key;
         this.biomes[slot] = biome;
         return biome;
      }
   }

   private static int mix(long key) {
      long h = key * -49064778989728563L;
      h ^= h >>> 32;
      h *= -4265267296055464877L;
      return (int)(h ^ h >>> 32);
   }
}
