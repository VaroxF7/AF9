package com.tterrag.registrate.providers.json;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.io.FileNotFoundException;
import java.util.List;
import java.util.function.Function;

/**
 * Tells data providers whether a file they reference exists, either in the loaded packs or because another provider is
 * about to generate it. Backed by the resource managers of the data generation event.
 */
public class ExistingFileHelper {

    public interface IResourceType {

        PackType getPackType();

        String getSuffix();

        String getPrefix();
    }

    public record ResourceType(PackType getPackType, String getSuffix, String getPrefix) implements IResourceType {}

    private final Function<PackType, @Nullable ResourceManager> managers;
    private final boolean enable;
    private final Multimap<PackType, Identifier> generated = HashMultimap.create();

    public ExistingFileHelper(Function<PackType, @Nullable ResourceManager> managers, boolean enable) {
        this.managers = managers;
        this.enable = enable;
    }

    protected Identifier getLocation(Identifier base, String suffix, String prefix) {
        return base.withPath(path -> prefix + "/" + path + suffix);
    }

    protected ResourceManager getManager(PackType packType) {
        ResourceManager manager = managers.apply(packType);
        if (manager == null) throw new IllegalStateException("No resources available for " + packType);
        return manager;
    }

    public boolean isEnabled() {
        return enable;
    }

    public boolean exists(Identifier loc, PackType packType) {
        return !enable || generated.get(packType).contains(loc) || getManager(packType).getResource(loc).isPresent();
    }

    public boolean exists(Identifier loc, IResourceType type) {
        return exists(getLocation(loc, type.getSuffix(), type.getPrefix()), type.getPackType());
    }

    public boolean exists(Identifier loc, PackType packType, String pathSuffix, String pathPrefix) {
        return exists(getLocation(loc, pathSuffix, pathPrefix), packType);
    }

    public void trackGenerated(Identifier loc, IResourceType type) {
        trackGenerated(loc, type.getPackType(), type.getSuffix(), type.getPrefix());
    }

    public void trackGenerated(Identifier loc, PackType packType, String pathSuffix, String pathPrefix) {
        generated.put(packType, getLocation(loc, pathSuffix, pathPrefix));
    }

    public Resource getResource(Identifier loc, PackType packType, String pathSuffix, String pathPrefix) throws FileNotFoundException {
        return getResource(getLocation(loc, pathSuffix, pathPrefix), packType);
    }

    public Resource getResource(Identifier loc, PackType packType) throws FileNotFoundException {
        return getManager(packType).getResourceOrThrow(loc);
    }

    public List<Resource> getResourceStack(Identifier loc, PackType packType) {
        return getManager(packType).getResourceStack(loc);
    }
}
