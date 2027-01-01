package com.tterrag.registrate.providers.generators;

import com.tterrag.registrate.AbstractRegistrate;
import com.tterrag.registrate.providers.RegistrateDatapackProvider;
import com.tterrag.registrate.providers.RegistrateProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.neoforged.neoforge.common.data.DatapackBuiltinEntriesProvider;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.CompletableFuture;

public class RegistrateRecipeRunner implements RegistrateProvider {

	final AbstractRegistrate<?> owner;
	final CompletableFuture<HolderLookup.Provider> registries;

	@Nullable
	RegistrateRecipeProvider provider;

	private final DatapackBuiltinEntriesProvider delegate;

	public RegistrateRecipeRunner(AbstractRegistrate<?> owner, PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
		this.owner = owner;
		this.registries = registries;
		RegistrySetBuilder builder = new RegistrySetBuilder();
		builder.add(RecipeProvider.asBootstrap((recipeOutput, advancementOutput) ->
				new RegistrateRecipeProvider(this, recipeOutput, advancementOutput)));
		this.delegate = DatapackBuiltinEntriesProvider.forReloadableLayer(
				output, "Recipes", RegistrateDatapackProvider.withoutReloadable(registries), registries, builder, Set.of(owner.getModid()));
	}

	@Override
	public CompletableFuture<?> run(CachedOutput cache) {
		return delegate.run(cache);
	}

	@Override
	public String getName() {
		return "Recipes";
	}

	public RegistrateRecipeProvider getRecipeProvider() {
		if (provider == null) throw new IllegalStateException("Recipe Provider is not available now");
		return provider;
	}

}
