package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

public record WorldBasis(ResourceKey<Level> dimension, long seed, RegistryAccess registries, NoiseBasedChunkGenerator generator, RandomState randomState, ServerLevel level) {
   public String dimensionName() {
      return this.dimension.location().toString();
   }

   public NoiseGeneratorSettings settings() {
      return (NoiseGeneratorSettings)this.generator.generatorSettings().value();
   }

   public BiomeSource biomeSource() {
      return this.generator.getBiomeSource();
   }

   public boolean isOverworld() {
      return this.dimension.equals(Level.OVERWORLD);
   }

   public boolean isNether() {
      return this.dimension.equals(Level.NETHER);
   }

   public boolean isEnd() {
      return this.dimension.equals(Level.END);
   }

   public boolean hosted() {
      return this.level != null;
   }

   public Level anyLevel() {
      if (this.level != null) {
         return this.level;
      } else {
         try {
            Minecraft client = Minecraft.getInstance();
            return client == null ? null : client.level;
         } catch (LinkageError | RuntimeException var2) {
            return null;
         }
      }
   }

   public static WorldBasis of(ServerLevel level) {
      ChunkGenerator generator = level.getChunkSource().getGenerator();
      if (generator instanceof NoiseBasedChunkGenerator noise) {
         return new WorldBasis(level.dimension(), level.getSeed(), level.registryAccess(), noise, level.getChunkSource().randomState(), level);
      } else {
         return null;
      }
   }

   public static WorldBasis fromSeed(ResourceKey<Level> dimension, long seed, ResourceLocation worldType) {
      RegistryAccess.Frozen own = ClientWorldgen.get();
      if (own == null) {
         return null;
      } else {
         Holder<NoiseGeneratorSettings> settings = (Holder)own.lookupOrThrow(Registries.NOISE_SETTINGS).get(ResourceKey.create(Registries.NOISE_SETTINGS, worldType)).orElse(null);
         if (settings == null) {
            return null;
         } else {
            BiomeSource biomeSource = biomeSourceFor(dimension, own);
            return biomeSource == null ? null : new WorldBasis(dimension, seed, own, new NoiseBasedChunkGenerator(biomeSource, settings), RandomState.create((NoiseGeneratorSettings)settings.value(), own.lookupOrThrow(Registries.NOISE), seed), (ServerLevel)null);
         }
      }
   }

   private static BiomeSource biomeSourceFor(ResourceKey<Level> dimension, HolderLookup.Provider own) {
      BiomeSource defined = definedBiomeSource(dimension);
      if (defined != null) {
         return defined;
      } else {
         HolderGetter<Biome> biomes = own.lookupOrThrow(Registries.BIOME);
         if (dimension.equals(Level.END)) {
            return TheEndBiomeSource.create(biomes);
         } else {
            ResourceKey<MultiNoiseBiomeSourceParameterList> list = dimension.equals(Level.NETHER) ? MultiNoiseBiomeSourceParameterLists.NETHER : MultiNoiseBiomeSourceParameterLists.OVERWORLD;
            return MultiNoiseBiomeSource.createFromPreset(own.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(list));
         }
      }
   }

   private static BiomeSource definedBiomeSource(ResourceKey<Level> dimension) {
      try {
         Registry<LevelStem> stems = ClientWorldgen.dimensions();
         if (stems == null) {
            return null;
         } else {
            LevelStem stem = (LevelStem)stems.get(ResourceKey.create(Registries.LEVEL_STEM, dimension.location()));
            return stem == null ? null : stem.generator().getBiomeSource();
         }
      } catch (LinkageError | RuntimeException var3) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read how {} places its biomes, so the world type's own way is used: {}", dimension.location(), var3.toString());
         return null;
      }
   }
}
