package me.cortex.voxy.seedgen.terrain;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceSystem;
import net.minecraft.world.level.levelgen.SurfaceRules.RuleSource;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

public final class BiomeSurfaces {
   private static final String VANILLA = "minecraft";
   private static final Object BANDS = new Object();
   private static volatile Map<ResourceKey<Biome>, BiomeSurfaces.Rule> read = Map.of();
   public static final int DEEP = 256;
   private static final BiomeSurfaces.Test ALWAYS = (context) -> true;
   private static final BiomeSurfaces.Test NEVER = (context) -> false;

   private BiomeSurfaces() {
   }

   public static boolean covers(Holder<Biome> biome) {
      return biome.unwrapKey().map(read::containsKey).orElse(false);
   }

   public static BiomeSurfaces.Rule ruleFor(Holder<Biome> biome) {
      return (BiomeSurfaces.Rule)biome.unwrapKey().map(read::get).orElse(null);
   }

   public static void read(RegistryAccess access, NoiseGeneratorSettings settings, RandomState randomState, Iterable<Holder<Biome>> biomes, int minY, int height, SurfaceRules.RuleSource vanillaRule) {
      long startedAt = System.nanoTime();
      RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
      JsonElement rule = (JsonElement)RuleSource.CODEC.encodeStart(ops, settings.surfaceRule()).resultOrPartial((problem) -> VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read this world's surface rule: {}", problem)).orElse(null);
      if (rule != null) {
         JsonElement vanilla = vanillaRule == null ? null : (JsonElement)RuleSource.CODEC.encodeStart(ops, vanillaRule).result().orElse(null);
         boolean rewrittenRule = vanilla == null || !vanilla.equals(rule);
         BiomeSurfaces.Compiler compiler = new BiomeSurfaces.Compiler(ops, randomState, minY, height, settings.seaLevel());
         Map<ResourceKey<Biome>, BiomeSurfaces.Rule> next = new HashMap(read);
         int count = 0;
         int unread = 0;
         int rewritten = 0;
         Iterator var18 = biomes.iterator();

         while(true) {
            Optional<ResourceKey<Biome>> key;
            boolean isVanilla;
            BiomeSurfaces.Node compiled;
            while(true) {
               if (!var18.hasNext()) {
                  read = next;
                  if (count > 0 || unread > 0) {
                     VoxySeedGen.LOGGER.info("Voxy SeedGen read the ground of {} biomes from the world's surface rule{} ({} nodes, {} noises) in {} ms{}{}", new Object[]{count, rewritten > 0 ? ", " + rewritten + " of them vanilla's rewritten by a data pack" : "", compiler.nodes, compiler.noises.size(), (System.nanoTime() - startedAt) / 1000000L, unread > 0 ? "; " + unread + " left to the tables" : "", compiler.unknown.isEmpty() ? "" : "; types not understood: " + String.valueOf(compiler.unknown)});
                  }

                  return;
               }

               Holder<Biome> biome = (Holder)var18.next();
               key = biome.unwrapKey();
               if (!key.isEmpty()) {
                  isVanilla = "minecraft".equals(((ResourceKey)key.get()).location().getNamespace());

                  try {
                     compiled = compiler.rule(rule, biome);
                     break;
                  } catch (RuntimeException var24) {
                     VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read the ground of {}: {}", ((ResourceKey)key.get()).location(), var24.toString());
                  }
               }
            }

            if (compiled == null) {
               ++unread;
            } else {
               if (isVanilla) {
                  if (!rewrittenRule) {
                     continue;
                  }

                  ++rewritten;
               }

               next.put((ResourceKey)key.get(), new BiomeSurfaces.Rule(compiled, randomState.surfaceSystem()));
               ++count;
            }
         }
      }
   }

   private static final class Compiler {
      private final RegistryOps<JsonElement> ops;
      private final RandomState randomState;
      private final int minY;
      private final int height;
      private final int seaLevel;
      private final Map<JsonElement, BlockState> blocks = new IdentityHashMap();
      final Map<String, NormalNoise> noises = new HashMap();
      private final Map<String, PositionalRandomFactory> randoms = new HashMap();
      final Set<String> unknown = new TreeSet();
      int nodes;

      Compiler(RegistryOps<JsonElement> ops, RandomState randomState, int minY, int height, int seaLevel) {
         this.ops = ops;
         this.randomState = randomState;
         this.minY = minY;
         this.height = height;
         this.seaLevel = seaLevel;
      }

      BiomeSurfaces.Node rule(JsonElement json, Holder<Biome> biome) {
         if (json != null && json.isJsonObject()) {
            ++this.nodes;
            JsonObject rule = json.getAsJsonObject();
            String type = string(rule, "type");
            switch (type) {
               case "minecraft:sequence":
                  JsonElement list = rule.get("sequence");
                  if (list != null && list.isJsonArray()) {
                     List<BiomeSurfaces.Node> steps = new ArrayList();

                     for(JsonElement step : list.getAsJsonArray()) {
                        steps.add(this.rule(step, biome));
                     }

                     return sequence(steps);
                  } else {
                     return null;
                  }
               case "terrablender:merged":
                  String namespace = (String)biome.unwrapKey().map((key) -> key.location().getNamespace()).orElse("");
                  JsonElement sources = rule.get("sources");
                  List<BiomeSurfaces.Node> steps = new ArrayList();
                  if (sources != null && sources.isJsonObject()) {
                     steps.add(this.rule(sources.getAsJsonObject().get(namespace), biome));
                  }

                  steps.add(this.rule(rule.get("base"), biome));
                  return sequence(steps);
               case "minecraft:condition":
                  BiomeSurfaces.Test test = this.test(rule.get("if_true"), biome);
                  if (test == BiomeSurfaces.NEVER) {
                     return null;
                  } else {
                     BiomeSurfaces.Node then = this.rule(rule.get("then_run"), biome);
                     if (then != null && test != BiomeSurfaces.ALWAYS) {
                        return (context) -> test.test(context) ? then.apply(context) : null;
                     }

                     return then;
                  }
               case "minecraft:block":
                  BlockState state = this.block(rule.get("result_state"));
                  return state == null ? null : (context) -> state;
               case "minecraft:bandlands":
                  return (context) -> BiomeSurfaces.BANDS;
               default:
                  this.unknown.add(type);
                  return null;
            }
         } else {
            return null;
         }
      }

      private static BiomeSurfaces.Node sequence(List<BiomeSurfaces.Node> steps) {
         steps.removeIf(Objects::isNull);
         if (steps.isEmpty()) {
            return null;
         } else if (steps.size() == 1) {
            return (BiomeSurfaces.Node)steps.get(0);
         } else {
            BiomeSurfaces.Node[] sequence = (BiomeSurfaces.Node[])steps.toArray(new BiomeSurfaces.Node[0]);
            return (context) -> {
               for(BiomeSurfaces.Node step : sequence) {
                  Object result = step.apply(context);
                  if (result != null) {
                     return result;
                  }
               }

               return null;
            };
         }
      }

      BiomeSurfaces.Test test(JsonElement json, Holder<Biome> biome) {
         if (json != null && json.isJsonObject()) {
            ++this.nodes;
            JsonObject test = json.getAsJsonObject();
            switch (string(test, "type")) {
               case "minecraft:biome":
                  JsonElement is = test.get("biome_is");

                  Iterable<JsonElement> isNames = is == null ? List.<JsonElement>of() : (is.isJsonArray() ? (Iterable<JsonElement>)is.getAsJsonArray() : List.<JsonElement>of(is));

                  for(JsonElement name : isNames) {
                     if (name.isJsonPrimitive() && named(biome, name.getAsString())) {
                        return BiomeSurfaces.ALWAYS;
                     }
                  }

                  return BiomeSurfaces.NEVER;
               case "minecraft:not":
                  BiomeSurfaces.Test inverted = this.test(test.get("invert"), biome);
                  if (inverted == BiomeSurfaces.ALWAYS) {
                     return BiomeSurfaces.NEVER;
                  } else {
                     if (inverted == BiomeSurfaces.NEVER) {
                        return BiomeSurfaces.ALWAYS;
                     }

                     return (context) -> !inverted.test(context);
                  }
               case "minecraft:noise_threshold":
                  NormalNoise noise = this.noise(string(test, "noise"));
                  if (noise == null) {
                     return BiomeSurfaces.NEVER;
                  }

                  double min = number(test, "min_threshold", Double.NEGATIVE_INFINITY);
                  double max = number(test, "max_threshold", Double.POSITIVE_INFINITY);
                  return (context) -> {
                     double value = noise.getValue((double)context.x, 0.0D, (double)context.z);
                     return value >= min && value <= max;
                  };
               case "minecraft:y_above":
                  int anchor = this.anchor(test.get("anchor"));
                  int multiplier = integer(test, "surface_depth_multiplier", 0);
                  boolean addStoneDepth = bool(test, "add_stone_depth");
                  return (context) -> context.y + (addStoneDepth ? context.stoneDepthAbove : 0) >= anchor + context.surfaceDepth() * multiplier;
               case "minecraft:water":
                  int waterOffset = integer(test, "offset", 0);
                  int waterMultiplier = integer(test, "surface_depth_multiplier", 0);
                  boolean waterAddStoneDepth = bool(test, "add_stone_depth");
                  return (context) -> context.waterHeight == Integer.MIN_VALUE || context.y + (waterAddStoneDepth ? context.stoneDepthAbove : 0) >= context.waterHeight + waterOffset + context.surfaceDepth() * waterMultiplier;
               case "minecraft:stone_depth":
                  int stoneOffset = integer(test, "stoneOffset", 0);
                  boolean addSurfaceDepth = bool(test, "add_surface_depth");
                  int secondaryRange = integer(test, "secondary_depth_range", 0);
                  boolean ceiling = "ceiling".equals(string(test, "surface_type"));
                  return (context) -> {
                     int surfaceDepth = addSurfaceDepth ? context.surfaceDepth() : 0;
                     int secondaryDepth = secondaryRange == 0 ? 0 : (int)Mth.map(context.secondary(), -1.0D, 1.0D, 0.0D, (double)secondaryRange);
                     int depth = ceiling ? context.stoneDepthBelow : context.stoneDepthAbove;
                     return depth <= 1 + stoneOffset + surfaceDepth + secondaryDepth;
                  };
               case "minecraft:vertical_gradient":
                  int trueAtAndBelow = this.anchor(test.get("true_at_and_below"));
                  int falseAtAndAbove = this.anchor(test.get("false_at_and_above"));
                  PositionalRandomFactory random = this.random(string(test, "random_name"));
                  return (context) -> {
                     if (context.y <= trueAtAndBelow) {
                        return true;
                     } else if (context.y < falseAtAndAbove && random != null) {
                        double chance = Mth.map((double)context.y, (double)trueAtAndBelow, (double)falseAtAndAbove, 1.0D, 0.0D);
                        return (double)random.at(context.x, context.y, context.z).nextFloat() < chance;
                     } else {
                        return false;
                     }
                  };
               case "minecraft:temperature":
                  return (context) -> ((Biome)context.biome.value()).coldEnoughToSnow(context.pos.set(context.x, context.y, context.z));
               case "minecraft:hole":
                  return (context) -> context.surfaceDepth() <= 0;
               case "minecraft:above_preliminary_surface":
                  return BiomeSurfaces.ALWAYS;
               case "minecraft:steep":
                  return BiomeSurfaces.NEVER;
               default:
                  this.unknown.add(string(test, "type"));
                  return BiomeSurfaces.NEVER;
            }
         } else {
            return BiomeSurfaces.NEVER;
         }
      }

      private BlockState block(JsonElement json) {
         return json == null ? null : (BlockState)this.blocks.computeIfAbsent(json, (state) -> (BlockState)BlockState.CODEC.parse(this.ops, state).result().orElse(null));
      }

      private static boolean named(Holder<Biome> biome, String id) {
         boolean tag = id.startsWith("#");
         ResourceLocation location = ResourceLocation.tryParse(tag ? id.substring(1) : id);
         if (location == null) {
            return false;
         } else {
            return tag ? biome.is(TagKey.create(Registries.BIOME, location)) : biome.is(location);
         }
      }

      private NormalNoise noise(String id) {
         return (NormalNoise)this.noises.computeIfAbsent(id, (name) -> {
            ResourceLocation location = ResourceLocation.tryParse(name);
            if (location == null) {
               return null;
            } else {
               try {
                  return this.randomState.getOrCreateNoise(ResourceKey.create(Registries.NOISE, location));
               } catch (RuntimeException var4) {
                  return null;
               }
            }
         });
      }

      private PositionalRandomFactory random(String id) {
         return (PositionalRandomFactory)this.randoms.computeIfAbsent(id, (name) -> {
            ResourceLocation location = ResourceLocation.tryParse(name);
            return location == null ? null : this.randomState.getOrCreateRandomFactory(location);
         });
      }

      private int anchor(JsonElement json) {
         if (json != null && json.isJsonObject()) {
            JsonObject anchor = json.getAsJsonObject();
            if (anchor.has("absolute")) {
               return anchor.get("absolute").getAsInt();
            } else if (anchor.has("above_bottom")) {
               return this.minY + anchor.get("above_bottom").getAsInt();
            } else {
               return anchor.has("below_top") ? this.minY + this.height - 1 - anchor.get("below_top").getAsInt() : this.minY;
            }
         } else {
            return this.minY;
         }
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

      private static boolean bool(JsonObject json, String name) {
         JsonElement value = json.get(name);
         return value != null && value.isJsonPrimitive() && value.getAsBoolean();
      }
   }

   private static final class Context {
      SurfaceSystem system;
      Holder<Biome> biome;
      int x;
      int y;
      int z;
      int stoneDepthAbove;
      int stoneDepthBelow;
      int waterHeight;
      private int surfaceDepth;
      private boolean surfaceDepthKnown;
      private double secondary;
      private boolean secondaryKnown;
      final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

      void begin(SurfaceSystem system, Holder<Biome> biome, int x, int z, int waterHeight) {
         this.system = system;
         this.biome = biome;
         this.x = x;
         this.z = z;
         this.waterHeight = waterHeight;
         this.surfaceDepthKnown = false;
         this.secondaryKnown = false;
      }

      void at(int y, int stoneDepthAbove, int stoneDepthBelow) {
         this.y = y;
         this.stoneDepthAbove = stoneDepthAbove;
         this.stoneDepthBelow = stoneDepthBelow;
      }

      int surfaceDepth() {
         if (!this.surfaceDepthKnown) {
            this.surfaceDepth = this.system.getSurfaceDepth(this.x, this.z);
            this.surfaceDepthKnown = true;
         }

         return this.surfaceDepth;
      }

      double secondary() {
         if (!this.secondaryKnown) {
            this.secondary = this.system.getSurfaceSecondary(this.x, this.z);
            this.secondaryKnown = true;
         }

         return this.secondary;
      }
   }

   public static final class Cover {
      public BlockState top;
      public BlockState filler;
      public boolean banded;
   }

   private interface Node {
      Object apply(BiomeSurfaces.Context var1);
   }

   public static final class Rule {
      private final BiomeSurfaces.Node root;
      private final SurfaceSystem system;
      private final ThreadLocal<BiomeSurfaces.Context> contexts = ThreadLocal.withInitial(BiomeSurfaces.Context::new);

      Rule(BiomeSurfaces.Node root, SurfaceSystem system) {
         this.root = root;
         this.system = system;
      }

      public boolean cover(Holder<Biome> biome, int x, int surfaceY, int z, int waterHeight, BiomeSurfaces.Cover out) {
         BiomeSurfaces.Context context = (BiomeSurfaces.Context)this.contexts.get();
         context.begin(this.system, biome, x, z, waterHeight);
         context.at(surfaceY, 1, 256);
         Object top = this.root == null ? null : this.root.apply(context);
         context.at(surfaceY - 1, 2, 256);
         Object filler = this.root == null ? null : this.root.apply(context);
         out.banded = top == BiomeSurfaces.BANDS;
         BlockState var10001;
         if (top instanceof BlockState state) {
            var10001 = state;
         } else {
            var10001 = null;
         }

         out.top = var10001;
         if (filler instanceof BlockState state) {
            var10001 = state;
         } else {
            var10001 = null;
         }

         out.filler = var10001;
         return top != null;
      }

      public BlockState blockAt(Holder<Biome> biome, int x, int y, int z, int stoneDepthAbove, int stoneDepthBelow, int waterHeight) {
         if (this.root == null) {
            return null;
         } else {
            BiomeSurfaces.Context context = (BiomeSurfaces.Context)this.contexts.get();
            context.begin(this.system, biome, x, z, waterHeight);
            context.at(y, stoneDepthAbove, stoneDepthBelow);
            Object var10 = this.root.apply(context);
            BlockState var10000;
            if (var10 instanceof BlockState) {
               BlockState state = (BlockState)var10;
               var10000 = state;
            } else {
               var10000 = null;
            }

            return var10000;
         }
      }
   }

   private interface Test {
      boolean test(BiomeSurfaces.Context var1);
   }
}
