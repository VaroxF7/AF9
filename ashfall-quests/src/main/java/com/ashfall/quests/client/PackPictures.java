package com.ashfall.quests.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.AddPackFindersEvent;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Packs keep the pictures of their quest book in the folders of KubeJS or PackMenu. Where that mod is missing, its
 * folder is read from here, so that the pictures are still there. Only pictures are taken, and never ones that
 * would replace those of the game.
 */
final class PackPictures {

    private static final Map<String, String> FOLDERS = Map.of("kubejs", "kubejs", "packmenu", "packmenu/resources");

    private PackPictures() {
    }

    static void onAddPackFinders(AddPackFindersEvent event) {
        Path game = FMLPaths.GAMEDIR.get();
        if (event.getPackType() != PackType.CLIENT_RESOURCES
                || !Files.isDirectory(game.resolve("config/ftbquests/quests"))) {
            return;
        }
        FOLDERS.forEach((mod, folder) -> {
            Path root = game.resolve(folder);
            if (ModList.get().isLoaded(mod) || !Files.isDirectory(root.resolve("assets"))) {
                return;
            }
            Component name = Component.translatable("gui.ashfall_quests.pictures", folder);
            PackLocationInfo location = new PackLocationInfo(
                    "ashfall_quests/" + mod, name, PackSource.BUILT_IN, Optional.empty());
            Pack.Metadata metadata = new Pack.Metadata(
                    name, PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of(), true);
            event.addRepositorySource(packs -> packs.accept(new Pack(location, new Supplier(root), metadata,
                    new PackSelectionConfig(true, Pack.Position.BOTTOM, false))));
        });
    }

    private record Supplier(Path root) implements Pack.ResourcesSupplier {
        @Override
        public PackMetadataResources openMetadata(PackLocationInfo location) {
            return new Pictures(location, root);
        }

        @Override
        public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata metadata) {
            return Stream.of(new Pictures(location, root));
        }
    }

    private static final class Pictures extends PathPackResources {

        Pictures(PackLocationInfo location, Path root) {
            super(location, root);
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
            return id.getPath().startsWith("textures/") ? super.getResource(type, id) : null;
        }

        @Override
        public void listResources(PackType type, String namespace, String directory, ResourceOutput output) {
            if (directory.startsWith("textures")) {
                super.listResources(type, namespace, directory, output);
            }
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            return super.getNamespaces(type).stream().filter(name -> !name.equals("minecraft"))
                    .collect(Collectors.toSet());
        }
    }
}
