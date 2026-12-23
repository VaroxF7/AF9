package me.cortex.voxy.seedgen.terrain;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.compat.DynamicTreesData;
import me.cortex.voxy.seedgen.core.SeedServerStart;
import me.cortex.voxy.seedgen.platform.Platform;
import me.cortex.voxy.seedgen.platform.Services;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagManager;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoader;

public final class ClientWorldgen {
   private static final String PACK_FOLDER = "voxyseedgen-datapacks";
   private static volatile Registry<LevelStem> stems;
   private static volatile RegistryAccess.Frozen loaded;
   private static volatile boolean tried;
   private static volatile CloseableResourceManager kept;
   private static volatile boolean fellBack;
   private static volatile List<String> packNames = List.of();
   private static final boolean LAND_ONLY = Boolean.getBoolean("voxyseedgen.landOnly");
   private static final Set<String> NEEDED = Set.of("dimension_type", "world_clock", "timeline", "dimension");

   private ClientWorldgen() {
   }

   public static RegistryAccess.Frozen get() {
      RegistryAccess.Frozen known = loaded;
      if (known == null && !tried) {
         synchronized(ClientWorldgen.class) {
            if (loaded == null && !tried) {
               tried = true;
               loaded = load();
               return loaded;
            } else {
               return loaded;
            }
         }
      } else {
         return known;
      }
   }

   /** the data the registries were read from, kept open (null when they could not be read) */
   public static ResourceManager resources() {
      get();
      return kept;
   }

   /** tests: stand in for the game's worldgen data (registries and the data they were read from) */
   static void useForTests(RegistryAccess.Frozen registries, CloseableResourceManager data) {
      loaded = registries;
      kept = data;
      tried = true;
   }

   public static boolean fellBack() {
      return fellBack;
   }

   public static List<String> packNames() {
      get();
      return packNames;
   }

   public static Registry<LevelStem> dimensions() {
      get();
      return stems;
   }

