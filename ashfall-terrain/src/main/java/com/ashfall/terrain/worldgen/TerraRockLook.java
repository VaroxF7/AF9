package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import com.ashfall.terrain.TerraCaveSlabs;
import com.ashfall.terrain.worldgen.TerraRockCover.Cover;

/**
 * How the rock prefabs look in a country: the same shapes in the stone that country is made of. A prefab is carved once, in the stones of its reference; here each of them
 * gives way to the stone that has its part (body, light edge, dark hollow, cover) in the biome.
 */
enum TerraRockLook {
    /** as carved */
    PLAIN(Cover.NONE),
    /** the Emerald Mountains under the snow: their grey rock, moss and grass on the ledges like on the slopes round it */
    EMERALD(Cover.NONE, "ashfall_terrain:gneiss", "ashfall_terrain:dacite", "terracotta", "andesite", "granite", "andesite", "dripstone_block", "andesite", "cobbled_deepslate", "tuff",
            "deepslate_bricks", "smooth_basalt"),
    /** the dunes: warm pale stone a little darker than the sand, brown in the hollows */
    DUNES(Cover.NONE, "granite", "ashfall_terrain:limestone", "terracotta", "ashfall_terrain:limestone", "light_gray_terracotta", "packed_mud", "brown_terracotta", "packed_mud", "white_terracotta", "sandstone",
            "dead_bubble_coral_block", "ashfall_terrain:conglomerate", "dead_brain_coral_block", "ashfall_terrain:conglomerate", "dead_tube_coral_block", "ashfall_terrain:conglomerate",
            "andesite", "ashfall_terrain:conglomerate", "dripstone_block", "packed_mud", "stone", "packed_mud", "tuff", "packed_mud", "sand", "ashfall_terrain:dune_sand", "grass_block", "ashfall_terrain:dune_sand",
            "coarse_dirt", "ashfall_terrain:dune_sand"),
    /** the Highland Savanna: the white terracotta of its massifs, brown in the hollows and seams, gray-brown between, grass on the ledges */
    HIGHLAND(Cover.NONE, "granite", "white_terracotta", "stone", "white_terracotta", "sandstone", "white_terracotta", "smooth_sandstone", "white_terracotta", "ashfall_terrain:pale_rock", "white_terracotta",
            "ashfall_terrain:gneiss", "white_terracotta", "ashfall_terrain:dacite", "white_terracotta", "cobblestone", "white_terracotta", "mossy_cobblestone", "white_terracotta",
            "terracotta", "light_gray_terracotta", "tuff", "light_gray_terracotta", "cobbled_deepslate", "light_gray_terracotta", "andesite", "light_gray_terracotta",
            "dead_bubble_coral_block", "light_gray_terracotta", "dead_brain_coral_block", "light_gray_terracotta", "dead_tube_coral_block", "light_gray_terracotta",
            "deepslate_bricks", "brown_terracotta", "packed_mud", "brown_terracotta", "dripstone_block", "brown_terracotta",
            "moss_block", "grass_block", "ashfall_terrain:cave_moss_block_slab", "ashfall_terrain:white_terracotta_slab", "sand", "grass_block", "moss_carpet", "air", "cactus", "air",
            "dead_fire_coral", "air", "dead_horn_coral", "air", "dead_bubble_coral", "air", "dead_brain_coral", "air", "dead_tube_coral", "air"),

    // the cold rocks: four kinds of stone, each bare, under snow and frozen over
    COLD_GREY(Cover.NONE, Cold.GREY), COLD_DARK(Cover.NONE, Cold.DARK), COLD_PALE(Cover.NONE, Cold.PALE), COLD_GRANITE(Cover.NONE, Cold.GRANITE),
    SNOWY_GREY(Cover.SNOW, Cold.GREY), SNOWY_DARK(Cover.SNOW, Cold.DARK), SNOWY_PALE(Cover.SNOW, Cold.PALE), SNOWY_GRANITE(Cover.SNOW, Cold.GRANITE),
    FROZEN_GREY(Cover.ICE, Cold.GREY), FROZEN_DARK(Cover.ICE, Cold.DARK), FROZEN_PALE(Cover.ICE, Cold.PALE), FROZEN_GRANITE(Cover.ICE, Cold.GRANITE);

