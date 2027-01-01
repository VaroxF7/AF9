package com.gregtechceu.gtceu.data.dynamic;

import com.gregtechceu.gtceu.api.GTValues;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Holder;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialStack;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.core.mixins.BlockBehaviourAccessor;
import com.gregtechceu.gtceu.data.pack.GTDynamicDataPack;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.packs.VanillaBlockLoot;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.IntLimit;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyExplosionDecay;
import net.minecraft.world.level.storage.loot.functions.LimitCount;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.tterrag.registrate.util.entry.BlockEntry;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;
import java.util.function.BiFunction;

@ApiStatus.Internal
public final class DynamicLootHandler {

    /** Lets vanilla's loot helpers look things up. We only build tables with them, so nothing is registered. */
    private record RegistryContext(HolderLookup.Provider registries) implements LootTableSubProvider.Context {

        @Override
        public Holder.Reference<LootTable> accept(ResourceKey<LootTable> key, LootTable.Builder value) {
            throw new UnsupportedOperationException("Loot tables are not registered through this context");
        }

        @Override
        public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
            return registries.lookupOrThrow(key);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
            return ((HolderLookup.RegistryLookup<S>) registries.lookupOrThrow(key)).listElements();
        }
    }

    private DynamicLootHandler() {}

    public static void generateDynamicLoot(HolderLookup.Provider registries) {
        long startTime = System.currentTimeMillis();
        DynamicLootHandler.generateDynamicLoot0(UnloadedRegistryLookup.complete(registries));
        GTCEu.LOGGER.info("GregTech dynamic loot table generation took {}ms", System.currentTimeMillis() - startTime);
    }

    private static void generateDynamicLoot0(final HolderLookup.Provider registries) {
        final VanillaBlockLoot helpers = new VanillaBlockLoot(new RegistryContext(registries));
        final DynamicOps<JsonElement> serializationContext = registries.createSerializationContext(JsonOps.INSTANCE);

        GTMaterialBlocks.MATERIAL_BLOCKS.rowMap().forEach((prefix, map) -> {
            if (TagPrefix.ORES.containsKey(prefix)) {
                final TagPrefix.OreType oreType = TagPrefix.ORES.get(prefix);
                map.forEach((material, block) -> {
                    generateOreBlockLoot(prefix, material, block, oreType, helpers, serializationContext);
                });
            } else {
                addMaterialBlockLootTables(map, helpers, serializationContext);
            }
        });

        // spotless:off
        GTMaterialBlocks.CABLE_BLOCKS.rowMap().values().forEach((map) -> addMaterialBlockLootTables(map, helpers, serializationContext));
        GTMaterialBlocks.FLUID_PIPE_BLOCKS.rowMap().values().forEach((map) -> addMaterialBlockLootTables(map, helpers, serializationContext));
        GTMaterialBlocks.ITEM_PIPE_BLOCKS.rowMap().values().forEach((map) -> addMaterialBlockLootTables(map, helpers, serializationContext));
        addMaterialBlockLootTables(GTMaterialBlocks.SURFACE_ROCK_BLOCKS, serializationContext, (material, block) -> {
            Item tinyDust = ChemicalHelper.getItem(TagPrefix.dustTiny, material);
            if (tinyDust != null && tinyDust != Items.AIR) {
                return helpers.createSilkTouchDispatchTable(block.get(),
                        helpers.applyExplosionDecay(block,
                                LootItem.lootTableItem(tinyDust)
                                        .apply(SetItemCountFunction.setCount(ContextIntProviders.between(3, 5)))
                        )
                );
            } else {
                // fallback if the tiny dust doesn't exist
                return helpers.createSingleItemTable(block.get());
            }
        });
        // spotless:on

        GTRegistries.MACHINES.forEach(machine -> {
            Block block = machine.getBlock();
            Identifier lootTableId = machine.getId().withPrefix("blocks/");
            ((BlockBehaviourAccessor) block).setDrops(Optional.of(ResourceKey.create(Registries.LOOT_TABLE, lootTableId)));

            LootTable lootTable = helpers.createSingleItemTable(block)
                    .setParamSet(LootContextParamSets.BLOCK)
                    .build();
            GTDynamicDataPack.addLootTable(lootTableId, lootTable, serializationContext);
        });
    }

    private static void addMaterialBlockLootTables(Map<Material, ? extends BlockEntry<? extends Block>> map,
                                                   VanillaBlockLoot blockLoot,
                                                   DynamicOps<JsonElement> serializationContext) {
        addMaterialBlockLootTables(map, serializationContext,
                (material, block) -> blockLoot.createSingleItemTable(block.get()));
    }

    private static void addMaterialBlockLootTables(Map<Material, ? extends BlockEntry<? extends Block>> map,
                                                   DynamicOps<JsonElement> serializationContext,
                                                   BiFunction<Material, BlockEntry<?>, LootTable.Builder> lootTableBuilder) {
        map.forEach((material, block) -> {
            Identifier lootTableId = block.getId().withPrefix("blocks/");
            ((BlockBehaviourAccessor) block.get()).setDrops(Optional.of(ResourceKey.create(Registries.LOOT_TABLE, lootTableId)));

            LootTable lootTable = lootTableBuilder.apply(material, block)
                    .setParamSet(LootContextParamSets.BLOCK)
                    .build();
            GTDynamicDataPack.addLootTable(lootTableId, lootTable, serializationContext);
        });
    }

    private static Item getItem(Holder<TagPrefix> prefix, Material material) {
        Item item = ChemicalHelper.getItem(prefix, material);
        return item == null ? Items.AIR : item;
    }

    /** The item {@link ChemicalHelper#getGem(MaterialStack)} would give. */
    private static Item getSecondaryItem(MaterialStack stack) {
        Material material = stack.material();
        if (material.hasProperty(PropertyKey.GEM) && !TagPrefix.gem.isIgnored(material) &&
                stack.amount() == TagPrefix.gem.getMaterialAmount(material)) {
            return getItem(TagPrefix.gem, material);
        }
        long amount = stack.amount();
        if (amount <= 0) return Items.AIR;
        if (amount % GTValues.M == 0 || amount >= GTValues.M * 16) return getItem(TagPrefix.dust, material);
        if ((amount * 4) % GTValues.M == 0 || amount >= GTValues.M * 8) return getItem(TagPrefix.dustSmall, material);
        if (amount * 9 >= GTValues.M) return getItem(TagPrefix.dustTiny, material);
        return Items.AIR;
    }

    private static void generateOreBlockLoot(TagPrefix prefix, Material material, BlockEntry<?> blockEntry,
                                             TagPrefix.OreType oreType,
                                             VanillaBlockLoot helpers, DynamicOps<JsonElement> serializationContext) {
        Identifier lootTableId = blockEntry.getId().withPrefix("blocks/");
        Block block = blockEntry.get();
        ((BlockBehaviourAccessor) block).setDrops(Optional.of(ResourceKey.create(Registries.LOOT_TABLE, lootTableId)));

        // no item stacks here, items don't have their components yet the first time this runs
        Item dropItem = getItem(TagPrefix.rawOre, material);
        if (dropItem == Items.AIR) dropItem = getItem(TagPrefix.gem, material);
        if (dropItem == Items.AIR) dropItem = getItem(TagPrefix.dust, material);

        int oreMultiplier = oreType.isDoubleDrops() ? 2 : 1;

        // spotless:off
        LootTable.Builder builder = helpers.createSilkTouchDispatchTable(block,
                helpers.applyExplosionDecay(block,
                        LootItem.lootTableItem(dropItem)
                                .apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(oreMultiplier)))
                )
        );
        // Optional Fortune is applied by the harvest handler after hammer conversion.
        // spotless:on

        LootPool.Builder pool = LootPool.lootPool();
        boolean isEmpty = true;
        for (MaterialStack secondaryMaterial : prefix.secondaryMaterials()) {
            if (!secondaryMaterial.material().hasProperty(PropertyKey.DUST)) {
                continue;
            }
            Item dust = getSecondaryItem(secondaryMaterial);
            if (dust == Items.AIR) continue;
            pool.add(LootItem.lootTableItem(dust)
                    .when(helpers.doesNotHaveSilkTouch())
                    .apply(SetItemCountFunction.setCount(ContextIntProviders.between(0, 1)))
                    // .apply(ApplyBonusCount.addUniformBonusCount(fortune))
                    .apply(LimitCount.limitCount(IntLimit.range(0, 2)))
                    .apply(ApplyExplosionDecay.explosionDecay()));
            isEmpty = false;
        }
        if (!isEmpty) {
            builder.withPool(pool);
        }

        LootTable lootTable = builder
                .setParamSet(LootContextParamSets.BLOCK)
                .build();
        GTDynamicDataPack.addLootTable(lootTableId, lootTable, serializationContext);
    }
}
