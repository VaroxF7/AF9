package me.cortex.voxy.seedgen.terrain;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockStateConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.NetherForestVegetationConfig;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

public final class BiomeTrees {
   private static final String VANILLA = "minecraft";
   private static final int MAX_DEPTH = 6;
   private static final int SAMPLES = 2048;
   private static final float MAX_CANOPY_RADIUS = 8.0F;
   private static final int MAX_CANOPY_HEIGHT = 30;
   private static final Map<String, TreeSpecies> VANILLA_TREES = Map.ofEntries(Map.entry("oak", TreeSpecies.OAK), Map.entry("oak_bees_0002", TreeSpecies.OAK), Map.entry("oak_bees_002", TreeSpecies.OAK), Map.entry("oak_bees_005", TreeSpecies.OAK), Map.entry("fancy_oak", TreeSpecies.OAK), Map.entry("fancy_oak_bees", TreeSpecies.OAK), Map.entry("fancy_oak_bees_0002", TreeSpecies.OAK), Map.entry("fancy_oak_bees_002", TreeSpecies.OAK), Map.entry("fancy_oak_bees_005", TreeSpecies.OAK), Map.entry("birch", TreeSpecies.BIRCH), Map.entry("birch_bees_0002", TreeSpecies.BIRCH), Map.entry("birch_bees_002", TreeSpecies.BIRCH), Map.entry("birch_bees_005", TreeSpecies.BIRCH), Map.entry("super_birch_bees", TreeSpecies.BIRCH), Map.entry("super_birch_bees_0002", TreeSpecies.BIRCH), Map.entry("spruce", TreeSpecies.SPRUCE), Map.entry("pine", TreeSpecies.SPRUCE), Map.entry("mega_spruce", TreeSpecies.MEGA_SPRUCE), Map.entry("mega_pine", TreeSpecies.MEGA_SPRUCE), Map.entry("jungle_tree", TreeSpecies.JUNGLE), Map.entry("jungle_tree_no_vine", TreeSpecies.JUNGLE), Map.entry("mega_jungle_tree", TreeSpecies.MEGA_JUNGLE), Map.entry("jungle_bush", TreeSpecies.JUNGLE_BUSH), Map.entry("acacia", TreeSpecies.ACACIA), Map.entry("dark_oak", TreeSpecies.DARK_OAK), Map.entry("cherry", TreeSpecies.CHERRY), Map.entry("cherry_bees_005", TreeSpecies.CHERRY), Map.entry("mangrove", TreeSpecies.MANGROVE), Map.entry("tall_mangrove", TreeSpecies.MANGROVE), Map.entry("swamp_oak", TreeSpecies.SWAMP_OAK), Map.entry("huge_red_mushroom", TreeSpecies.RED_MUSHROOM), Map.entry("huge_brown_mushroom", TreeSpecies.BROWN_MUSHROOM));
   private static final Set<String> CONE_WORDS = Set.of("taiga", "pine", "fir", "spruce", "redwood", "conifer", "cedar", "hemlock", "larch", "sequoia", "cypress");
   private static final Set<String> PLATE_WORDS = Set.of("acacia", "palm", "baobab", "savanna");
   private static final Set<String> NARROW_WORDS = Set.of("cypress", "poplar", "aspen", "columnar");
   private static final Set<String> PAINTS_GROUND = Set.of("minecraft:vegetation_patch", "minecraft:waterlogged_vegetation_patch", "minecraft:disk");
   private static final Set<String> NOT_PAINTED = Set.of("terrain_slabs");
   private static volatile Map<ResourceKey<Biome>, BiomeTrees.Read> read = Map.of();
   private static volatile Map<String, String> notGrown = Map.of();

   private static TreeSpecies.Profile profileOf(JsonObject config) {
      String written = config.toString();
      if (!written.contains("spruce_foliage_placer") && !written.contains("pine_foliage_placer") && !written.contains("mega_pine_foliage_placer")) {
         return !written.contains("acacia_foliage_placer") && !written.contains("dark_oak_foliage_placer") && !written.contains("cherry_foliage_placer") ? TreeSpecies.Profile.BLOB : TreeSpecies.Profile.PLATE;
      } else {
         return TreeSpecies.Profile.CONE;
      }
   }

   public static Map<String, String> notGrown() {
      return notGrown;
   }

   private BiomeTrees() {
   }

   public static boolean covers(Holder<Biome> biome) {
      return biome.unwrapKey().map(read::containsKey).orElse(false);
   }

   public static TreeCover.Rule ruleFor(Holder<Biome> biome) {
      BiomeTrees.Read entry = (BiomeTrees.Read)biome.unwrapKey().map(read::get).orElse(null);
      return entry != null ? entry.rule() : null;
   }

   public static BiomeTrees.Water waterFor(Holder<Biome> biome) {
      BiomeTrees.Read entry = (BiomeTrees.Read)biome.unwrapKey().map(read::get).orElse(null);
      return entry != null ? entry.water() : BiomeTrees.Water.NONE;
   }

   public static List<Holder<PlacedFeature>> paintingFor(Holder<Biome> biome) {
      BiomeTrees.Read entry = (BiomeTrees.Read)biome.unwrapKey().map(read::get).orElse(null);
      return entry != null ? entry.painting() : List.of();
   }

   public static FoliageCover.Cover foliageFor(Holder<Biome> biome) {
      BiomeTrees.Read entry = (BiomeTrees.Read)biome.unwrapKey().map(read::get).orElse(null);
      return entry == null ? null : entry.foliage();
   }

   public static boolean paintingIsAMods(Holder<Biome> biome) {
      BiomeTrees.Read entry = (BiomeTrees.Read)biome.unwrapKey().map(read::get).orElse(null);
      return entry == null || entry.paintingIsAMods();
   }

