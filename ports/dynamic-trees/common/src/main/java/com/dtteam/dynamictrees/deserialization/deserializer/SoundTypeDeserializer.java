package com.dtteam.dynamictrees.deserialization.deserializer;

import com.dtteam.dynamictrees.deserialization.JsonDeserializers;
import com.dtteam.dynamictrees.deserialization.result.Result;
import com.google.gson.JsonElement;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;

import java.util.HashMap;
import java.util.Map;

/**
 * @author Harley O'Connor
 */
public final class SoundTypeDeserializer implements JsonDeserializer<ResourceKey<BlockSoundSet>> {

    @SuppressWarnings("unchecked")
    public static final Class<ResourceKey<BlockSoundSet>> KEY_CLASS =
            (Class<ResourceKey<BlockSoundSet>>) (Class<?>) ResourceKey.class;

    private static final Map<Identifier, ResourceKey<BlockSoundSet>> SOUND_TYPES =
            Util.make(new HashMap<>(), soundTypes -> {
                soundTypes.put(Identifier.parse("wood"), BlockSoundSets.WOOD);
                soundTypes.put(Identifier.parse("gravel"), BlockSoundSets.GRAVEL);
                soundTypes.put(Identifier.parse("grass"), BlockSoundSets.GRASS);
                soundTypes.put(Identifier.parse("lily_pad"), BlockSoundSets.LILY_PAD);
                soundTypes.put(Identifier.parse("stone"), BlockSoundSets.STONE);
                soundTypes.put(Identifier.parse("metal"), BlockSoundSets.METAL);
                soundTypes.put(Identifier.parse("glass"), BlockSoundSets.GLASS);
                soundTypes.put(Identifier.parse("wool"), BlockSoundSets.WOOL);
                soundTypes.put(Identifier.parse("sand"), BlockSoundSets.SAND);
                soundTypes.put(Identifier.parse("snow"), BlockSoundSets.SNOW);
                soundTypes.put(Identifier.parse("ladder"), BlockSoundSets.LADDER);
                soundTypes.put(Identifier.parse("anvil"), BlockSoundSets.ANVIL);
                soundTypes.put(Identifier.parse("slime_block"), BlockSoundSets.SLIME_BLOCK);
                soundTypes.put(Identifier.parse("honey_block"), BlockSoundSets.HONEY_BLOCK);
                soundTypes.put(Identifier.parse("wet_grass"), BlockSoundSets.WET_GRASS);
                soundTypes.put(Identifier.parse("coral_block"), BlockSoundSets.CORAL_BLOCK);
                soundTypes.put(Identifier.parse("bamboo"), BlockSoundSets.BAMBOO);
                soundTypes.put(Identifier.parse("bamboo_sapling"), BlockSoundSets.BAMBOO_SAPLING);
                soundTypes.put(Identifier.parse("scaffolding"), BlockSoundSets.SCAFFOLDING);
                soundTypes.put(Identifier.parse("sweet_berry_bush"), BlockSoundSets.SWEET_BERRY_BUSH);
                soundTypes.put(Identifier.parse("crop"), BlockSoundSets.CROP);
                soundTypes.put(Identifier.parse("hard_crop"), BlockSoundSets.HARD_CROP);
                soundTypes.put(Identifier.parse("vine"), BlockSoundSets.VINE);
                soundTypes.put(Identifier.parse("nether_wart"), BlockSoundSets.NETHER_WART);
                soundTypes.put(Identifier.parse("lantern"), BlockSoundSets.LANTERN);
                soundTypes.put(Identifier.parse("stem"), BlockSoundSets.STEM);
                soundTypes.put(Identifier.parse("nylium"), BlockSoundSets.NYLIUM);
                soundTypes.put(Identifier.parse("fungus"), BlockSoundSets.FUNGUS);
                soundTypes.put(Identifier.parse("roots"), BlockSoundSets.ROOTS);
                soundTypes.put(Identifier.parse("shroomlight"), BlockSoundSets.SHROOMLIGHT);
                soundTypes.put(Identifier.parse("weeping_vines"), BlockSoundSets.WEEPING_VINES);
                soundTypes.put(Identifier.parse("twisting_vines"), BlockSoundSets.WEEPING_VINES);
                soundTypes.put(Identifier.parse("soul_sand"), BlockSoundSets.SOUL_SAND);
                soundTypes.put(Identifier.parse("soul_soil"), BlockSoundSets.SOUL_SOIL);
                soundTypes.put(Identifier.parse("basalt"), BlockSoundSets.BASALT);
                soundTypes.put(Identifier.parse("wart_block"), BlockSoundSets.WART_BLOCK);
                soundTypes.put(Identifier.parse("netherrack"), BlockSoundSets.NETHERRACK);
                soundTypes.put(Identifier.parse("nether_bricks"), BlockSoundSets.NETHER_BRICKS);
                soundTypes.put(Identifier.parse("nether_sprouts"), BlockSoundSets.NETHER_SPROUTS);
                soundTypes.put(Identifier.parse("nether_ore"), BlockSoundSets.NETHER_ORE);
                soundTypes.put(Identifier.parse("bone_block"), BlockSoundSets.BONE_BLOCK);
                soundTypes.put(Identifier.parse("netherite_block"), BlockSoundSets.NETHERITE_BLOCK);
                soundTypes.put(Identifier.parse("ancient_debris"), BlockSoundSets.ANCIENT_DEBRIS);
                soundTypes.put(Identifier.parse("lodestone"), BlockSoundSets.LODESTONE);
                soundTypes.put(Identifier.parse("chain"), BlockSoundSets.CHAIN);
                soundTypes.put(Identifier.parse("nether_gold_ore"), BlockSoundSets.NETHER_GOLD_ORE);
                soundTypes.put(Identifier.parse("gilded_blackstone"), BlockSoundSets.GILDED_BLACKSTONE);
                soundTypes.put(Identifier.parse("candle"), BlockSoundSets.CANDLE);
                soundTypes.put(Identifier.parse("amethyst"), BlockSoundSets.AMETHYST_BLOCK);
                soundTypes.put(Identifier.parse("amethyst_cluster"), BlockSoundSets.AMETHYST_CLUSTER);
                soundTypes.put(Identifier.parse("small_amethyst_bud"), BlockSoundSets.SMALL_AMETHYST_BUD);
                soundTypes.put(Identifier.parse("medium_amethyst_bud"), BlockSoundSets.MEDIUM_AMETHYST_BUD);
                soundTypes.put(Identifier.parse("large_amethyst_bud"), BlockSoundSets.LARGE_AMETHYST_BUD);
                soundTypes.put(Identifier.parse("tuff"), BlockSoundSets.TUFF);
                soundTypes.put(Identifier.parse("calcite"), BlockSoundSets.CALCITE);
                soundTypes.put(Identifier.parse("dripstone_block"), BlockSoundSets.DRIPSTONE_BLOCK);
                soundTypes.put(Identifier.parse("pointed_dripstone"), BlockSoundSets.POINTED_DRIPSTONE);
                soundTypes.put(Identifier.parse("copper"), BlockSoundSets.COPPER);
                soundTypes.put(Identifier.parse("cave_vines"), BlockSoundSets.CAVE_VINES);
                soundTypes.put(Identifier.parse("spore_blossom"), BlockSoundSets.SPORE_BLOSSOM);
                soundTypes.put(Identifier.parse("azalea"), BlockSoundSets.AZALEA);
                soundTypes.put(Identifier.parse("flowering_azalea"), BlockSoundSets.FLOWERING_AZALEA);
                soundTypes.put(Identifier.parse("moss_carpet"), BlockSoundSets.MOSS_CARPET);
                soundTypes.put(Identifier.parse("moss"), BlockSoundSets.MOSS);
                soundTypes.put(Identifier.parse("big_dripleaf"), BlockSoundSets.BIG_DRIPLEAF);
                soundTypes.put(Identifier.parse("small_dripleaf"), BlockSoundSets.SMALL_DRIPLEAF);
                soundTypes.put(Identifier.parse("rooted_dirt"), BlockSoundSets.ROOTED_DIRT);
                soundTypes.put(Identifier.parse("hanging_roots"), BlockSoundSets.HANGING_ROOTS);
                soundTypes.put(Identifier.parse("azalea_leaves"), BlockSoundSets.AZALEA_LEAVES);
                soundTypes.put(Identifier.parse("sculk_sensor"), BlockSoundSets.SCULK_SENSOR);
                soundTypes.put(Identifier.parse("glow_lichen"), BlockSoundSets.GLOW_LICHEN);
                soundTypes.put(Identifier.parse("deepslate"), BlockSoundSets.DEEPSLATE);
                soundTypes.put(Identifier.parse("deepslate_bricks"), BlockSoundSets.DEEPSLATE_BRICKS);
                soundTypes.put(Identifier.parse("deepslate_tiles"), BlockSoundSets.DEEPSLATE_TILES);
                soundTypes.put(Identifier.parse("polished_deepslate"), BlockSoundSets.POLISHED_DEEPSLATE);
            });

    /**
     * Registers given sound type under the given name, if that name is not already taken.
     *
     * @param name      the name to register the sound type under
     * @param soundType the sound type to register
     */
    public static void registerSoundType(Identifier name, ResourceKey<BlockSoundSet> soundType) {
        SOUND_TYPES.putIfAbsent(name, soundType);
    }

    @Override
    public Result<ResourceKey<BlockSoundSet>, JsonElement> deserialize(JsonElement input) {
        return JsonDeserializers.RESOURCE_LOCATION.deserialize(input)
                .map(id -> SOUND_TYPES.getOrDefault(id, ResourceKey.create(Registries.BLOCK_SOUND_SET, id)),
                        "Could not get sound type from \"{}\".");
    }
}
