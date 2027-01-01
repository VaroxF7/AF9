package com.tterrag.registrate.providers;

import com.tterrag.registrate.AbstractRegistrate;
import com.tterrag.registrate.client.ItemModelHandlers;
import com.tterrag.registrate.providers.json.ExistingFileHelper;
import com.tterrag.registrate.providers.json.ItemDefinitions;
import com.tterrag.registrate.providers.json.ItemModelBuilder;
import com.tterrag.registrate.providers.json.ItemModelProvider;
import com.tterrag.registrate.providers.json.ModelFile;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Writes item models as JSON, along with the item definition of every item that has a model of its own name. */
public class RegistrateItemModelProvider extends ItemModelProvider implements RegistrateProvider {

    private final AbstractRegistrate<?> parent;

    public RegistrateItemModelProvider(AbstractRegistrate<?> parent, PackOutput output, ExistingFileHelper fileHelper) {
        super(output, parent.getModid(), fileHelper);
        this.parent = parent;
    }

    @Override
    protected void registerModels() {
        parent.genData(ProviderType.ITEM_MODEL_JSON, this);
    }

    @Override
    protected CompletableFuture<?> generateAll(CachedOutput cache) {
        List<CompletableFuture<?>> futures = new ArrayList<>();
        futures.add(super.generateAll(cache));
        PackOutput.PathProvider paths = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "items");
        for (ItemModelBuilder model : generatedModels.values()) {
            Identifier location = model.getLocation();
            if (!location.getPath().startsWith("item/")) continue;
            Identifier id = location.withPath(p -> p.substring("item/".length()));
            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item -> futures.add(DataProvider.saveStable(cache,
                    ItemDefinitions.of(ItemModelHandlers.getModelType(item), model, ItemModelHandlers.hasColor(item)), paths.json(id))));
        }
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    @Override
    public String getName() {
        return "Item models (JSON)";
    }

    public String modid(NonNullSupplier<? extends ItemLike> item) {
        return id(item).getNamespace();
    }

    public String name(NonNullSupplier<? extends ItemLike> item) {
        return id(item).getPath();
    }

    private static Identifier id(NonNullSupplier<? extends ItemLike> item) {
        Item value = item.get().asItem();
        return BuiltInRegistries.ITEM.getKey(value);
    }

    public Identifier itemTexture(NonNullSupplier<? extends ItemLike> item) {
        return modLoc("item/" + name(item));
    }

    public ItemModelBuilder blockItem(NonNullSupplier<? extends ItemLike> block) {
        return blockItem(block, "");
    }

    public ItemModelBuilder blockItem(NonNullSupplier<? extends ItemLike> block, String suffix) {
        return withExistingParent(name(block), Identifier.fromNamespaceAndPath(modid(block), "block/" + name(block) + suffix));
    }

    public ItemModelBuilder blockWithInventoryModel(NonNullSupplier<? extends ItemLike> block) {
        return withExistingParent(name(block), Identifier.fromNamespaceAndPath(modid(block), "block/" + name(block) + "_inventory"));
    }

    public ItemModelBuilder blockSprite(NonNullSupplier<? extends ItemLike> block) {
        return blockSprite(block, modLoc("block/" + name(block)));
    }

    public ItemModelBuilder blockSprite(NonNullSupplier<? extends ItemLike> block, Identifier texture) {
        return generated(block, texture);
    }

    public ItemModelBuilder generated(NonNullSupplier<? extends ItemLike> item) {
        return generated(item, itemTexture(item));
    }

    public ItemModelBuilder generated(NonNullSupplier<? extends ItemLike> item, Identifier... layers) {
        ItemModelBuilder ret = getBuilder(name(item)).parent(new ModelFile.UncheckedModelFile("item/generated"));
        for (int i = 0; i < layers.length; i++) {
            ret = ret.texture("layer" + i, layers[i]);
        }
        return ret;
    }

    public ItemModelBuilder handheld(NonNullSupplier<? extends ItemLike> item) {
        return handheld(item, itemTexture(item));
    }

    public ItemModelBuilder handheld(NonNullSupplier<? extends ItemLike> item, Identifier texture) {
        return withExistingParent(name(item), "item/handheld").texture("layer0", texture);
    }
}
