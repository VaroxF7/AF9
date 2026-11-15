package me.cortex.voxy.seedgen.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.SurfaceRules.RuleSource;

public final class WorldgenCompat {
   private static final String VANILLA_NAMESPACE = "minecraft";
   private static final int NAMESPACES_LISTED = 4;
   private static final Map<ResourceKey<Level>, String> STAND_DOWN = new ConcurrentHashMap();
   private static final Map<String, String> OWN_TERRAIN = Map.of("com.github.xandergos.terraindiffusionmc.world.TerrainDiffusionBiomeSource", "Terrain Diffusion");
   private static final Map<String, String> RESTORES_FARLANDS = Map.of("archives.tater.classicfarlands.ClassicFarlands", "Classic Farlands");
   private static final Map<String, String> FOLDS_SPACE = Map.of("com.toroidalworld.api.v1.ToroidalWorldApi", "Toroidal World");
   private static final Map<String, String> NOT_DRAWN = Map.of("wythers", "William Wythers' Overhauled Overworld");
   private static final int TOLERANCE = 24;
   private static final int[][] NEAR = buildNear();
   private static final double NEAR_AGREEMENT_NEEDED = 0.85D;
   private static final int[][] FAR = new int[][]{{262144, 131072}, {-393216, 262144}, {1048576, -524288}, {-1572864, -786432}, {4194304, 2097152}, {-6291456, 3145728}, {12582912, -8388608}, {-25165824, 16777216}};

   public static String farlandsMod() {
      for(Map.Entry<String, String> mod : RESTORES_FARLANDS.entrySet()) {
         try {
            Class.forName((String)mod.getKey(), false, WorldgenCompat.class.getClassLoader());
            return (String)mod.getValue();
         } catch (LinkageError | ClassNotFoundException var3) {
         }
      }

      return null;
   }