    /**
     * The stones of the cold rocks by their part in a rock: body, second stone, light edge, dark hollow, odd patch.
     */
    private static final class Cold {
        static final String[] GREY = {"stone", "andesite", "ashfall_terrain:dacite", "smooth_basalt", "tuff"};
        static final String[] DARK = {"ashfall_terrain:phyllite", "ashfall_terrain:shale", "ashfall_terrain:gabbro", "blackstone", "ashfall_terrain:dolomite"};
        static final String[] PALE = {"ashfall_terrain:quartzite", "ashfall_terrain:chalk", "calcite", "andesite", "diorite"};
        static final String[] GRANITE = {"ashfall_terrain:granite", "ashfall_terrain:rhyolite", "ashfall_terrain:diorite", "smooth_basalt", "ashfall_terrain:gabbro"};

        /** The part each stone of the prefabs has in its rock, in the order of the lists above. */
        private static final String[][] PARTS = {
                {"stone", "granite"},
                {"tuff", "terracotta", "light_gray_terracotta", "white_terracotta", "mossy_cobblestone"},
                {"ashfall_terrain:gneiss", "ashfall_terrain:dacite", "cobblestone", "sandstone", "smooth_sandstone", "ashfall_terrain:pale_rock"},
                {"deepslate_bricks", "packed_mud", "brown_terracotta", "dripstone_block"},
                {"cobbled_deepslate", "andesite", "dead_bubble_coral_block", "dead_brain_coral_block", "dead_tube_coral_block"}};
        /** What grows and lies on the rocks: nothing green and no sand in the cold. */
        private static final String[] BARE = {"short_grass", "tall_grass", "fern", "moss_carpet", "dead_bush", "cactus", "ashfall_terrain:dry_tuft", "ashfall_terrain:thorn_tuft", "dead_fire_coral", "dead_horn_coral",
                "dead_bubble_coral", "dead_brain_coral", "dead_tube_coral"};

        static String[] pairs(Cover cover, String[] stones) {
            List<String> out = new ArrayList<>();
            for (int part = 0; part < PARTS.length; part++) {
                for (String from : PARTS[part]) {
                    if (!from.equals(stones[part])) out.addAll(List.of(from, stones[part]));
                }
            }
            String ground = cover == Cover.NONE ? "gravel" : "snow_block";
            for (String soil : new String[] {"sand", "grass_block", "coarse_dirt"}) out.addAll(List.of(soil, ground));
            out.addAll(List.of("moss_block", cover == Cover.NONE ? stones[1] : "snow_block"));
            for (String plant : BARE) out.addAll(List.of(plant, "air"));
            return out.toArray(String[]::new);
        }
    }

    /** What lies on the rock. */
    final Cover cover;

