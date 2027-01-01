package com.tterrag.registrate.providers;

import com.tterrag.registrate.AbstractRegistrate;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.registries.RegistryPatchGenerator;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;

import java.util.Set;
import java.util.stream.Stream;
import java.util.concurrent.CompletableFuture;

/** Writes the datapack registry entries that were added with {@link DataProviderInitializer}. */
public class RegistrateDatapackProvider extends DatapackBuiltinEntriesProvider implements RegistrateLookupFillerProvider {

	private final CompletableFuture<HolderLookup.Provider> filled;

	public RegistrateDatapackProvider(AbstractRegistrate<?> parent, PackOutput output, CompletableFuture<HolderLookup.Provider> provider) {
		super(output, "Registries", DataPackRegistriesHooks.getWorldRegistriesWithDimensions().toList(),
				RegistryPatchGenerator.createWorldLookup(withoutReloadable(provider), parent.getDataGenInitializer().getDatapackRegistryProviders()),
				Set.of(parent.getModid()));
		// The entries can only be put into the world's registries. Loot tables and the like stay as they are.
		this.filled = getRegistryProvider().thenCombine(provider, (world, all) -> HolderLookup.Provider.create(Stream.concat(
				world.listRegistries(),
				all.listRegistries().filter(registry -> DataPackRegistriesHooks.isReloadableRegistry(registry.key())))));
	}

	/** The registries that are loaded together with a world, so without loot tables and the like. */
	public static CompletableFuture<HolderLookup.Provider> withoutReloadable(CompletableFuture<HolderLookup.Provider> provider) {
		return provider.thenApply(all -> HolderLookup.Provider.create(
				all.listRegistries().filter(registry -> !DataPackRegistriesHooks.isReloadableRegistry(registry.key()))));
	}

	@Override
	public CompletableFuture<HolderLookup.Provider> getFilledProvider() {
		return filled;
	}

}
