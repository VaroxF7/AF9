package novigen.worldgen;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import novigen.NovigenCaveSlabs;

/**
 * How the rock prefabs look in a country: the same shapes in the stone that country is made of. A prefab is carved once, in the stones of its reference; here each of them
 * gives way to the stone that has its part (body, light edge, dark hollow, cover) in the biome.
 */
enum NovigenRockLook {
    /** as carved */
    PLAIN(),
    /** the Emerald Mountains under the snow: their grey rock, moss and grass on the ledges like on the slopes round it */
    EMERALD("novigen:gneiss", "novigen:chalk", "novigen:dacite", "andesite", "terracotta", "andesite", "granite", "andesite", "dripstone_block", "andesite", "cobbled_deepslate", "tuff", "deepslate_bricks", "smooth_basalt"),
    /** the same rock above the snow line: snow lies where the moss was */
    SNOWY("novigen:gneiss", "andesite", "novigen:dacite", "andesite", "terracotta", "andesite", "granite", "andesite", "dripstone_block", "andesite", "cobbled_deepslate", "tuff", "deepslate_bricks", "smooth_basalt",
            "mossy_cobblestone", "cobblestone", "moss_block", "snow_block", "moss_carpet", "snow", "grass", "air", "tall_grass", "air", "fern", "air"),
    /** the dunes: warm pale stone a little darker than the sand, brown in the hollows */
    DUNES("granite", "novigen:limestone", "terracotta", "novigen:limestone", "light_gray_terracotta", "packed_mud", "brown_terracotta", "packed_mud", "white_terracotta", "sandstone",
            "dead_bubble_coral_block", "novigen:conglomerate", "dead_brain_coral_block", "novigen:conglomerate", "dead_tube_coral_block", "novigen:conglomerate",
            "andesite", "novigen:conglomerate", "dripstone_block", "packed_mud", "stone", "packed_mud", "tuff", "packed_mud", "sand", "novigen:dune_sand", "grass_block", "novigen:dune_sand",
            "coarse_dirt", "novigen:dune_sand");

    static final TagKey<Biome> GREEN = TagKey.create(Registries.BIOME, new ResourceLocation("novigen", "mossy_rocks"));

    private final String[] pairs;
    private volatile Map<Block, Block> stones;

    NovigenRockLook(String... pairs) {
        this.pairs = pairs;
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(new ResourceLocation(id)); // air if it is not there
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
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(stone);
        for (String name : new String[] {"minecraft:" + id.getPath() + "_slab", "novigen:" + id.getPath() + "_slab"}) {
            if (id.getNamespace().equals("novigen") && name.startsWith("minecraft:")) continue; // novigen:granite is another stone than the game's
            Block slab = block(name);
            if (slab != Blocks.AIR) return slab;
        }
        return NovigenCaveSlabs.slabOf(stone);
    }

    /** The block that stands in this country where the prefab has {@code state}; null: nothing. */
    BlockState dress(BlockState state) {
        if (this == PLAIN || state == null) return state;
        Block to = stones().get(state.getBlock());
        if (to == null) return state;
        if (to == Blocks.AIR) return null;
        if (to == Blocks.SNOW) return to.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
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
        RED;

        /** The country of a biome, or null where no rocks stand. */
        static Country of(Holder<Biome> biome) {
            ResourceLocation id = biome.unwrapKey().map(k -> k.location()).orElse(null);
            if (id == null) return null;
            String path = id.getPath();
            if (id.getNamespace().equals("novigen")) return path.equals("emerald_mountains") ? EMERALD : path.equals("sand_swept_savanna") ? RED : null;
            if (NovigenBiomeSource.isDuneBiomePath(path) && !path.contains("cold") && !path.contains("lush")) return DUNES;
            return OPEN_GREEN.contains(id.toString()) || biome.is(NovigenRockLook.GREEN) ? GREEN : null;
        }
    }

    /** Green country without a wood on it, where whole hills of rock stand. Named here and not by a tag: the ground itself depends on it, also where no data pack is read. */
    static final java.util.Set<String> OPEN_GREEN = java.util.Set.of("minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow", "biomesoplenty:field", "biomesoplenty:grassland",
            "biomesoplenty:pasture", "biomesoplenty:prairie", "biomesoplenty:clover_patch", "biomesoplenty:highland", "biomesoplenty:shrubland");
}
