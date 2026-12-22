package me.cortex.voxy.seedgen.platform;

import net.minecraft.resources.RegistryDataLoader;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.DataPackRegistriesHooks;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Forge 1.20.1 implementation of what SeedGen asks of its platform (client side, no networking). */
public final class Services {
    private Services() {}

    private static final Platform PLATFORM = new Platform() {
        public Path configDir() { return FMLPaths.CONFIGDIR.get(); }
        public Path gameDir() { return FMLPaths.GAMEDIR.get(); }

        public List<Mod> mods() {
            List<Mod> mods = new ArrayList<>();
            for (IModInfo mod : ModList.get().getMods()) {
                String id = mod.getModId();
                List<Path> roots = List.of();
                // Forge's own data counts too: its biome tags (forge:is_desert...) decide what other mods add and remove
                if (!"minecraft".equals(id)) roots = rootsOf(mod);
                mods.add(new Mod(id, mod.getDisplayName(), roots));
            }
            return mods;
        }

        private List<Path> rootsOf(IModInfo mod) {
            try {
                IModFileInfo info = mod.getOwningFile();
                if (info != null && info.getFile() != null) {
                    Path root = info.getFile().getSecureJar().getRootPath();
                    return root == null ? List.of() : List.of(root);
                }
                return List.of();
            } catch (LinkageError | RuntimeException e) {
                return List.of();
            }
        }

        public String modVersion(String id) {
            return ModList.get().getModContainerById(id).map(mod -> mod.getModInfo().getVersion().toString()).orElse(null);
        }

        public List<RegistryDataLoader.RegistryData<?>> dynamicRegistries() {
            try {
                return List.copyOf(DataPackRegistriesHooks.getDataPackRegistries());
            } catch (LinkageError | RuntimeException e) {
                return RegistryDataLoader.WORLDGEN_REGISTRIES;
            }
        }
    };

    public static Platform platform() { return PLATFORM; }
}
