package novigen;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

/**
 * Novigen's own cave slabs: half-height versions of the natural cave materials (stone, deepslate, tuff, the TFC rocks and so on) that
 * {@link novigen.worldgen.NovigenCaveSlabsGen} sets into steps of cave floors and ceilings so caves are walkable without jumping.
 * Written from scratch for Novigen (the idea of smoothing terrain with slabs is common; no code or assets of any other mod are used).
 * Registered as {@code novigen:cave_<material>_slab}; a double slab is the plain material block and breaking one drops that block.
 */
public final class NovigenCaveSlabs {

    private NovigenCaveSlabs() {}

    /** vanilla cave materials: block id (minecraft namespace), whether a shovel digs it */
    public static final String[] VANILLA = {"stone", "deepslate", "tuff", "andesite", "diorite", "granite", "calcite", "dripstone_block", "dirt", "moss_block",
            "smooth_basalt", "packed_ice", "blue_ice", "snow_block"};
    /** cave materials that have a slab in vanilla already (full block id to slab id, minecraft namespace): the steps of the sand and volcanic caves */
    private static final String[][] VANILLA_SLABS = {{"sandstone", "sandstone_slab"}, {"smooth_sandstone", "smooth_sandstone_slab"},
            {"red_sandstone", "red_sandstone_slab"}, {"smooth_red_sandstone", "smooth_red_sandstone_slab"}, {"blackstone", "blackstone_slab"},
            {"basalt", "cave_smooth_basalt_slab"}};
    public static final String[] SHOVEL = {"dirt", "moss_block"};

    /** material name (e.g. "stone", "marble") to its slab */
    public static final Map<String, RegistryObject<Block>> SLABS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<Item>> ITEMS = new LinkedHashMap<>();

    private static void add(String material, boolean shovel) {
        String id = "cave_" + material + "_slab";
        RegistryObject<Block> b = NovigenBlocks.BLOCKS.register(id, () -> new SlabBlock(BlockBehaviour.Properties.of()
                .mapColor(shovel ? MapColor.DIRT : MapColor.STONE).strength(shovel ? 0.6F : 1.5F, 6.0F)
                .sound(shovel ? SoundType.GRAVEL : SoundType.STONE)));
        SLABS.put(material, b);
        ITEMS.put(material, NovigenBlocks.ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties())));
    }

    static {
        for (String v : VANILLA) {
            add(v, java.util.Arrays.asList(SHOVEL).contains(v));
        }
        for (String[] group : new String[][] {NovigenRocks.IGNEOUS_INTRUSIVE, NovigenRocks.IGNEOUS_EXTRUSIVE, NovigenRocks.SEDIMENTARY, NovigenRocks.METAMORPHIC}) {
            for (String rock : group) {
                add("tfc_" + rock, false);
            }
        }
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    private static volatile Map<Block, Block> slabFor;

    /** The slab that goes with a full block (cave material), or null when the block has none. Built on first use, after registration. */
    public static Block slabOf(Block full) {
        Map<Block, Block> m = slabFor;
        if (m == null) {
            m = new HashMap<>();
            for (String v : VANILLA) {
                Block vb = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("minecraft", v));
                if (vb != null && vb != Blocks.AIR && SLABS.get(v).isPresent()) m.put(vb, SLABS.get(v).get());
            }
            for (Map.Entry<String, RegistryObject<Block>> e : NovigenRocks.BLOCKS.entrySet()) {
                RegistryObject<Block> slab = SLABS.get("tfc_" + e.getKey());
                if (slab != null && slab.isPresent() && e.getValue().isPresent()) m.put(e.getValue().get(), slab.get());
            }
            for (String[] pair : VANILLA_SLABS) {
                Block material = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("minecraft", pair[0]));
                Block slab = pair[1].startsWith("cave_") ? (SLABS.get("smooth_basalt").isPresent() ? SLABS.get("smooth_basalt").get() : null)
                        : net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation("minecraft", pair[1]));
                if (material != null && material != Blocks.AIR && slab != null && slab != Blocks.AIR) m.put(material, slab);
            }
            for (NovigenSulfurBlocks.Family rock : java.util.List.of(NovigenSulfurBlocks.SULFUR, NovigenSulfurBlocks.CINNABAR)) {
                if (rock.raw().isPresent()) m.put(rock.raw().get(), rock.slab().get());
            }
            slabFor = m;
        }
        Block slab = m.get(full);
        if (slab == null && NovigenRockCaveBlocks.isFlowstone(full.defaultBlockState())) return NovigenRockCaveBlocks.FLOWSTONE_SLAB.get();
        if (slab == null && NovigenRibbenBlocks.CORRODED_ROCK.isPresent() && full == NovigenRibbenBlocks.CORRODED_ROCK.get()) return NovigenRibbenBlocks.CORRODED_ROCK_SLAB.get();
        return slab != null ? slab : NovigenIceCaveBlocks.slabOf(full);
    }

    /** Whether a block is one of Novigen's cave slabs. */
    public static boolean isCaveSlab(Block b) {
        for (RegistryObject<Block> o : SLABS.values()) {
            if (o.isPresent() && o.get() == b) return true;
        }
        return NovigenIceCaveBlocks.isSlab(b) || NovigenRockCaveBlocks.FLOWSTONE_SLAB.isPresent() && b == NovigenRockCaveBlocks.FLOWSTONE_SLAB.get()
                || NovigenRibbenBlocks.CORRODED_ROCK_SLAB.isPresent() && b == NovigenRibbenBlocks.CORRODED_ROCK_SLAB.get()
                || NovigenSulfurBlocks.SULFUR.slab().isPresent() && (b == NovigenSulfurBlocks.SULFUR.slab().get() || b == NovigenSulfurBlocks.CINNABAR.slab().get());
    }
}
