package me.cortex.voxy.seedgen.platform;

import net.minecraft.resources.RegistryDataLoader;

import java.nio.file.Path;
import java.util.List;

public interface Platform {
    Path configDir();
    Path gameDir();
    List<Mod> mods();
    String modVersion(String id);
    List<RegistryDataLoader.RegistryData<?>> dynamicRegistries();

    record Mod(String id, String name, List<Path> roots) {}
}
