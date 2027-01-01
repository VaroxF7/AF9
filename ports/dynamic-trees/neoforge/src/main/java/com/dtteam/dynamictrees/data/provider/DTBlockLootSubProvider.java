package com.dtteam.dynamictrees.data.provider;

import com.dtteam.dynamictrees.block.branch.BranchBlock;
import com.dtteam.dynamictrees.block.fruit.Fruit;
import com.dtteam.dynamictrees.block.leaves.LeavesProperties;
import com.dtteam.dynamictrees.block.pod.Pod;
import com.dtteam.dynamictrees.event.DataGenerationStreamEvent;
import com.dtteam.dynamictrees.loot.DTLootParameterSets;
import com.dtteam.dynamictrees.tree.species.Species;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.fml.ModLoader;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class DTBlockLootSubProvider extends BlockLootSubProvider {
    protected final HolderLookup.Provider registries;
    private final String modId;
    private final ContextKeySet parameterSet;
    private final Map<ResourceKey<LootTable>, LootTable.Builder> map = new HashMap<>();

    protected DTBlockLootSubProvider(LootTableSubProvider.Context context, HolderLookup.Provider registries, String modId, ContextKeySet parameterSet) {
        super(Set.of(), FeatureFlagSet.of(), context);
        this.registries = registries;

        this.modId = modId;
        this.parameterSet = parameterSet;
    }

    @Override
    protected void generate() {
        Species.REGISTRY.dataGenerationStream(modId).forEach(this::addVoluntaryTable);

        BuiltInRegistries.BLOCK.stream()
                .filter(block -> block instanceof BranchBlock)
                .map(block -> (BranchBlock) block)
                .filter(block -> BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(modId))
                .forEach(this::addBranchTable);

        LeavesProperties.REGISTRY.dataGenerationStream(modId).forEach(leavesProperties -> {
            addLeavesBlockTable(leavesProperties);
            addLeavesTable(leavesProperties);
        });

        Fruit.REGISTRY.dataGenerationStream(modId).forEach(this::addFruitBlockTable);
        Pod.REGISTRY.dataGenerationStream(modId).forEach(this::addPodBlockTable);

        ModLoader.postEvent(new DataGenerationStreamEvent(this, modId, map, registries));
        // the provider writes one parameter set on every table of an entry, so each entry only passes on its own tables
        this.map.forEach((key, builder) -> {
            if (parameterSetOf(builder) == this.parameterSet) this.output.accept(key, builder);
        });
    }

    private static ContextKeySet parameterSetOf(LootTable.Builder builder) {
        ContextKeySet set = builder.build().getParamSet();
        return DTLootParameterSets.getRegisteredSets().containsValue(set) ? set : LootContextParamSets.BLOCK;
    }

    private void addVoluntaryTable(Species species) {
        if (species.shouldGenerateVoluntaryDrops()) {
            final Identifier leavesTablePath = species.getVoluntaryDropsPath();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, leavesTablePath), species.createVoluntaryDrops(registries));

        }
    }

    private void addBranchTable(BranchBlock branchBlock) {
        if (branchBlock.shouldGenerateBranchDrops()) {
            final Identifier branchTablePath = branchBlock.getLootTableName();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, branchTablePath), branchBlock.createBranchDrops(registries));

        }
    }

    private void addLeavesBlockTable(LeavesProperties leavesProperties) {
        if (leavesProperties.shouldGenerateBlockDrops()) {
            final Identifier leavesBlockTablePath = leavesProperties.getBlockLootTableName();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, leavesBlockTablePath), leavesProperties.createBlockDrops(registries));

        }
    }

    private void addLeavesTable(LeavesProperties leavesProperties) {
        if (leavesProperties.shouldGenerateDrops()) {
            final Identifier leavesTablePath = leavesProperties.getLootTableName();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, leavesTablePath), leavesProperties.createDrops(registries));

        }
    }

    private void addFruitBlockTable(Fruit fruit) {
        if (fruit.shouldGenerateBlockDrops()) {
            final Identifier fruitBlockTablePath = fruit.getBlockDropsPath();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, fruitBlockTablePath), fruit.createBlockDrops(registries));

        }
    }

    private void addPodBlockTable(Pod pod) {
        if (pod.shouldGenerateBlockDrops()) {
            final Identifier fruitBlockTablePath = pod.getBlockDropsPath();
                this.map.put(ResourceKey.create(Registries.LOOT_TABLE, fruitBlockTablePath), pod.createBlockDrops(registries));

        }
    }

}