    static final TagKey<Biome> GREEN = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "mossy_rocks"));

    private final String[] pairs;
    private volatile Map<Block, Block> stones;

    TerraRockLook(Cover cover, String... pairs) {
        this.cover = cover;
        this.pairs = pairs.length == 5 ? Cold.pairs(cover, pairs) : pairs;
    }

    private static final TerraRockLook[][] COLD = {{COLD_GREY, COLD_DARK, COLD_PALE, COLD_GRANITE}, {SNOWY_GREY, SNOWY_DARK, SNOWY_PALE, SNOWY_GRANITE},
            {FROZEN_GREY, FROZEN_DARK, FROZEN_PALE, FROZEN_GRANITE}};

    /** The cold rock of a kind of stone (0 to 3: grey, dark, pale, granite). */
    static TerraRockLook cold(Cover cover, int stone) {
        return COLD[cover.ordinal()][stone];
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)); // air if it is not there
    }

    /** Stones and, where both have one, their slabs. Made at the first rock, after the blocks are registered. */
    private Map<Block, Block> stones() {
        Map<Block, Block> map = stones;
        if (map != null) return map;
        map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            Block from = block(pairs[i]), to = block(pairs[i + 1]);
            if (from == Blocks.AIR || to == Blocks.AIR && !pairs[i + 1].equals("air")) continue; // not registered (unit tests): the stone stays
            map.put(from, to);
            Block half = slab(from), other = to == Blocks.SNOW_BLOCK ? Blocks.SNOW_BLOCK : slab(to);
            if (half != null && other != null) map.put(half, other);
        }
        return stones = map;
    }

    /** The slab of a stone, whoever made it. */
    private static Block slab(Block stone) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(stone);
        String path = id.getPath().replaceFirst("bricks$", "brick") + "_slab";
        for (String name : new String[] {"minecraft:" + path, "ashfall_terrain:" + path}) {
            if (id.getNamespace().equals("ashfall_terrain") && name.startsWith("minecraft:")) continue; // ashfall_terrain:granite is another stone than the game's
            Block slab = block(name);
            if (slab != Blocks.AIR) return slab;
        }
        return TerraCaveSlabs.slabOf(stone);
    }

    /** The block that stands in this country where the prefab has {@code state}; null: nothing. */
    BlockState dress(BlockState state) {
        if (this == PLAIN || state == null) return state;
        Block to = stones().get(state.getBlock());
        if (to == null) return state;
        if (to == Blocks.AIR) return null;
        if (to == Blocks.SNOW_BLOCK && state.getBlock() instanceof SlabBlock) {
            return state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM ? Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4) : to.defaultBlockState();
        }
        return to.withPropertiesOf(state);
    }

    // ------------------------------------------------------------------------------------------------------------ countries

    /** The kinds of land that carry rocks. */
    enum Country {
        /** plains, meadows and temperate woods: grey crags under moss */
        GREEN,
        /** the Emerald Mountains */
        EMERALD,
        /** the sand sea */
        DUNES,
        /** the Sand Swept Savanna */
        RED,
        /** snowy plains and woods */
        SNOW,
        /** ice spikes and the frozen summits */
        ICE,
        /** bare cold heights */
        COLD;

        /** The country of a biome, or null where no rocks stand. The tundra has none on purpose: pale cold stone looks like snow on its brown ground. */
        static Country of(Holder<Biome> biome) {
            Identifier id = biome.unwrapKey().map(k -> k.identifier()).orElse(null);
            if (id == null) return null;
            String path = id.getPath();
            if (id.getNamespace().equals("ashfall_terrain")) return path.equals("emerald_mountains") ? EMERALD : path.equals("sand_swept_savanna") ? RED : null;
            if (TerraBiomeSource.isDuneBiomePath(path) && !path.contains("cold") && !path.contains("lush")) return DUNES;
            String name = id.toString();
            if (SNOWY.contains(name)) return SNOW;
            if (FROZEN.contains(name)) return ICE;
            if (STONY.contains(name)) return COLD;
            return OPEN_GREEN.contains(name) || biome.isBound() && biome.is(TerraRockLook.GREEN) ? GREEN : null;
        }
    }

    private static final java.util.Set<String> SNOWY = java.util.Set.of("minecraft:snowy_plains", "minecraft:snowy_taiga", "minecraft:grove", "minecraft:snowy_slopes",
            "biomesoplenty:snowy_coniferous_forest", "biomesoplenty:snowy_fir_clearing", "biomesoplenty:snowy_maple_woods", "biomesoplenty:snowblossom_grove", "biomesoplenty:wintry_origin_valley",
            "biomesoplenty:auroral_garden", "environmental:snowy_pine_barrens", "environmental:snowy_old_growth_pine_barrens");
    private static final java.util.Set<String> FROZEN = java.util.Set.of("minecraft:ice_spikes", "minecraft:frozen_peaks", "minecraft:jagged_peaks");
    private static final java.util.Set<String> STONY = java.util.Set.of("minecraft:windswept_hills", "minecraft:windswept_gravelly_hills", "minecraft:stony_peaks",
            "biomesoplenty:cold_desert", "biomesoplenty:crag", "environmental:pine_barrens", "environmental:old_growth_pine_barrens", "environmental:pine_slopes");

    /** Green country without a wood on it, where whole hills of rock stand. Named here and not by a tag: the ground itself depends on it, also where no data pack is read. */
    static final java.util.Set<String> OPEN_GREEN = java.util.Set.of("minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow", "biomesoplenty:field", "biomesoplenty:grassland",
            "biomesoplenty:pasture", "biomesoplenty:prairie", "biomesoplenty:clover_patch", "biomesoplenty:highland", "biomesoplenty:shrubland");
}
