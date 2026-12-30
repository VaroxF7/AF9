package com.tterrag.registrate.providers;

import com.tterrag.registrate.AbstractRegistrate;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.registries.RegistryPatchGenerator;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;

import java.util.Set;
import java.util.concurrent.CompletableFuture;

public class RegistrateDatapackProvider extends DatapackBuiltinEntriesProvider implements RegistrateLookupFillerProvider {

	public RegistrateDatapackProvider(AbstractRegistrate<?> parent, PackOutput output, CompletableFuture<HolderLookup.Provider> provider) {
		super(output, "Registries", DataPackRegistriesHooks.getWorldRegistriesWithDimensions().toList(),
				RegistryPatchGenerator.createWorldLookup(provider, parent.getDataGenInitializer().getDatapackRegistryProviders()),
				Set.of(parent.getModid()));
	}

	@Override
	public CompletableFuture<HolderLookup.Provider> getFilledProvider() {
		return getRegistryProvider();
	}

}
