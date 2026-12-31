package com.ashfall.terrain.worldgen;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo.BiomeInfo.Builder;
import net.minecraftforge.registries.ForgeRegistries;
import com.ashfall.terrain.TerraMod;

/**
 * Adds animals to biomes like {@code forge:add_spawns}, but skips the ones whose mod is not installed instead of failing to load, so one file can name the
 * animals of several mods next to Terra's own.
 */
public record OptionalSpawnsBiomeModifier(HolderSet<Biome> biomes, List<Spawn> spawns) implements BiomeModifier {

    public record Spawn(ResourceLocation type, int weight, int min, int max) {
        static final Codec<Spawn> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("type").forGetter(Spawn::type),
                ExtraCodecs.POSITIVE_INT.fieldOf("weight").forGetter(Spawn::weight),
                ExtraCodecs.POSITIVE_INT.fieldOf("min").forGetter(Spawn::min),
                ExtraCodecs.POSITIVE_INT.fieldOf("max").forGetter(Spawn::max)).apply(i, Spawn::new));
    }

    public static final Codec<OptionalSpawnsBiomeModifier> CODEC = RecordCodecBuilder.create(i -> i.group(
            Biome.LIST_CODEC.fieldOf("biomes").forGetter(OptionalSpawnsBiomeModifier::biomes),
            Spawn.CODEC.listOf().fieldOf("spawns").forGetter(OptionalSpawnsBiomeModifier::spawns)).apply(i, OptionalSpawnsBiomeModifier::new));

    @Override
    public void modify(Holder<Biome> biome, Phase phase, Builder builder) {
        if (phase != Phase.ADD || !this.biomes.contains(biome)) return;
        for (Spawn s : this.spawns) {
            if (!ForgeRegistries.ENTITY_TYPES.containsKey(s.type)) continue;
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(s.type);
            builder.getMobSpawnSettings().addSpawn(type.getCategory(), new SpawnerData(type, s.weight, s.min, s.max));
        }
    }

    @Override
    public Codec<? extends BiomeModifier> codec() {
        return TerraMod.OPTIONAL_SPAWNS_MODIFIER.get();
    }
}
