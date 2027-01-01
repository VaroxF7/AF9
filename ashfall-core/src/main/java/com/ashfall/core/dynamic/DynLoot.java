package com.ashfall.core.dynamic;

import com.ashfall.core.AshfallCore;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Optional;
import java.util.Set;

/**
 * Dungeon blueprints (docs/dynamic-recipes.md section 5.1): a global loot modifier adds a randomly rolled blueprint (kind,
 * grade, seed) to the chests of the dungeon-like structures, so no loot table file is replaced. The roll uses the loot
 * context's own random and the world seed, so no two blueprints are the same and none is in a table.
 */
public final class DynLoot {

    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS = DeferredRegister
            .create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, AshfallCore.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<AddBlueprint>> ADD_BLUEPRINT = SERIALIZERS.register("add_blueprint",
            () -> AddBlueprint.CODEC);

    /** The chests that get a chance of a blueprint (paths under minecraft:chests/). */
    private static final Set<String> CHESTS = Set.of("chests/simple_dungeon", "chests/abandoned_mineshaft",
            "chests/stronghold_corridor", "chests/stronghold_crossing", "chests/stronghold_library",
            "chests/desert_pyramid", "chests/jungle_temple", "chests/ancient_city", "chests/bastion_treasure",
            "chests/bastion_other", "chests/end_city_treasure", "chests/woodland_mansion", "chests/underwater_ruin_big",
            "chests/pillager_outpost");
    /** Chance (permille) that one of those chests holds a blueprint. [CHOICE] */
    private static final int CHEST_CHANCE = 350;

    private DynLoot() {}

    public static void register(IEventBus modBus) {
        SERIALIZERS.register(modBus);
    }

    /** A random blueprint of one chest roll: kind, grade by the chest weights, seed from the random and the world. */
    public static ItemStack roll(RandomSource random, long worldSeed) {
        String kind = BlueprintData.KINDS.get(random.nextInt(BlueprintData.KINDS.size()));
        int total = 0;
        for (int w : BlueprintData.CHEST_WEIGHTS) total += w;
        int grade = BlueprintData.gradeFromRoll(random.nextInt(total), BlueprintData.CHEST_WEIGHTS);
        return BlueprintItem.make(kind, grade, DynMath.mix(random.nextLong() ^ worldSeed), "chest");
    }

    public static final class AddBlueprint extends LootModifier {

        // codecStart is protected: it can only be called from a LootModifier
        public static final MapCodec<AddBlueprint> CODEC = RecordCodecBuilder
                .mapCodec(inst -> codecStart(inst).apply(inst, AddBlueprint::new));

        public AddBlueprint(Optional<Holder<LootItemCondition>> condition, int priority) {
            super(condition, priority);
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
            Identifier table = context.getQueriedLootTableId();
            if (table == null || !"minecraft".equals(table.getNamespace()) || !CHESTS.contains(table.getPath())) return loot;
            RandomSource random = context.getRandom();
            if (random.nextInt(1000) >= CHEST_CHANCE) return loot;
            ItemStack stack = roll(random, context.getLevel().getSeed());
            if (stack != null) loot.add(stack);
            return loot;
        }

        @Override
        public MapCodec<? extends IGlobalLootModifier> codec() {
            return ADD_BLUEPRINT.get();
        }
    }
}
