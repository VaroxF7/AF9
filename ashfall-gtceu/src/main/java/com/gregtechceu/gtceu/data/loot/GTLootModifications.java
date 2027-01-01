package com.gregtechceu.gtceu.data.loot;


import net.minecraft.world.level.storage.loot.predicates.AllOfCondition;
import net.minecraft.core.Holder;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.data.GlobalLootModifierProvider;
import net.neoforged.neoforge.common.loot.AddTableLootModifier;
import net.neoforged.neoforge.common.loot.LootTableIdCondition;


import java.util.concurrent.CompletableFuture;

import static com.gregtechceu.gtceu.common.loot.condition.GTConfigValueCondition.*;

public class GTLootModifications extends GlobalLootModifierProvider {

    public GTLootModifications(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void start() {
        addAddTableModifier(BuiltInLootTables.SPAWN_BONUS_CHEST, GTLootTables.SPAWN_BONUS_CHEST_EXTRA);
        addAddTableModifier(BuiltInLootTables.SIMPLE_DUNGEON, GTLootTables.SIMPLE_DUNGEON_EXTRA);
        addAddTableModifier(BuiltInLootTables.DESERT_PYRAMID, GTLootTables.DESERT_PYRAMID_EXTRA);
        addAddTableModifier(BuiltInLootTables.JUNGLE_TEMPLE, GTLootTables.JUNGLE_TEMPLE_EXTRA);
        addAddTableModifier(BuiltInLootTables.JUNGLE_TEMPLE_DISPENSER, GTLootTables.JUNGLE_TEMPLE_DISPENSER_EXTRA);
        addAddTableModifier(BuiltInLootTables.ABANDONED_MINESHAFT, GTLootTables.ABANDONED_MINESHAFT_EXTRA);
        addAddTableModifier(BuiltInLootTables.VILLAGE_WEAPONSMITH, GTLootTables.VILLAGE_WEAPONSMITH_EXTRA);
        addAddTableModifier(BuiltInLootTables.STRONGHOLD_CROSSING, GTLootTables.STRONGHOLD_CROSSING_EXTRA);
        addAddTableModifier(BuiltInLootTables.STRONGHOLD_CORRIDOR, GTLootTables.STRONGHOLD_CORRIDOR_EXTRA);
    }

    protected void addAddTableModifier(ResourceKey<LootTable> targetLootTableId,
                                       ResourceKey<LootTable> addedLootTableId) {
        LootItemCondition condition = AllOfCondition.allOf(addLootConfigEnabled(),
                LootTableIdCondition.builder(targetLootTableId.identifier())).build();
        add(addedLootTableId.identifier().getPath(),
                new AddTableLootModifier(Optional.of(Holder.direct(condition)), 0, addedLootTableId));
    }
}
