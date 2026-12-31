package com.ashfall.terrain.worldgen;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo.BiomeInfo.Builder;
import net.minecraft.core.registries.BuiltInRegistries;
import com.ashfall.terrain.TerraMod;

/**
 * Adds animals to biomes like {@code forge:add_spawns}, but skips the ones whose mod is not installed instead of failing to load, so one file can name the
 * animals of several mods next to Terra's own.
 */
public record OptionalSpawnsBiomeModifier(HolderSet<Biome> biomes, List<Spawn> spawns) implements BiomeModifier {

    public record Spawn(Identifier type, int weight, int min, int max) {
        static final Codec<Spawn> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("type").forGetter(Spawn::type),
                ExtraCodecs.POSITIVE_INT.fieldOf("weight").forGetter(Spawn::weight),
                ExtraCodecs.POSITIVE_INT.fieldOf("min").forGetter(Spawn::min),
                ExtraCodecs.POSITIVE_INT.fieldOf("max").forGetter(Spawn::max)).apply(i, Spawn::new));
    }

    public static final MapCodec<OptionalSpawnsBiomeModifier> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Biome.LIST_CODEC.fieldOf("biomes").forGetter(OptionalSpawnsBiomeModifier::biomes),
            Spawn.CODEC.listOf().fieldOf("spawns").forGetter(OptionalSpawnsBiomeModifier::spawns)).apply(i, OptionalSpawnsBiomeModifier::new));

    @Override
    public void modify(net.minecraft.core.RegistryAccess registries, Holder<Biome> biome, Phase phase, Builder builder) {
        if (phase != Phase.ADD || !this.biomes.contains(biome)) return;
        for (Spawn s : this.spawns) {
            if (!BuiltInRegistries.ENTITY_TYPE.containsKey(s.type)) continue;
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(s.type);
            builder.getMobSpawnSettings().addSpawn(type, s.weight, UniformInt.of(s.min, s.max));
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return TerraMod.OPTIONAL_SPAWNS_MODIFIER.get();
    }
}
