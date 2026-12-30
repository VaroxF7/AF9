package com.dtteam.dynamictrees.loot.condition;

import com.dtteam.dynamictrees.loot.DTLootContextParams;
import com.dtteam.dynamictrees.tree.species.Species;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Set;

/**
 * @author Harley O'Connor
 */
public final class SpeciesMatches implements LootItemCondition.ContextUser {

    public static final MapCodec<SpeciesMatches> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance
                    .group(Codec.STRING.fieldOf("name").forGetter((c)->c.regex))
                    .apply(instance, SpeciesMatches::new));

    private final String regex;

    public SpeciesMatches(String regex) {
        this.regex = regex;
    }

    @Override
    public MapCodec<SpeciesMatches> codec() {
        return CODEC;
    }

    @Override
    public Set<ContextKey<?>> requiredContextParams() {
        return Set.of(DTLootContextParams.SPECIES);
    }

    @Override
    public void validate(ValidationContext context) {
    }

    //    @Override
//    public LootItemConditionType getType() {
//        return DTRegistries.SPECIES_MATCHES.get();
//    }

    @Override
    public boolean test(LootContext context) {
        final Species species = context.getOptional(DTLootContextParams.SPECIES);
        assert species != null;
        return String.valueOf(species.getRegistryName()).matches(regex);
    }

    public static LootItemCondition.Builder speciesMatches(String regex) {
        return () -> new SpeciesMatches(regex);
    }

}