   private static RegistryAccess.Frozen load() {
      RegistryAccess.Frozen whole = LAND_ONLY ? null : attempt(true, true);
      if (whole != null) {
         return whole;
      } else {
         RegistryAccess.Frozen landOnly = attempt(true, false);
         if (landOnly != null) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen read this game's worldgen data without the registries that shape no land, one of which would not load. Terrain is unaffected unless a mod's density functions name a registry of its own.");
            return landOnly;
         } else {
            fellBack = true;
            VoxySeedGen.LOGGER.warn("Voxy SeedGen is falling back to vanilla's worldgen definitions. Terrain will be right for a vanilla world and wrong for a modded one.");
            return attempt(false, true);
         }
      }
   }

   /**
    * Forge's biome modifiers (data/&lt;mod&gt;/forge/biome_modifier) applied to this copy of the biomes, as a server applies them when it starts: they add and remove
    * features (Novigen removes the vanilla icebergs, a mod adds its own plants...), which changes the feature lists the real chunks decorate with and so which
    * random seed each feature gets. Without them the plants and trees of the far terrain would stand at other places than the real ones.
    */
   static void applyBiomeModifiers(RegistryAccess access) {
      try {
         applyBiomeModifiers(access, access.registryOrThrow(net.minecraftforge.registries.ForgeRegistries.Keys.BIOME_MODIFIERS).holders().map(Holder::value).toList());
      } catch (LinkageError | RuntimeException e) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not apply the biome modifiers ({}); features the real world adds or removes are not known to the far terrain", e.toString());
      }
   }

   /** the modifiers in load order, applied to every biome of the registry (what a server does when it starts) */
   static void applyBiomeModifiers(RegistryAccess access, List<net.minecraftforge.common.world.BiomeModifier> modifiers) {
      Set<String> failed = new java.util.concurrent.ConcurrentSkipListSet<>();
      List<net.minecraftforge.common.world.BiomeModifier> careful = modifiers.stream().map((modifier) -> careful(access, modifier, failed)).toList();
      access.registryOrThrow(Registries.BIOME).holders().forEach((biome) -> biome.value().modifiableBiomeInfo().applyBiomeModifiers(biome, careful));
      VoxySeedGen.LOGGER.info("Voxy SeedGen applied {} biome modifier(s) to its copy of the biomes{}", modifiers.size(), failed.isEmpty() ? "" : ", what these change is missing from the far terrain: " + failed);
   }

   /** a modifier that needs a running server must not take the others with it */
   private static net.minecraftforge.common.world.BiomeModifier careful(RegistryAccess access, net.minecraftforge.common.world.BiomeModifier modifier, Set<String> failed) {
      return new net.minecraftforge.common.world.BiomeModifier() {
         @Override
         public void modify(Holder<net.minecraft.world.level.biome.Biome> biome, Phase phase, net.minecraftforge.common.world.ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            try {
               if (DynamicTreesData.addsTrees(modifier)) DynamicTreesData.addTrees(access, phase, builder);
               else modifier.modify(biome, phase, builder);
            } catch (LinkageError | RuntimeException e) {
               if (failed.add(modifier.getClass().getName())) VoxySeedGen.LOGGER.warn("Voxy SeedGen could not apply a biome modifier", e);
            }
         }

         @Override
         public com.mojang.serialization.Codec<? extends net.minecraftforge.common.world.BiomeModifier> codec() {
            return modifier.codec();
         }
      };
   }

   private static List<RegistryDataLoader.RegistryData<?>> landShaping(List<RegistryDataLoader.RegistryData<?>> all) {
      List<RegistryDataLoader.RegistryData<?>> kept = new ArrayList();
      List<String> dropped = new ArrayList();

      for(RegistryDataLoader.RegistryData<?> data : all) {
         ResourceLocation id = data.key().location();
         if (!id.getPath().startsWith("worldgen/") && !NEEDED.contains(id.getPath()) && "minecraft".equals(id.getNamespace())) {
            dropped.add(id.toString());
         } else {
            kept.add(data);
         }
      }

      VoxySeedGen.LOGGER.info("Voxy SeedGen is reading the {} of this game's {} dynamic registries that shape land; the other {} are left alone: {}", new Object[]{kept.size(), all.size(), dropped.size(), dropped.isEmpty() ? "none" : String.join(", ", dropped)});
      return kept;
   }

   private static RegistryAccess.Frozen attempt(boolean withMods, boolean wholeSet) {
      long startedAt = System.nanoTime();

      try {
         // in the order a server puts them, where the last one wins: the game, the mods, what mods make up while the game runs, data packs, KubeJS
         PackRepository packs = new PackRepository(new RepositorySource[]{new ServerPacksSource()});
         if (withMods) addPackFinders(packs);
         packs.reload();
         packs.setSelected(List.of("vanilla"));
         List<PackResources> opened = new ArrayList(packs.openAllSelected());
         int modPacks = withMods ? addModData(opened) : 0;
         List<String> generated = withMods ? addGeneratedData(packs, opened) : List.of();
         List<String> names = new ArrayList();
         int dataPacks = addLooseData(opened, names) + (withMods ? addKubeJsData(opened, names) : 0);
         packNames = List.copyOf(names);
         CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, opened);

         RegistryAccess.Frozen var19;
         try {
            RegistryAccess.Frozen builtIn = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            RegistryAccess.Frozen worldgen = RegistryDataLoader.load(resources, builtIn, wholeSet ? dynamicRegistries(withMods) : landShaping(dynamicRegistries(withMods)));
            worldgen.registries().forEach((entry) -> bindTags(entry, resources));
            DynamicTreesData.read(worldgen);
            applyBiomeModifiers(worldgen);
            SeedServerStart.apply(worldgen, resources);
            int defined = 0;

            try {
               List<Registry<?>> known = new ArrayList();
               builtIn.registries().forEach((entry) -> known.add(entry.value()));
               worldgen.registries().forEach((entry) -> known.add(entry.value()));
               RegistryAccess.Frozen dimensions = RegistryDataLoader.load(resources, (new RegistryAccess.ImmutableRegistryAccess(known)).freeze(), RegistryDataLoader.DIMENSION_REGISTRIES);
               stems = dimensions.registryOrThrow(Registries.LEVEL_STEM);
               defined = stems.size();
            } catch (LinkageError | Exception var16) {
               VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read this game's dimension definitions, so biomes are placed the way the world type places them: {}", var16.toString());
            }

            VoxySeedGen.LOGGER.info("Voxy SeedGen read this game's worldgen data in {} ms: {} biomes, {} world types, {} dimension(s) defined, tags bound, {} mod pack(s), made by mods while the game runs: {}, {} data pack(s): {}", new Object[]{(System.nanoTime() - startedAt) / 1000000L, worldgen.registryOrThrow(Registries.BIOME).size(), worldgen.registryOrThrow(Registries.NOISE_SETTINGS).size(), defined, modPacks, generated, dataPacks, names});
            var19 = worldgen;
         } catch (Throwable var17) {
            try {
               resources.close();
            } catch (Throwable var15) {
               var17.addSuppressed(var15);
            }

            throw var17;
         }

         // kept open: structure templates (data/<mod>/structures/*.nbt) and the structure pools are read from it while far terrain is built
         kept = resources;
         return var19;
      } catch (LinkageError | Exception var18) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read this game's worldgen data {} the mods' own: {}", new Object[]{withMods ? "including" : "even without", var18.toString(), var18});
         return null;
      }
   }

   private static List<RegistryDataLoader.RegistryData<?>> dynamicRegistries(boolean withMods) {
      return !withMods ? RegistryDataLoader.WORLDGEN_REGISTRIES : Services.platform().dynamicRegistries();
   }

   private static int addModData(List<PackResources> opened) {
      int added = 0;

      for(Platform.Mod mod : Services.platform().mods()) {
         for(Path root : mod.roots()) {
            try {
               if (Files.exists(root.resolve("data"), new LinkOption[0])) {
                  opened.add(new PathPackResources("voxyseedgen/" + mod.id(), root, false));
                  ++added;
               }
            } catch (LinkageError | RuntimeException var7) {
            }
         }
      }

      return added;
   }

   /** the packs mods register in code, as {@link ServerPacksSource#createPackRepository} asks for them (Supplementaries, Immersive Weathering, Create, GregTech... make theirs up while the game runs) */
   private static void addPackFinders(PackRepository packs) {
      try {
         ModLoader.get().postEvent(new AddPackFindersEvent(PackType.SERVER_DATA, packs::addPackFinder));
      } catch (LinkageError | RuntimeException e) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not ask the mods for the data packs they make while the game runs", e);
      }
   }

   /** opens the packs a new world switches on by itself */
   private static List<String> addGeneratedData(PackRepository packs, List<PackResources> opened) {
      List<String> names = new ArrayList();

      for(Pack pack : packs.getAvailablePacks()) {
         if (!pack.getId().equals("vanilla") && pack.getPackSource().shouldAddAutomatically() && pack.getRequestedFeatures().isSubsetOf(FeatureFlags.DEFAULT_FLAGS)) {
            try {
               opened.add(pack.open());
               names.add(pack.getId());
            } catch (LinkageError | RuntimeException e) {
               VoxySeedGen.LOGGER.warn("Voxy SeedGen could not open the data pack {}: {}", pack.getId(), e.toString());
            }
         }
      }

      return names;
   }

   /** KubeJS puts its own data folder and the zip files in it over every other data pack */
   private static int addKubeJsData(List<PackResources> opened, List<String> names) {
      Path data = Services.platform().gameDir().resolve("kubejs").resolve("data");
      if (!ModList.get().isLoaded("kubejs") || !Files.isDirectory(data)) {
         return 0;
      }

      opened.add(new PathPackResources("kubejs/data", data.getParent(), false));
      names.add("kubejs/data");
      int added = 1;

      try (Stream<Path> entries = Files.list(data)) {
         for(Path zip : entries.filter((entry) -> entry.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")).sorted().toList()) {
            PackResources pack = openPack(zip);
            if (pack != null) {
               opened.add(pack);
               names.add("kubejs/data/" + zip.getFileName());
               ++added;
            }
         }
      } catch (IOException e) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read {}: {}", data, e.toString());
      }

      return added;
   }

   private static int addLooseData(List<PackResources> opened, List<String> names) {
      Path folder = Services.platform().gameDir().resolve("voxyseedgen-datapacks");
      int added = 0;

      try {
         Files.createDirectories(folder);
         Stream<Path> entries = Files.list(folder);

         try {
            for(Path entry : entries.toList()) {
               PackResources pack = openPack(entry);
               if (pack != null) {
                  opened.add(pack);
                  names.add(String.valueOf(entry.getFileName()));
                  ++added;
               }
            }
         } catch (Throwable var9) {
            if (entries != null) {
               try {
                  entries.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (entries != null) {
            entries.close();
         }
      } catch (IOException var10) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read {}: {}", folder, var10.toString());
      }

      return added;
   }

   private static PackResources openPack(Path entry) {
      try {
         String name = String.valueOf(entry.getFileName());
         if (Files.isDirectory(entry, new LinkOption[0])) {
            Path root = dataRoot(entry);
            if (root == null) {
               VoxySeedGen.LOGGER.warn("Voxy SeedGen: {} has no data folder in it, so it is not a data pack", name);
               return null;
            } else {
               return new PathPackResources(name, root, false);
            }
         } else if (!name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return null;
         } else {
            FileSystem zip = FileSystems.newFileSystem(entry);
            Path root = dataRoot(zip.getPath("/"));
            if (root == null) {
               VoxySeedGen.LOGGER.warn("Voxy SeedGen: {} has no data folder in it, so it is not a data pack", name);
               return null;
            } else {
               return new PathPackResources(name, root, false);
            }
         }
      } catch (LinkageError | Exception var4) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not open the data pack {}: {}", entry, var4.toString());
         return null;
      }
   }

   private static Path dataRoot(Path root) {
      try {
         if (Files.exists(root.resolve("data"), new LinkOption[0])) {
            return root;
         } else {
            Stream<Path> inside = Files.list(root);

            Path var4;
            label59: {
               try {
                  for(Path child : inside.toList()) {
                     if (Files.isDirectory(child, new LinkOption[0]) && Files.exists(child.resolve("data"), new LinkOption[0])) {
                        var4 = child;
                        break label59;
                     }
                  }
               } catch (Throwable var6) {
                  if (inside != null) {
                     try {
                        inside.close();
                     } catch (Throwable var5) {
                        var6.addSuppressed(var5);
                     }
                  }

                  throw var6;
               }

               if (inside != null) {
                  inside.close();
               }

               return null;
            }

            if (inside != null) {
               inside.close();
            }

            return var4;
         }
      } catch (IOException var7) {
         return null;
      }
   }

   static String nameOf(Path root) {
      Path name = root.getFileName();
      if (name != null) {
         return name.toString();
      } else {
         String whole = root.getFileSystem().toString();
         int slash = Math.max(whole.lastIndexOf(47), whole.lastIndexOf(File.separatorChar));
         return slash >= 0 && slash < whole.length() - 1 ? whole.substring(slash + 1) : whole;
      }
   }

   private static <T> void bindTags(RegistryAccess.RegistryEntry<T> entry, ResourceManager resources) {
      Registry<T> registry = entry.value();
      ResourceKey<? extends Registry<T>> key = registry.key();
      TagLoader<Holder<T>> loader = new TagLoader((id) -> registry.getHolder(ResourceKey.create(key, (ResourceLocation)id)), TagManager.getTagDir(key));
      Map<TagKey<T>, List<Holder<T>>> bound = new HashMap();
      loader.loadAndBuild(resources).forEach((id, holders) -> bound.put(TagKey.create(key, id), List.copyOf(holders)));
      registry.bindTags(bound);
   }
}