   public static void read(RegistryAccess access, Iterable<Holder<Biome>> biomes, int minY, int maxY, int groundY, ChunkGenerator generator, ServerLevel level) {
      long startedAt = System.nanoTime();
      BiomeTrees.Parser parser = new BiomeTrees.Parser(access, minY, maxY, groundY, new TreeGrower.World(generator, minY, maxY - minY, level));
      Map<ResourceKey<Biome>, BiomeTrees.Read> next = new HashMap(read);
      int biomeCount = 0;
      int withTrees = 0;
      int withWater = 0;
      int painting = 0;
      int rewritten = 0;
      Iterator var16 = biomes.iterator();

      while(true) {
         Optional<ResourceKey<Biome>> key;
         boolean vanilla;
         TreeCover.Rule rule;
         while(true) {
            if (!var16.hasNext()) {
               read = next;
               notGrown = Map.copyOf(parser.whyNot);
               reportNotGrown();
               reportFoliage(next);
               if (biomeCount > 0) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen read the trees of {} biomes from their own definitions{}: {} grow trees, {} have ice or kelp of their own, {} features paint the ground; {} kinds of vanilla's, {} with vanilla's placers and {} of their mods' own types among them, {} of those grown; in {} ms", new Object[]{biomeCount, rewritten > 0 ? ", " + rewritten + " of them vanilla's rewritten by a data pack" : "", withTrees, withWater, painting, parser.vanillaKinds.size(), parser.parsedKinds, parser.foreignKinds, parser.grownKinds, (System.nanoTime() - startedAt) / 1000000L});
               }

               return;
            }

            Holder<Biome> biome = (Holder)var16.next();
            key = biome.unwrapKey();
            if (!key.isEmpty()) {
               vanilla = "minecraft".equals(((ResourceKey)key.get()).location().getNamespace());

               try {
                  rule = parser.rule(biome);
                  break;
               } catch (RuntimeException var22) {
                  VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read the trees of {}: {}", ((ResourceKey)key.get()).location(), var22.toString());
                  if (!vanilla) {
                     rule = null;
                     break;
                  }
               }
            }
         }

         FoliageCover.Cover cover = FoliageCover.Cover.of(parser.plants);
         if (vanilla) {
            if (!growsForeignTrees(rule) && parser.painting.isEmpty()) {
               if (cover != null) {
                  next.put((ResourceKey)key.get(), new BiomeTrees.Read((TreeCover.Rule)null, BiomeTrees.Water.NONE, List.of(), false, cover));
               }
               continue;
            }

            ++rewritten;
         }

         next.put((ResourceKey)key.get(), new BiomeTrees.Read(rule, parser.water, List.copyOf(parser.painting), parser.paintingIsAMods, cover));
         ++biomeCount;
         if (parser.water.any()) {
            ++withWater;
         }

         painting += parser.painting.size();
         if (rule != null) {
            ++withTrees;
         }
      }
   }

   private static void reportFoliage(Map<ResourceKey<Biome>, BiomeTrees.Read> read) {
      int covered = 0;
      int kinds = 0;
      double coverage = 0.0D;

      for(BiomeTrees.Read entry : read.values()) {
         if (entry.foliage() != null) {
            ++covered;
            kinds = Math.max(kinds, entry.foliage().kinds().length);
            coverage += entry.foliage().perColumn();
         }
      }

      if (covered == 0) {
         VoxySeedGen.LOGGER.debug("Voxy SeedGen found no plants to cover this dimension's ground with");
      } else {
         List<Map.Entry<ResourceKey<Biome>, BiomeTrees.Read>> densest = new ArrayList();

         for(Map.Entry<ResourceKey<Biome>, BiomeTrees.Read> entry : read.entrySet()) {
            if (((BiomeTrees.Read)entry.getValue()).foliage() != null) {
               densest.add(entry);
            }
         }

         densest.sort((left, right) -> Double.compare(((BiomeTrees.Read)right.getValue()).foliage().perColumn(), ((BiomeTrees.Read)left.getValue()).foliage().perColumn()));
         StringBuilder most = new StringBuilder();

         for(int i = 0; i < Math.min(5, densest.size()); ++i) {
            most.append(most.isEmpty() ? "" : ", ").append(((ResourceKey)((Map.Entry)densest.get(i)).getKey()).location().getPath()).append(' ').append(Math.round(100.0D * ((BiomeTrees.Read)((Map.Entry)densest.get(i)).getValue()).foliage().perColumn())).append('%');
         }

         VoxySeedGen.LOGGER.debug("Voxy SeedGen covers the ground of {} biomes with plants of their own: up to {} plant features in one biome, {}% of columns on average, most in {}", new Object[]{covered, kinds, Math.round(100.0D * coverage / (double)covered), most});
      }
   }

   private static void reportNotGrown() {
      if (!notGrown.isEmpty()) {
         Map<String, Integer> byReason = new LinkedHashMap();

         for(String reason : notGrown.values()) {
            byReason.merge(reason, 1, Integer::sum);
         }

         StringBuilder line = new StringBuilder();

         for(Map.Entry<String, Integer> counted : byReason.entrySet()) {
            line.append(line.isEmpty() ? "" : "; ").append(counted.getValue()).append(' ').append((String)counted.getKey());
         }

         VoxySeedGen.LOGGER.debug("Voxy SeedGen drew {} kinds of tree as a likeness rather than from their own definition: {}", notGrown.size(), line);
      }
   }

   private static boolean growsForeignTrees(TreeCover.Rule rule) {
      if (rule == null) {
         return false;
      } else {
         for(TreeShape tree : rule.species()) {
            if (tree instanceof ParsedTree) {
               ParsedTree parsed = (ParsedTree)tree;
               if (parsed.name().contains(":") && !parsed.name().startsWith("minecraft:")) {
                  return true;
               }
            }
         }

         return false;
      }
   }

   private static final class Parser {
      private final RegistryOps<JsonElement> ops;
      private final int minY;
      private final int maxY;
      private final RandomSource random = RandomSource.create(1592622821L);
      private final Map<ConfiguredFeature<?, ?>, List<BiomeTrees.Parser.Weighted>> shapes = new IdentityHashMap();
      private final Map<String, String> whyNot = new LinkedHashMap();
      private final Set<Object> containers = Collections.newSetFromMap(new IdentityHashMap());
      private final Map<ConfiguredFeature<?, ?>, BiomeTrees.Parser.Patch> patches = new IdentityHashMap();
      private final List<FoliageCover.Kind> plants = new ArrayList();
      private final Map<PlacedFeature, BiomeTrees.Parser.Placement> placements = new IdentityHashMap();
      final Set<TreeSpecies> vanillaKinds = EnumSet.noneOf(TreeSpecies.class);
      BiomeTrees.Water water = BiomeTrees.Water.NONE;
      final List<Holder<PlacedFeature>> painting = new ArrayList();
      boolean paintingIsAMods;
      int parsedKinds;
      int foreignKinds;
      int grownKinds;
      private Holder<Biome> biome;
      private BlockState ground;
      private final int groundY;
      private final TreeGrower.World world;
      private static final int GROWN_VARIANTS = 3;
      private static final int TALL = 3;
      private static final BlockPos FAR = new BlockPos(16384, 0, 16384);
      private static final Set<String> UNPLACEABLE = Set.of("minecraft:block_predicate_filter", "minecraft:surface_water_depth_filter", "minecraft:water_depth_threshold", "minecraft:environment_scan", "minecraft:carving_mask", "minecraft:random_offset", "minecraft:surface_relative_threshold_filter");

      private static String typeOf(Holder<ConfiguredFeature<?, ?>> holder) {
         return String.valueOf(BuiltInRegistries.FEATURE.getKey(((ConfiguredFeature)holder.value()).feature()));
      }

      Parser(RegistryAccess access, int minY, int maxY, int groundY, TreeGrower.World world) {
         this.ops = RegistryOps.create(JsonOps.INSTANCE, access);
         this.minY = minY;
         this.maxY = maxY;
         this.groundY = groundY;
         this.world = world;
      }

      TreeCover.Rule rule(Holder<Biome> biome) {
         this.biome = biome;
         this.water = BiomeTrees.Water.NONE;
         this.painting.clear();
         this.paintingIsAMods = false;
         this.plants.clear();
         BiomeSurfaces.Rule surface = BiomeSurfaces.ruleFor(biome);
         this.ground = surface == null ? null : surface.blockAt(biome, 0, this.groundY, 0, 1, 256, Integer.MIN_VALUE);
         List<TreeShape> kinds = new ArrayList();
         List<Double> rates = new ArrayList();
         List<Integer> lowest = new ArrayList();
         List<Integer> highest = new ArrayList();
         boolean bergs = false;
         boolean frozenTop = false;
         boolean kelp = false;

         for(HolderSet<PlacedFeature> step : ((Biome)biome.value()).getGenerationSettings().features()) {
            for(Holder<PlacedFeature> placed : step) {
               switch (typeOf(((PlacedFeature)placed.value()).feature())) {
                  case "minecraft:freeze_top_layer":
                     frozenTop = true;
                     break;
                  case "minecraft:kelp":
                     kelp = true;
               }

               List<BiomeTrees.Parser.Weighted> grown = this.shapes(((PlacedFeature)placed.value()).feature(), 0);
               if (grown.isEmpty()) {
                  if (!this.containers.contains(((PlacedFeature)placed.value()).feature().value())) {
                     String type = typeOf(((PlacedFeature)placed.value()).feature());
                     int namespaceEnds = type.indexOf(58);
                     if (namespaceEnds <= 0 || !BiomeTrees.NOT_PAINTED.contains(type.substring(0, namespaceEnds))) {
                        boolean mods = placed.unwrapKey().map((key) -> !"minecraft".equals(key.location().getNamespace())).orElse(true);
                        if (!type.startsWith("minecraft:") || mods && BiomeTrees.PAINTS_GROUND.contains(type)) {
                           this.painting.add(placed);
                           this.paintingIsAMods |= !type.startsWith("minecraft:");
                        } else {
                           BiomeTrees.Parser.Patch patch = this.plantsOf(placed);
                           if (patch != null) {
                              double perChunk = ((BiomeTrees.Parser.Placement)this.placements.computeIfAbsent((PlacedFeature)placed.value(), this::placement)).perChunk();
                              FoliageCover.Kind kind = this.kindOf(patch, perChunk);
                              if (kind != null) {
                                 this.plants.add(kind);
                              }
                           }
                        }
                     }
                  }
               } else {
                  BiomeTrees.Parser.Placement placement = (BiomeTrees.Parser.Placement)this.placements.computeIfAbsent((PlacedFeature)placed.value(), this::placement);
                  if (!(placement.perChunk() <= 0.0D)) {
                     for(BiomeTrees.Parser.Weighted tree : grown) {
                        bergs |= tree.shape().floats();
                        kinds.add(tree.shape());
                        rates.add(placement.perChunk() * tree.chance());
                        lowest.add(placement.lowest());
                        highest.add(placement.highest());
                     }
                  }
               }
            }
         }

         this.water = new BiomeTrees.Water(bergs, frozenTop, kelp);
         if (kinds.isEmpty()) {
            return null;
         } else {
            double total = 0.0D;
            double[] weights = new double[rates.size()];

            for(int i = 0; i < weights.length; ++i) {
               weights[i] = rates.get(i);
               total += weights[i];
            }

            return total <= 0.0D ? null : TreeCover.Rule.of(total, (TreeShape[])kinds.toArray(new TreeShape[0]), weights, lowest.stream().mapToInt(Integer::intValue).toArray(), highest.stream().mapToInt(Integer::intValue).toArray());
         }
      }

      private BiomeTrees.Parser.Placement placement(PlacedFeature feature) {
         double perChunk = 1.0D;
         boolean onSurface = false;
         int[] band = null;

         for(PlacementModifier modifier : feature.placement()) {
            JsonObject json = this.encode(PlacementModifier.CODEC, modifier);
            if (json != null) {
               switch (string(json, "type")) {
                  case "minecraft:count":
                  case "minecraft:count_on_every_layer":
                     perChunk *= this.mean(json.get("count"), 1.0D);
                     break;
                  case "minecraft:rarity_filter":
                     perChunk /= (double)Math.max(1, integer(json, "chance", 1));
                     break;
                  case "minecraft:noise_based_count":
                     perChunk *= this.noiseBasedCount(json);
                     break;
                  case "minecraft:noise_threshold_count":
                     perChunk *= this.noiseThresholdCount(json);
                     break;
                  case "minecraft:heightmap":
                  case "minecraft:environment_scan":
                     onSurface = true;
                     break;
                  case "minecraft:height_range":
                     if (!onSurface) {
                        band = this.band(json.get("height"));
                     }
               }
            }
         }

         if (band == null) {
            return new BiomeTrees.Parser.Placement(perChunk, Integer.MIN_VALUE, Integer.MAX_VALUE);
         } else {
            double hit = perChunk / (double)Math.max(1, band[1] - band[0] + 1);
            return new BiomeTrees.Parser.Placement(hit, band[0] - this.minY, band[1] - this.minY);
         }
      }

      private double noiseBasedCount(JsonObject json) {
         double ratio = number(json, "noise_to_count_ratio", 0.0D);
         double factor = Math.max(1.0E-6D, number(json, "noise_factor", 1.0D));
         double offset = number(json, "noise_offset", 0.0D);
         double sum = 0.0D;

         for(int i = 0; i < 2048; ++i) {
            double noise = Biome.BIOME_INFO_NOISE.getValue(sampleX(i) / factor, sampleZ(i) / factor, false);
            sum += Math.max(0.0D, Math.ceil((noise + offset) * ratio));
         }

         return sum / 2048.0D;
      }

      private double noiseThresholdCount(JsonObject json) {
         double level = number(json, "noise_level", 0.0D);
         double below = number(json, "below_noise", 0.0D);
         double above = number(json, "above_noise", 0.0D);
         double sum = 0.0D;

         for(int i = 0; i < 2048; ++i) {
            double noise = Biome.BIOME_INFO_NOISE.getValue(sampleX(i) / 200.0D, sampleZ(i) / 200.0D, false);
            sum += noise < level ? below : above;
         }

         return sum / 2048.0D;
      }

      private static double sampleX(int i) {
         return (double)((long)i * 7919L % 200003L) - 100000.0D;
      }

      private static double sampleZ(int i) {
         return (double)((long)i * 104729L % 200003L) - 100000.0D;
      }

      private int[] band(JsonElement json) {
         if (json != null && json.isJsonObject()) {
            JsonObject provider = json.getAsJsonObject();
            if (provider.has("value")) {
               int value = this.anchor(provider.get("value"));
               return new int[]{value, value};
            } else if (provider.has("min_inclusive") && provider.has("max_inclusive")) {
               int low = this.anchor(provider.get("min_inclusive"));
               int high = this.anchor(provider.get("max_inclusive"));
               return new int[]{Math.min(low, high), Math.max(low, high)};
            } else {
               return null;
            }
         } else {
            return null;
         }
      }

      private int anchor(JsonElement json) {
         if (json != null && json.isJsonObject()) {
            JsonObject anchor = json.getAsJsonObject();
            if (anchor.has("absolute")) {
               return anchor.get("absolute").getAsInt();
            } else if (anchor.has("above_bottom")) {
               return this.minY + anchor.get("above_bottom").getAsInt();
            } else {
               return anchor.has("below_top") ? this.maxY - 1 - anchor.get("below_top").getAsInt() : this.minY;
            }
         } else {
            return this.minY;
         }
      }

      private List<BiomeTrees.Parser.Weighted> shapes(Holder<ConfiguredFeature<?, ?>> holder, int depth) {
         if (depth > 6) {
            return List.of();
         } else {
            Optional<ResourceKey<ConfiguredFeature<?, ?>>> key = holder.unwrapKey();
            if (key.isPresent() && "minecraft".equals(((ResourceKey)key.get()).location().getNamespace())) {
               TreeSpecies species = (TreeSpecies)BiomeTrees.VANILLA_TREES.get(((ResourceKey)key.get()).location().getPath());
               if (species != null) {
                  this.vanillaKinds.add(species);
                  return List.of(new BiomeTrees.Parser.Weighted(species, 1.0D));
               }
            }

            ConfiguredFeature<?, ?> feature = (ConfiguredFeature)holder.value();
            List<BiomeTrees.Parser.Weighted> known = (List)this.shapes.get(feature);
            if (known != null) {
               return known;
            } else {
               String name = (String)key.map((k) -> k.location().toString()).orElse("an inline tree");
               List var10000;
               TreeSpecies var16;
               String type = String.valueOf(BuiltInRegistries.FEATURE.getKey(feature.feature()));
               switch (type) {
                  case "minecraft:tree":
                     var10000 = this.tree(name, feature, (TreeConfiguration)feature.config());
                     break;
                  case "minecraft:random_selector":
                     var10000 = this.selector((RandomFeatureConfiguration)feature.config(), depth);
                     break;
                  case "minecraft:simple_random_selector":
                     var10000 = this.uniform(((SimpleRandomFeatureConfiguration)feature.config()).features, depth);
                     break;
                  case "minecraft:iceberg":
                     label66: {
                        FeatureConfiguration var13 = feature.config();
                        if (var13 instanceof BlockStateConfiguration) {
                           BlockStateConfiguration ice = (BlockStateConfiguration)var13;
                           if (ice.state.is(Blocks.BLUE_ICE)) {
                              var16 = TreeSpecies.BLUE_ICEBERG;
                              break label66;
                           }
                        }

                        var16 = TreeSpecies.ICEBERG;
                     }

                     TreeSpecies berg = var16;
                     this.vanillaKinds.add(berg);
                     var10000 = List.of(new BiomeTrees.Parser.Weighted(berg, 1.0D));
                     break;
                  case "minecraft:huge_red_mushroom":
                     var10000 = List.of(new BiomeTrees.Parser.Weighted(TreeSpecies.RED_MUSHROOM, 1.0D));
                     break;
                  case "minecraft:huge_brown_mushroom":
                     var10000 = List.of(new BiomeTrees.Parser.Weighted(TreeSpecies.BROWN_MUSHROOM, 1.0D));
                     break;
                  case "minecraft:huge_fungus":
                  case "minecraft:chorus_plant":
                     var10000 = this.grownOnly(name, feature);
                     break;
                  default:
                     if (type.startsWith("minecraft:")) {
                        var10000 = List.of();
                     } else {
                        List<BiomeTrees.Parser.Weighted> held = this.contents(feature, depth);
                        if (held != null) {
                           this.containers.add(feature);
                           var10000 = held;
                        } else {
                           var10000 = this.foreign(name, type, feature);
                        }
                     }
               }

               List<BiomeTrees.Parser.Weighted> found = var10000;
               this.shapes.put(feature, found);
               return found;
            }
         }
      }

      private List<BiomeTrees.Parser.Weighted> selector(RandomFeatureConfiguration config, int depth) {
         List<BiomeTrees.Parser.Weighted> out = new ArrayList();
         double remaining = 1.0D;

         for(WeightedPlacedFeature entry : config.features) {
            double chance = remaining * (double)entry.chance;

            for(BiomeTrees.Parser.Weighted tree : this.shapes(((PlacedFeature)entry.feature.value()).feature(), depth + 1)) {
               out.add(new BiomeTrees.Parser.Weighted(tree.shape(), tree.chance() * chance));
            }

            remaining *= 1.0D - (double)entry.chance;
         }

         for(BiomeTrees.Parser.Weighted tree : this.shapes(((PlacedFeature)config.defaultFeature.value()).feature(), depth + 1)) {
            out.add(new BiomeTrees.Parser.Weighted(tree.shape(), tree.chance() * remaining));
         }

         return out;
      }

      private List<BiomeTrees.Parser.Weighted> uniform(HolderSet<PlacedFeature> features, int depth) {
         List<BiomeTrees.Parser.Weighted> out = new ArrayList();
         int count = features.size();

         for(Holder<PlacedFeature> entry : features) {
            for(BiomeTrees.Parser.Weighted tree : this.shapes(((PlacedFeature)entry.value()).feature(), depth + 1)) {
               out.add(new BiomeTrees.Parser.Weighted(tree.shape(), tree.chance() / (double)count));
            }
         }

         return out;
      }

      private List<BiomeTrees.Parser.Weighted> tree(String name, ConfiguredFeature<?, ?> feature, TreeConfiguration config) {
         BlockState log = this.state(config.trunkProvider);
         BlockState leaves = this.state(config.foliageProvider);
         JsonObject trunk = this.encode(TrunkPlacer.CODEC, config.trunkPlacer);
         JsonObject foliage = this.encode(FoliagePlacer.CODEC, config.foliagePlacer);
         if (log != null && leaves != null && trunk != null && foliage != null) {
            int base = integer(trunk, "base_height", 4);
            int varies = integer(trunk, "height_rand_a", 0) + integer(trunk, "height_rand_b", 0);
            double height = (double)base + (double)varies / 2.0D;
            double radius = this.mean(foliage.get("radius"), 2.0D);
            String trunkType = string(trunk, "type");
            TreeSpecies.Profile profile;
            double canopyRadius;
            double canopySpan;
            switch (string(foliage, "type")) {
               case "minecraft:acacia_foliage_placer":
                  profile = TreeSpecies.Profile.PLATE;
                  canopyRadius = radius + 1.0D;
                  canopySpan = 2.0D;
                  break;
               case "minecraft:spruce_foliage_placer":
                  profile = TreeSpecies.Profile.CONE;
                  canopyRadius = radius + 1.0D;
                  canopySpan = Math.max(3.0D, height - this.mean(foliage.get("trunk_height"), 1.0D));
                  break;
               case "minecraft:pine_foliage_placer":
                  profile = TreeSpecies.Profile.CONE;
                  canopyRadius = radius + 0.5D;
                  canopySpan = this.mean(foliage.get("height"), 3.0D);
                  break;
               case "minecraft:mega_pine_foliage_placer":
                  profile = TreeSpecies.Profile.CONE;
                  canopyRadius = radius + 2.5D;
                  canopySpan = this.mean(foliage.get("crown_height"), 13.0D);
                  break;
               case "minecraft:fancy_foliage_placer":
                  profile = TreeSpecies.Profile.BLOB;
                  canopyRadius = radius + 2.5D;
                  canopySpan = this.mean(foliage.get("height"), 4.0D) + 2.0D;
                  break;
               case "minecraft:dark_oak_foliage_placer":
                  profile = TreeSpecies.Profile.BLOB;
                  canopyRadius = radius + 2.0D;
                  canopySpan = 4.0D;
                  break;
               case "minecraft:random_spread_foliage_placer":
                  profile = TreeSpecies.Profile.BLOB;
                  canopyRadius = radius;
                  canopySpan = this.mean(foliage.get("foliage_height"), 3.0D) + 1.0D;
                  break;
               case "minecraft:cherry_foliage_placer":
                  profile = TreeSpecies.Profile.BLOB;
                  canopyRadius = radius + 1.0D;
                  canopySpan = this.mean(foliage.get("height"), 5.0D);
                  break;
               default:
                  profile = TreeSpecies.Profile.BLOB;
                  canopyRadius = radius + 0.5D;
                  double span = foliage.has("height") ? this.mean(foliage.get("height"), 3.0D) : (foliage.has("foliage_height") ? this.mean(foliage.get("foliage_height"), 3.0D) : (foliage.has("crown_height") ? this.mean(foliage.get("crown_height"), 3.0D) : 3.0D));
                  canopySpan = span + 1.0D;
            }

            switch (trunkType) {
               case "minecraft:fancy_trunk_placer":
                  canopySpan = Math.max(canopySpan, height * 0.55D);
                  canopyRadius = Math.max(canopyRadius, radius + 2.5D);
                  break;
               case "minecraft:upwards_branching_trunk_placer":
                  canopySpan = Math.max(canopySpan, height * 0.45D);
                  break;
               case "minecraft:dark_oak_trunk_placer":
                  profile = TreeSpecies.Profile.PLATE;
                  canopyRadius = Math.max(canopyRadius, radius + 2.0D);
                  canopySpan = Math.max(canopySpan, 3.0D);
                  break;
               case "minecraft:cherry_trunk_placer":
                  profile = TreeSpecies.Profile.PLATE;
                  canopyRadius = Math.max(canopyRadius, radius + 1.0D);
                  break;
               case "minecraft:giant_trunk_placer":
               case "minecraft:mega_jungle_trunk_placer":
                  canopyRadius = Math.max(canopyRadius, radius + 1.5D);
                  if (trunkType.endsWith("mega_jungle_trunk_placer")) {
                     canopySpan = Math.max(canopySpan, height * 0.4D);
                  }
            }

            ++this.parsedKinds;
            ParsedTree parsed = fitted(name, log, leaves, (double)base, varies, profile, canopyRadius, canopySpan);
            BiomeTrees.Parser.Grown grown = this.grow(name, feature, BiomeTrees.Parser.Accept.ANYTHING);
            return List.of(new BiomeTrees.Parser.Weighted(grown != null ? parsed.grownInto(grown.captures()) : parsed, 1.0D));
         } else {
            return List.of();
         }
      }

      private static ParsedTree fitted(String name, BlockState log, BlockState leaves, double lowest, int varies, TreeSpecies.Profile profile, double canopyRadius, double canopySpan) {
         int canopyHeight = profile == TreeSpecies.Profile.BLOB ? (int)Math.round(Math.max(2.0D, (canopySpan + 1.0D) / 1.4D)) : (int)Math.round(Math.max(1.0D, canopySpan));
         int bareTrunk = (int)Math.round(Math.max(1.0D, lowest + 1.0D - (double)canopyHeight));
         return new ParsedTree(name, log, leaves, bareTrunk, varies, (float)Math.min(8.0D, canopyRadius), Math.min(30, canopyHeight), profile, (TreeTemplates.Set)null);
      }

      private boolean positional(ConfiguredFeature<?, ?> feature, long seed, TreeGrower.Grown here) {
         TreeGrower.Grown far = TreeGrower.grow(feature, this.biome, seed, this.ground, this.world, FAR);
         if (far != null && !far.isEmpty() && far.positions().size() == here.positions().size()) {
            BlockPos hereAt = lowestOf(here.positions());
            BlockPos farAt = lowestOf(far.positions());

            for(int i = 0; i < here.positions().size(); ++i) {
               if (!((BlockPos)here.positions().get(i)).subtract(hereAt).equals(((BlockPos)far.positions().get(i)).subtract(farAt))) {
                  return true;
               }
            }

            return false;
         } else {
            return true;
         }
      }

      private static BlockPos lowestOf(List<BlockPos> positions) {
         int x = Integer.MAX_VALUE;
         int y = Integer.MAX_VALUE;
         int z = Integer.MAX_VALUE;

         for(BlockPos at : positions) {
            x = Math.min(x, at.getX());
            y = Math.min(y, at.getY());
            z = Math.min(z, at.getZ());
         }

         return new BlockPos(x, y, z);
      }

      private FoliageCover.Kind kindOf(BiomeTrees.Parser.Patch patch, double perChunk) {
         if (!(perChunk <= 0.0D) && !(patch.columns() <= 0.0D)) {
            double side = (double)Math.max(1, patch.side());
            double area = side * side;
            double patchesPerCell = perChunk * area / 256.0D;
            return patchesPerCell >= 1.0D ? FoliageCover.Kind.scattered(patch.provider(), Math.min(1.0D, patch.columns() * perChunk / 256.0D)) : FoliageCover.Kind.patched(patch.provider(), (int)side, patchesPerCell, Math.min(1.0D, patch.columns() / area));
         } else {
            return null;
         }
      }

      private BiomeTrees.Parser.Patch netherPlants(NetherForestVegetationConfig config) {
         int width = Math.max(1, config.spreadWidth);
         int height = Math.max(1, config.spreadHeight);
         double spread = triangularSpread(width);
         double area = spread * spread;
         double landing = (double)width * (double)width / (double)height;
         double columns = area <= 1.0D ? Math.min(1.0D, landing) : area * (1.0D - Math.pow(1.0D - 1.0D / area, landing));
         return new BiomeTrees.Parser.Patch(config.stateProvider, columns, 2 * (width - 1) + 1);
      }

      private static double triangularSpread(int width) {
         double squares = 0.0D;

         for(int d = -(width - 1); d <= width - 1; ++d) {
            double chance = (double)(width - Math.abs(d)) / ((double)width * (double)width);
            squares += chance * chance;
         }

         return 1.0D / squares;
      }

      private BiomeTrees.Parser.Patch plantsOf(Holder<PlacedFeature> placed) {
         ConfiguredFeature<?, ?> feature = (ConfiguredFeature)((PlacedFeature)placed.value()).feature().value();
         if (this.patches.containsKey(feature)) {
            return (BiomeTrees.Parser.Patch)this.patches.get(feature);
         } else {
            BiomeTrees.Parser.Patch found = this.readPlants(placed);
            this.patches.put(feature, found);
            return found;
         }
      }

      private BiomeTrees.Parser.Patch readPlants(Holder<PlacedFeature> placed) {
         for(PlacementModifier modifier : ((PlacedFeature)placed.value()).placement()) {
            String kind = String.valueOf(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.getKey(modifier.type()));
            if (UNPLACEABLE.contains(kind)) {
               return null;
            }
         }

         FeatureConfiguration config = ((ConfiguredFeature)((PlacedFeature)placed.value()).feature().value()).config();
         if (config instanceof NetherForestVegetationConfig nether) {
            return this.netherPlants(nether);
         } else if (!(config instanceof RandomPatchConfiguration patch)) {
            return null;
         } else {
            FeatureConfiguration provider = ((ConfiguredFeature)((PlacedFeature)patch.feature().value()).feature().value()).config();
            if (!(provider instanceof SimpleBlockConfiguration single)) {
               return null;
            } else {
               BlockStateProvider var20 = single.toPlace();
               RandomSource random = RandomSource.create(0L);
               boolean plants = false;

               for(int reach = 0; reach < 8 && !plants; ++reach) {
                  random.setSeed((long)reach * -7046029254386353131L);
                  plants = FoliageCover.standsOnGround(var20.getState(random, new BlockPos(reach * 977, this.groundY, reach * 1289)));
               }

               if (!plants) {
                  return null;
               } else {
                  double reach = 2.0D * (double)patch.xzSpread() + 1.0D;
                  double area = reach * reach;
                  double landing = (double)patch.tries() / (2.0D * (double)patch.ySpread() + 1.0D);
                  double columns = area <= 1.0D ? Math.min(1.0D, landing) : area * (1.0D - Math.pow(1.0D - 1.0D / area, landing));
                  return new BiomeTrees.Parser.Patch(var20, columns, (int)reach);
               }
            }
         }
      }

      private BiomeTrees.Parser.Grown grow(String name, ConfiguredFeature<?, ?> feature, BiomeTrees.Parser.Accept accept) {
         List<TreeTemplate> variants = new ArrayList();
         Map<BlockState, Integer> logs = new HashMap();
         Map<BlockState, Integer> leaves = new HashMap();
         Map<BlockState, Integer> all = new HashMap();
         int maxRadius = 0;

         for(int i = 0; i < 3; ++i) {
            long variant = (long)name.hashCode() * -7046029254386353131L + (long)i;
            TreeGrower.Grown tree = TreeGrower.grow(feature, this.biome, variant, this.ground, this.world);
            if (tree != null && !tree.isEmpty()) {
               int logCount = 0;
               int leafCount = 0;
               int height = 0;

               for(int b = 0; b < tree.states().size(); ++b) {
                  BlockState state = (BlockState)tree.states().get(b);
                  BlockState plain = state.getBlock().defaultBlockState();
                  all.merge(plain, 1, Integer::sum);
                  height = Math.max(height, ((BlockPos)tree.positions().get(b)).getY() + 1);
                  if (state.is(BlockTags.LOGS)) {
                     logs.merge(plain, 1, Integer::sum);
                     ++logCount;
                  } else if (state.is(BlockTags.LEAVES)) {
                     leaves.merge(plain, 1, Integer::sum);
                     ++leafCount;
                  }
               }

               boolean stands = logCount > 0 && leafCount > 0 && height >= 3;
               if (variants.isEmpty() && !stands && this.positional(feature, variant, tree)) {
                  this.whyNot.put(name, "grew something with no trunk and canopy that differs with where it stands, so it paints ground");
                  return null;
               }

               if (accept == BiomeTrees.Parser.Accept.TREE_OR_TALL && (logCount == 0 || leafCount == 0) && height < 3) {
                  this.whyNot.put(name, "grew " + height + " blocks tall with " + logCount + " logs and " + leafCount + " leaves, too small to draw");
                  return null;
               }

               TreeTemplate template = TreeTemplate.grown(name + " #" + (i + 1), tree.positions(), tree.states());
               variants.add(template);
               maxRadius = Math.max(maxRadius, template.maxRadius());
            }
         }

         if (variants.isEmpty()) {
            this.whyNot.put(name, "placed nothing on any ground it was offered");
            return null;
         } else {
            double[] cumulative = new double[variants.size()];

            for(int i = 0; i < cumulative.length; ++i) {
               cumulative[i] = (double)(i + 1) / (double)cumulative.length;
            }

            ++this.grownKinds;
            BlockState most = mostOf(all);
            BlockState log = mostOf(logs);
            BlockState leaf = mostOf(leaves);
            return new BiomeTrees.Parser.Grown(new TreeTemplates.Set((TreeTemplate[])variants.toArray(new TreeTemplate[0]), cumulative, maxRadius), log != null ? log : most, leaf != null ? leaf : most);
         }
      }

      private List<BiomeTrees.Parser.Weighted> grownOnly(String name, ConfiguredFeature<?, ?> feature) {
         BiomeTrees.Parser.Grown grown = this.grow(name, feature, BiomeTrees.Parser.Accept.ANYTHING);
         if (grown == null) {
            return List.of();
         } else {
            ParsedTree plant = new ParsedTree(name, grown.log(), grown.leaves(), 1, 0, 1.0F, 1, TreeSpecies.Profile.BLOB, (TreeTemplates.Set)null);
            return List.of(new BiomeTrees.Parser.Weighted(plant.grownInto(grown.captures()), 1.0D));
         }
      }

      private static BlockState mostOf(Map<BlockState, Integer> counts) {
         BlockState most = null;
         int mostCount = 0;

         for(Map.Entry<BlockState, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > mostCount) {
               most = (BlockState)entry.getKey();
               mostCount = entry.getValue();
            }
         }

         return most;
      }

      private List<BiomeTrees.Parser.Weighted> contents(ConfiguredFeature<?, ?> feature, int depth) {
         JsonObject json = this.encode(ConfiguredFeature.DIRECT_CODEC, feature);
         if (json != null) {
            JsonElement entries = json.get("config");
            if (entries instanceof JsonObject) {
               JsonObject config = (JsonObject)entries;
               ArrayList<JsonObject> var17 = new ArrayList<>();
               JsonElement var7 = config.get("features");
               if (var7 instanceof JsonArray) {
                  for(JsonElement element : (JsonArray)var7) {
                     if (element instanceof JsonObject) {
                        JsonObject entry = (JsonObject)element;
                        var17.add(entry);
                     }
                  }
               } else if (config.has("feature")) {
                  var17.add(config);
               }

               if (var17.isEmpty()) {
                  return null;
               }

               double total = 0.0D;

               for(JsonObject entry : var17) {
                  total += this.weightOf(entry);
               }

               List<BiomeTrees.Parser.Weighted> out = new ArrayList();

               for(JsonObject entry : var17) {
                  JsonElement shareJson = entry.get("data");
                  JsonObject var10000;
                  if (shareJson instanceof JsonObject) {
                     JsonObject wrapped = (JsonObject)shareJson;
                     var10000 = wrapped;
                  } else {
                     var10000 = entry;
                  }

                  JsonObject held = var10000;
                  Holder<ConfiguredFeature<?, ?>> child = (Holder)ConfiguredFeature.CODEC.parse(this.ops, held.get("feature")).result().orElse(null);
                  if (child != null) {
                     double share = total > 0.0D ? this.weightOf(entry) / total : 1.0D / (double)var17.size();

                     for(BiomeTrees.Parser.Weighted tree : this.shapes(child, depth + 1)) {
                        out.add(new BiomeTrees.Parser.Weighted(tree.shape(), tree.chance() * share));
                     }
                  }
               }

               return out;
            }
         }

         return null;
      }

      private double weightOf(JsonObject entry) {
         JsonElement weight = entry.get("weight");
         if (weight instanceof JsonPrimitive number) {
            if (number.isNumber()) {
               return Math.max(0.0D, number.getAsDouble());
            }
         }

         return 1.0D;
      }

      private List<BiomeTrees.Parser.Weighted> foreign(String name, String type, ConfiguredFeature<?, ?> feature) {
         BiomeTrees.Parser.Grown grown = this.grow(name, feature, BiomeTrees.Parser.Accept.TREE_OR_TALL);
         if (grown != null) {
            ++this.foreignKinds;
            ParsedTree tree = new ParsedTree(name, grown.log(), grown.leaves(), 1, 0, 1.0F, 1, TreeSpecies.Profile.BLOB, (TreeTemplates.Set)null);
            return List.of(new BiomeTrees.Parser.Weighted(tree.grownInto(grown.captures()), 1.0D));
         } else {
            JsonObject json = this.encode(ConfiguredFeature.DIRECT_CODEC, feature);
            if (json != null) {
               JsonElement blocks = json.get("config");
               if (blocks instanceof JsonObject) {
                  JsonObject config = (JsonObject)blocks;
                  ArrayList var27 = new ArrayList();
                  this.collectBlocks(config, "", var27);
                  BlockState log = pick(var27, (state) -> state.is(BlockTags.LOGS), "trunk", "log", "stem");
                  BlockState leaves = pick(var27, (state) -> state.is(BlockTags.LEAVES), "foliage", "leaves", "leaf");
                  if (log != null && leaves != null) {
                     JsonElement min = field(config, "min_height");
                     JsonElement max = field(config, "max_height");
                     JsonElement base = field(config, "base_height");
                     double lowest;
                     double tallest;
                     if (min == null && max == null) {
                        if (base != null) {
                           lowest = this.mean(base, 5.0D);
                           tallest = lowest + this.mean(field(config, "height_rand_a"), 0.0D) + this.mean(field(config, "height_rand_b"), 0.0D);
                        } else {
                           lowest = this.mean(field(config, "height", "trunk_height"), 5.0D);
                           tallest = lowest;
                        }
                     } else {
                        lowest = this.mean(min, this.mean(max, 5.0D));
                        tallest = Math.max(lowest, this.mean(max, lowest));
                     }

                     double height = (lowest + tallest) / 2.0D;
                     TreeSpecies.Profile profile = BiomeTrees.profileOf(config);
                     double canopyRadius;
                     double canopySpan;
                     switch (profile) {
                        case CONE:
                           canopyRadius = 1.0D + height * 0.15D;
                           canopySpan = Math.max(3.0D, height * 0.7D);
                           break;
                        case PLATE:
                           canopyRadius = 2.0D + height * 0.2D;
                           canopySpan = 2.0D;
                           break;
                        default:
                           canopyRadius = 1.5D + height * 0.2D;
                           canopySpan = Math.max(3.0D, height * 0.45D);
                     }

                     JsonElement radius = field(config, "max_leaves_radius", "leaves_radius", "foliage_radius", "radius");
                     if (radius != null) {
                        canopyRadius = this.mean(radius, canopyRadius - 1.0D) + 1.0D;
                     }

                     JsonElement span = field(config, "foliage_height", "leaf_layers", "crown_height");
                     if (span != null) {
                        canopySpan = this.mean(span, canopySpan - 1.0D) + 1.0D;
                     }

                     if (this.mean(field(config, "trunk_width"), 1.0D) >= 2.0D) {
                        ++canopyRadius;
                     }

                     ++this.foreignKinds;
                     return List.of(new BiomeTrees.Parser.Weighted(fitted(name, log, leaves, lowest, (int)Math.round(tallest - lowest), profile, canopyRadius, canopySpan), 1.0D));
                  }

                  return List.of();
               }
            }

            return List.of();
         }
      }

      private void collectBlocks(JsonElement json, String path, List<BiomeTrees.Parser.Named> out) {
         if (json.isJsonArray()) {
            for(JsonElement element : json.getAsJsonArray()) {
               this.collectBlocks(element, path, out);
            }

         } else if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            if (object.get("Name") instanceof JsonPrimitive) {
               BlockState.CODEC.parse(this.ops, object).result().ifPresent((state) -> out.add(new BiomeTrees.Parser.Named(path, state)));
            } else {
               for(Map.Entry<String, JsonElement> entry : object.entrySet()) {
                  this.collectBlocks((JsonElement)entry.getValue(), path + "/" + (String)entry.getKey(), out);
               }

            }
         }
      }

      private static BlockState pick(List<BiomeTrees.Parser.Named> blocks, Predicate<BlockState> test, String... preferred) {
         BlockState first = null;

         for(BiomeTrees.Parser.Named named : blocks) {
            if (test.test(named.state())) {
               for(String word : preferred) {
                  if (named.path().contains(word)) {
                     return named.state();
                  }
               }

               if (first == null) {
                  first = named.state();
               }
            }
         }

         return first;
      }

      private static JsonElement field(JsonObject config, String... names) {
         ArrayDeque<JsonObject> queue = new ArrayDeque();
         queue.add(config);

         while(!queue.isEmpty()) {
            JsonObject object = (JsonObject)queue.poll();

            for(String name : names) {
               if (object.has(name)) {
                  return object.get(name);
               }
            }

            for(Map.Entry<String, JsonElement> entry : object.entrySet()) {
               JsonElement value = (JsonElement)entry.getValue();
               if (value.isJsonObject()) {
                  queue.add(value.getAsJsonObject());
               } else if (value.isJsonArray()) {
                  for(JsonElement element : value.getAsJsonArray()) {
                     if (element.isJsonObject()) {
                        queue.add(element.getAsJsonObject());
                     }
                  }
               }
            }
         }

         return null;
      }

      private static Set<String> words(String id) {
         Set<String> words = new HashSet();

         for(String word : id.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (!word.isEmpty()) {
               words.add(word);
            }
         }

         return words;
      }

      private static boolean anyOf(Set<String> words, Set<String> wanted) {
         for(String word : wanted) {
            if (words.contains(word)) {
               return true;
            }
         }

         return false;
      }

      private BlockState state(BlockStateProvider provider) {
         Map<BlockState, Integer> seen = new HashMap();
         BlockState best = null;
         int bestCount = 0;

         for(int i = 0; i < 32; ++i) {
            BlockState state;
            try {
               state = provider.getState(this.random, BlockPos.ZERO);
            } catch (RuntimeException var8) {
               return best;
            }

            int count = seen.merge(state, 1, Integer::sum);
            if (count > bestCount) {
               best = state;
               bestCount = count;
            }
         }

         return best;
      }

      private <T> JsonObject encode(Codec<T> codec, T value) {
         return (JsonObject)codec.encodeStart(this.ops, value).result().filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject).orElse(null);
      }

      private double mean(JsonElement json, double fallback) {
         return json == null ? fallback : IntProvider.CODEC.parse(this.ops, json).result().map((provider) -> {
            double sum = 0.0D;

            for(int i = 0; i < 2048; ++i) {
               sum += (double)provider.sample(this.random);
            }

            return sum / 2048.0D;
         }).orElse(fallback);
      }

      private static String string(JsonObject json, String name) {
         JsonElement value = json.get(name);
         return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
      }

      private static int integer(JsonObject json, String name, int fallback) {
         JsonElement value = json.get(name);
         return value != null && value.isJsonPrimitive() ? value.getAsInt() : fallback;
      }

      private static double number(JsonObject json, String name, double fallback) {
         JsonElement value = json.get(name);
         return value != null && value.isJsonPrimitive() ? value.getAsDouble() : fallback;
      }

      private static enum Accept {
         ANYTHING,
         TREE_OR_TALL;
      }

      private static record Grown(TreeTemplates.Set captures, BlockState log, BlockState leaves) {
      }

      private static record Named(String path, BlockState state) {
      }

      private static record Patch(BlockStateProvider provider, double columns, int side) {
      }

      private static record Placement(double perChunk, int lowest, int highest) {
      }

      private static record Weighted(TreeShape shape, double chance) {
      }
   }

   private static record Read(TreeCover.Rule rule, BiomeTrees.Water water, List<Holder<PlacedFeature>> painting, boolean paintingIsAMods, FoliageCover.Cover foliage) {
   }

   public static record Water(boolean bergs, boolean frozenTop, boolean kelp) {
      static final BiomeTrees.Water NONE = new BiomeTrees.Water(false, false, false);

      public boolean any() {
         return this.bergs || this.frozenTop || this.kelp;
      }
   }
}
