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
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagManager;
import net.minecraft.world.level.dimension.LevelStem;

public final class ClientWorldgen {
   private static final String PACK_FOLDER = "voxyseedgen-datapacks";
   private static volatile Registry<LevelStem> stems;
   private static volatile RegistryAccess.Frozen loaded;
   private static volatile boolean tried;
   private static volatile String loadedKey = "";
   private static volatile boolean fellBack;
   private static volatile List<String> packNames = List.of();
   private static final boolean LAND_ONLY = Boolean.getBoolean("voxyseedgen.landOnly");
   private static final Set<String> NEEDED = Set.of("dimension_type", "world_clock", "timeline", "dimension");

   private ClientWorldgen() {
   }

   public static RegistryAccess.Frozen get() {
      //the datapacks differ per world: load again when the world changed
      String key = me.cortex.voxy.seedgen.SeedSource.worldKey();
      if (!key.equals(loadedKey)) {
         synchronized(ClientWorldgen.class) {
            if (!key.equals(loadedKey)) {
               loadedKey = key;
               loaded = null;
               stems = null;
               tried = false;
               fellBack = false;
            }
         }
      }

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
         PackRepository packs;
         int modPacks = 0;
         List<PackResources> opened;
         if (withMods) {
            //the same pack repository a server builds: vanilla, the world's own datapacks folder, and every pack that mods add through AddPackFindersEvent
            //(Tectonic's generated pack, the mods' data, ...), selected like the world selected them (level.dat), so the registries match the real world's
            Path datapackDir = me.cortex.voxy.seedgen.SeedSource.worldDatapackDir();
            if (datapackDir == null) {
               datapackDir = Services.platform().gameDir().resolve(PACK_FOLDER + "-world");
               Files.createDirectories(datapackDir);
            }
            packs = ServerPacksSource.createPackRepository(datapackDir);
            packs.reload();
            List<String> enabled = me.cortex.voxy.seedgen.SeedSource.enabledDataPacks();
            if (enabled == null) {
               packs.setSelected(packs.getAvailableIds());
            } else {
               List<String> known = new ArrayList();
               for (String id : enabled) {
                  if (packs.getAvailableIds().contains(id)) known.add(id);
               }
               packs.setSelected(known);
            }
            opened = new ArrayList(packs.openAllSelected());
            boolean haveModPacks = packs.getSelectedIds().stream().anyMatch((id) -> id.startsWith("mod:"));
            VoxySeedGen.LOGGER.info("Voxy SeedGen selected data packs like the world does: {}", packs.getSelectedIds());
            if (!haveModPacks) {
               modPacks = addModData(opened);
            }
         } else {
            packs = new PackRepository(new RepositorySource[]{new ServerPacksSource()});
            packs.reload();
            packs.setSelected(packs.getAvailableIds());
            opened = new ArrayList(packs.openAllSelected());
         }
         List<String> names = new ArrayList();
         int dataPacks = addLooseData(opened, names);
         packNames = List.copyOf(names);
         CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, opened);

         RegistryAccess.Frozen var19;
         try {
            RegistryAccess.Frozen builtIn = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            RegistryAccess.Frozen worldgen = RegistryDataLoader.load(resources, builtIn, wholeSet ? dynamicRegistries(withMods) : landShaping(dynamicRegistries(withMods)));
            worldgen.registries().forEach((entry) -> bindTags(entry, resources));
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

            VoxySeedGen.LOGGER.info("Voxy SeedGen read this game's worldgen data in {} ms: {} biomes, {} world types, {} dimension(s) defined, tags bound, {} mod pack(s), {} data pack(s)", new Object[]{(System.nanoTime() - startedAt) / 1000000L, worldgen.registryOrThrow(Registries.BIOME).size(), worldgen.registryOrThrow(Registries.NOISE_SETTINGS).size(), defined, modPacks, dataPacks});
            var19 = worldgen;
         } catch (Throwable var17) {
            try {
               resources.close();
            } catch (Throwable var15) {
               var17.addSuppressed(var15);
            }

            throw var17;
         }

         resources.close();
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