   public static String notDrawn(RegistryAccess access, ResourceKey<Level> dimension) {
      if (!Level.OVERWORLD.equals(dimension)) {
         return null;
      } else {
         for(Map.Entry<String, String> pack : NOT_DRAWN.entrySet()) {
            try {
               String where = namespaceFoundIn(access, (String)pack.getKey());
               if (where != null) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen: {} is installed, found under {}", pack.getValue(), where);
                  return (String)pack.getValue();
               }
            } catch (LinkageError | RuntimeException var5) {
            }
         }

         return null;
      }
   }

   private static String namespaceFoundIn(RegistryAccess access, String namespace) {
      for(ResourceKey<? extends Registry<?>> which : List.of(Registries.BIOME, Registries.PLACED_FEATURE, Registries.CONFIGURED_FEATURE, Registries.NOISE_SETTINGS, Registries.DENSITY_FUNCTION, Registries.NOISE)) {
         Optional<? extends HolderLookup.RegistryLookup<?>> registry = access.lookup(which);
         if (!registry.isEmpty()) {
            boolean here = ((HolderLookup.RegistryLookup<?>)registry.get()).listElementIds().anyMatch((key) -> namespace.equals(((ResourceKey<?>)key).location().getNamespace()));
            if (here) {
               return which.location().getPath();
            }
         }
      }

      return null;
   }

   private static int[][] buildNear() {
      int[][] near = new int[32][2];
      int x = 112;
      int z = -208;

      for(int i = 0; i < near.length; ++i) {
         near[i][0] = x;
         near[i][1] = z;
         x += (i % 2 == 0 ? 919 : -613) * (1 + i % 5);
         z += (i % 3 == 0 ? -761 : 1097) * (1 + i % 4);
      }

      return near;
   }

   private WorldgenCompat() {
   }

   public static String foreignTerrain(ChunkGenerator generator) {
      String byBiomeSource = (String)OWN_TERRAIN.get(generator.getBiomeSource().getClass().getName());
      if (byBiomeSource != null) {
         return byBiomeSource;
      } else {
         return !(generator instanceof NoiseBasedChunkGenerator) ? generator.getClass().getSimpleName() : null;
      }
   }

   public static String overriddenTerrain(ChunkGenerator generator, LevelHeightAccessor height, RandomState randomState) {
      if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
         if (generator.getClass() != NoiseBasedChunkGenerator.class) {
            try {
               ChunkGenerator router = new NoiseBasedChunkGenerator(noiseGenerator.getBiomeSource(), noiseGenerator.generatorSettings());
               int agreed = 0;
               int asked = 0;

               for(int[][] places : new int[][][]{NEAR, FAR}) {
                  for(int[] at : places) {
                     ++asked;
                     int theirs = generator.getBaseHeight(at[0], at[1], Types.OCEAN_FLOOR_WG, height, randomState);
                     int inTheRouter = router.getBaseHeight(at[0], at[1], Types.OCEAN_FLOOR_WG, height, randomState);
                     if (Math.abs(theirs - inTheRouter) <= 24) {
                        ++agreed;
                     }
                  }
               }

               if (agreed >= asked - 1) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen: {} is a generator of its own, and its terrain is in the noise it publishes ({} of {} test columns). Reading it.", new Object[]{generator.getClass().getSimpleName(), agreed, asked});
                  return null;
               }

               return generator.getClass().getSimpleName() + " makes this dimension's terrain in its own code, not in the noise it publishes: " + agreed + " of " + asked + " test columns match that noise.";
            } catch (LinkageError | RuntimeException var17) {
               return generator.getClass().getSimpleName() + " could not be compared with the noise it publishes: " + String.valueOf(var17);
            }
         }
      }

      return null;
   }

   public static String spaceFolder() {
      for(Map.Entry<String, String> folder : FOLDS_SPACE.entrySet()) {
         try {
            Class.forName((String)folder.getKey(), false, WorldgenCompat.class.getClassLoader());
            return (String)folder.getValue();
         } catch (LinkageError | ClassNotFoundException var3) {
         }
      }

      return null;
   }

   public static String foldedSpace(ChunkGenerator generator, LevelHeightAccessor height, RandomState randomState, IntBinaryOperator ours, ResourceKey<Level> dimension) {
      if (!Level.OVERWORLD.equals(dimension)) {
         return null;
      } else {
         int agreedNear = 0;

         for(int[] at : NEAR) {
            if (agrees(generator, height, randomState, ours, at[0], at[1])) {
               ++agreedNear;
            }
         }

         if (agreedNear < (int)Math.ceil((double)NEAR.length * 0.85D)) {
            return "this world's ground is not the ground its noise describes - " + agreedNear + " of " + NEAR.length + " test columns match what SeedGen reads, so something other than the noise this mod reads builds this terrain";
         } else {
            int differedFar = 0;

            for(int[] at : FAR) {
               if (!agrees(generator, height, randomState, ours, at[0], at[1])) {
                  ++differedFar;
               }
            }

            return differedFar < FAR.length - 2 ? null : "this world's ground is not where its coordinates say. It matches what SeedGen reads near the middle and " + differedFar + " of " + FAR.length + " places far out do not, which is a world that folds or repeats.";
         }
      }
   }

   private static boolean agrees(ChunkGenerator generator, LevelHeightAccessor height, RandomState randomState, IntBinaryOperator ours, int x, int z) {
      return gapAt(generator, height, randomState, ours, x, z) <= 24;
   }

   private static int gapAt(ChunkGenerator generator, LevelHeightAccessor height, RandomState randomState, IntBinaryOperator ours, int x, int z) {
      try {
         int theirs = generator.getBaseHeight(x, z, Types.OCEAN_FLOOR_WG, height, randomState);
         return Math.abs(theirs - ours.applyAsInt(x, z));
      } catch (LinkageError | RuntimeException var7) {
         return 0;
      }
   }

   public static List<String> unpaintableBiomeSources(ChunkGenerator generator) {
      Set<String> namespaces = new LinkedHashSet();

      for(Holder<Biome> biome : generator.getBiomeSource().possibleBiomes()) {
         biome.unwrapKey().map((key) -> key.location().getNamespace()).filter((namespace) -> !"minecraft".equals(namespace)).ifPresent(namespaces::add);
      }

      return new ArrayList(namespaces);
   }

   public static List<String> unsupportedContent(ChunkGenerator generator) {
      List<String> reasons = new ArrayList();
      List<String> biomes = unpaintableBiomeSources(generator);
      if (!biomes.isEmpty()) {
         reasons.add("biomes from " + describe(biomes));
      }

      List<String> blocks = moddedTerrainBlocks(generator);
      if (!blocks.isEmpty()) {
         reasons.add("terrain blocks from " + describe(blocks));
      }

      return reasons;
   }

   private static List<String> moddedTerrainBlocks(ChunkGenerator generator) {
      Set<String> namespaces = new LinkedHashSet();
      if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
         NoiseGeneratorSettings settings = (NoiseGeneratorSettings)noiseGenerator.generatorSettings().value();
         addIfModded(namespaces, settings.defaultBlock());
         addIfModded(namespaces, settings.defaultFluid());
         RuleSource.CODEC.encodeStart(JsonOps.INSTANCE, settings.surfaceRule()).resultOrPartial((problem) -> VoxySeedGen.LOGGER.warn("Could not read this world's surface rule: {}", problem)).ifPresent((encoded) -> collectBlockNames(encoded, namespaces));
         return new ArrayList(namespaces);
      } else {
         return new ArrayList(namespaces);
      }
   }

   private static void collectBlockNames(JsonElement node, Set<String> namespaces) {
      if (node instanceof JsonObject object) {
         JsonElement name = object.get("Name");
         if (name != null && name.isJsonPrimitive()) {
            ResourceLocation id = ResourceLocation.tryParse(name.getAsString());
            if (id != null && !"minecraft".equals(id.getNamespace())) {
               namespaces.add(id.getNamespace());
            }
         }

         for(Map.Entry<String, JsonElement> child : object.entrySet()) {
            collectBlockNames((JsonElement)child.getValue(), namespaces);
         }
      } else if (node instanceof JsonArray) {
         for(JsonElement child : (JsonArray)node) {
            collectBlockNames(child, namespaces);
         }
      }

   }

   private static void addIfModded(Set<String> namespaces, BlockState state) {
      ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
      if (!"minecraft".equals(id.getNamespace())) {
         namespaces.add(id.getNamespace());
      }

   }

   public static String describeGenerator(ChunkGenerator generator) {
      StringBuilder out = (new StringBuilder(generator.getClass().getSimpleName())).append(" / ").append(generator.getBiomeSource().getClass().getSimpleName()).append(", ").append(generator.getBiomeSource().possibleBiomes().size()).append(" biomes");
      if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
         NoiseGeneratorSettings settings = (NoiseGeneratorSettings)noiseGenerator.generatorSettings().value();
         NoiseSettings noise = settings.noiseSettings();
         out.append(", y ").append(noise.minY()).append("..").append(noise.minY() + noise.height()).append(", sea level ").append(settings.seaLevel()).append(", cell ").append(noise.getCellWidth()).append("x").append(noise.getCellHeight());
      }

      return out.toString();
   }

   public static boolean worldgenNamespaceLoaded(RegistryAccess access, String namespace) {
      for(ResourceLocation id : access.registryOrThrow(Registries.DENSITY_FUNCTION).keySet()) {
         if (namespace.equals(id.getNamespace())) {
            return true;
         }
      }

      return false;
   }

   public static String describe(List<String> namespaces) {
      return namespaces.size() <= 4 ? String.join(", ", namespaces) : String.join(", ", namespaces.subList(0, 4)) + " and " + (namespaces.size() - 4) + " more";
   }

   public static void standDown(ResourceKey<Level> dimension, String reason) {
      if (!reason.equals(STAND_DOWN.put(dimension, reason))) {
         VoxySeedGen.LOGGER.info("SeedGen is standing aside in {}: {}", dimension.location(), reason);
      }
   }

   public static void clearStandDown(ResourceKey<Level> dimension) {
      STAND_DOWN.remove(dimension);
   }

   public static List<String> standDownReasons() {
      return new ArrayList(new LinkedHashSet(STAND_DOWN.values()));
   }
}
