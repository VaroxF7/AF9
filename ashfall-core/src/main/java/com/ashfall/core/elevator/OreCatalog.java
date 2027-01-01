package com.ashfall.core.elevator;

import com.gregtechceu.gtceu.GTCEu;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.neoforged.fml.loading.FMLEnvironment;
import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.data.worldgen.GTOreDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every ore GregTech has and where the Space Elevator finds it (docs/space-elevator.md): the asteroids a Mining Drone
 * brings home are made from GT's ore veins, so an ore a modpack adds to GT is mined without anybody writing it down.
 * <p>
 * An ore is a material with GT's ore property. Its tier is the lowest tier of the world-gen layers of the veins that hold it:
 * <ol>
 * <li>stone, deepslate and the Moon ({@code ashfall:moon}): the Overworld and the Moon;</li>
 * <li>netherrack: the Nether;</li>
 * <li>end stone: the End;</li>
 * <li>the {@code ashfall:asteroid} layer: the Asteroid Field.</li>
 * </ol>
 * A layer GT does not know here counts as the End. An ore that no vein holds (veins of weight 0 count as no vein) is tier 4.
 * <p>
 * The veins are a registry of the server's data, which does not change while it runs: they are read once.
 */
public final class OreCatalog {

    public static final int TIERS = 4;

    /** Ore materials by name, filled lazily on the first lookup instead of scanning the registry per call. */
    private static final ConcurrentHashMap<String, Material> MATERIALS_BY_NAME = new ConcurrentHashMap<>();

    private OreCatalog() {}

    /** An ore material by name, null when GT has none; late registrations are picked up on the next miss. */
    private static Material materialByName(String name) {
        if (name == null) return null;
        Material hit = MATERIALS_BY_NAME.get(name);
        if (hit != null) return hit;
        for (Material material : GTRegistries.MATERIALS) {
            MATERIALS_BY_NAME.putIfAbsent(material.getName(), material);
        }
        return MATERIALS_BY_NAME.get(name);
    }

    /** The tier of a world-gen layer by its key. */
    public static int tierOfLayer(String key) {
        return switch (key) {
            case "stone", "deepslate", "moon" -> 1;
            case "netherrack" -> 2;
            case "endstone" -> 3;
            case "asteroid" -> 4;
            default -> 3;
        };
    }

    private static int tierOf(GTOreDefinition vein) {
        Identifier key = GTRegistries.WORLD_GEN_LAYERS.getKey(vein.layer());
        return key == null ? 3 : tierOfLayer(key.getPath());
    }

    /** What was read from a server's veins. */
    private record Catalog(Registry<GTOreDefinition> source, Map<String, Integer> tiers, List<Vein> veins) {}

    private static volatile Catalog catalog;

    private static Catalog catalog() {
        MinecraftServer server = GTCEu.getMinecraftServer();
        // a player on a server has the veins from it (the recipe viewer asks)
        RegistryAccess access = server != null ? server.registryAccess() :
                FMLEnvironment.getDist().isClient() ? ClientAccess.registries() : null;
        if (access == null) return new Catalog(null, Map.of(), List.of());
        Registry<GTOreDefinition> source = access.lookupOrThrow(GTRegistries.Keys.ORE_VEIN);
        Catalog known = catalog;
        if (known == null || known.source() != source) {
            Map<String, Integer> tiers = readTiers(source);
            known = new Catalog(source, tiers, readVeins(source, tiers));
            catalog = known;
        }
        return known;
    }

    /** Ore material name -> tier, for every ore GT has now. */
    public static Map<String, Integer> tiers() {
        return catalog().tiers();
    }

    private static final class ClientAccess {

        static RegistryAccess registries() {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            return level == null ? null : level.registryAccess();
        }
    }

    private static Map<String, Integer> readTiers(Registry<GTOreDefinition> source) {
        Map<String, Integer> result = new TreeMap<>();
        for (Material material : GTRegistries.MATERIALS) {
            if (material.hasProperty(PropertyKey.ORE)) result.put(material.getName(), TIERS);
        }
        int veins = 0;
        for (GTOreDefinition vein : source) {
            if (vein.weight() <= 0 || vein.veinGenerator() == null) continue;
            veins++;
            int tier = tierOf(vein);
            try {
                for (Material material : vein.veinGenerator().getAllMaterials()) {
                    result.computeIfPresent(material.getName(), (name, old) -> Math.min(old, tier));
                }
            } catch (RuntimeException exception) {
                // a generator that cannot say what it holds (it holds no material)
            }
        }
        if (veins == 0) {
            AshfallCore.LOGGER.warn("Space Elevator: GT has no ore veins registered yet; every ore is tier {}", TIERS);
        }
        return result;
    }

    /** An ore vein of GT: its id, weight, tier (that of its layer) and the ore materials in it. */
    public record Vein(String id, int weight, int tier, List<String> materials) {}

    /** The ore veins GT has now (weight above 0) that hold at least one ore material. */
    public static List<Vein> veins() {
        return catalog().veins();
    }

    private static List<Vein> readVeins(Registry<GTOreDefinition> source, Map<String, Integer> ores) {
        List<Vein> result = new ArrayList<>();
        for (GTOreDefinition vein : source) {
            if (vein.weight() <= 0 || vein.veinGenerator() == null) continue;
            int tier = tierOf(vein);
            List<String> materials = new ArrayList<>();
            try {
                for (Material material : vein.veinGenerator().getAllMaterials()) {
                    String name = material.getName();
                    if (ores.containsKey(name) && !materials.contains(name)) materials.add(name);
                }
            } catch (RuntimeException exception) {
                continue;
            }
            if (!materials.isEmpty()) result.add(new Vein(String.valueOf(source.getKey(vein)), vein.weight(), tier, materials));
        }
        return result;
    }

    /** The ores that no vein holds, by material name (alphabetical): the Space Elevator's exotic asteroid. */
    public static List<String> exotics() {
        return exotics(tiers());
    }

    /** The ores of tier {@link #TIERS} in tiers computed once by the caller. */
    private static List<String> exotics(Map<String, Integer> tiers) {
        List<String> names = new ArrayList<>();
        tiers.forEach((name, tier) -> {
            if (tier == TIERS) names.add(name);
        });
        return names;
    }

    /** The id of the exotic asteroid among the veins ({@link #veinIds}). */
    public static final String EXOTIC = "exotic";

    /**
     * The asteroids a drone of this tier first reaches, by vein id (alphabetical, so a programmed circuit's number keeps its
     * asteroid) and, for the best drone, the exotic one: one expedition recipe each (server_scripts/mods/gtceu/space_elevator.js).
     */
    public static List<String> veinIds(int tier) {
        Map<String, Integer> oreTiers = tiers();
        List<String> ids = new ArrayList<>();
        for (Vein vein : veins()) {
            if (vein.tier() == tier && !ids.contains(vein.id())) ids.add(vein.id());
        }
        java.util.Collections.sort(ids);
        if (tier >= TIERS && !exotics(oreTiers).isEmpty()) ids.add(EXOTIC);
        return ids;
    }

    /** The ore materials of an asteroid: its vein's, or all the exotic ones. */
    public static List<String> veinMaterials(String id) {
        if (EXOTIC.equals(id)) return exotics();
        for (Vein vein : veins()) {
            if (vein.id().equals(id)) return vein.materials();
        }
        return List.of();
    }

    /** The item ids of an asteroid's ores (the raw ore, else the crushed one), the main ore first. */
    public static List<String> veinOreItems(String id) {
        List<String> ids = new ArrayList<>();
        for (String material : veinMaterials(id)) {
            ItemStack stack = ore(material, 1);
            if (stack == null) continue;
            String item = idOf(stack);
            if (!ids.contains(item)) ids.add(item);
        }
        return ids;
    }

    /**
     * The item an asteroid gives for an ore: its raw ore, else its crushed ore, or null when the ore has neither (then
     * there is nothing to mine).
     */
    public static ItemStack ore(String materialName, int count) {
        Material material = materialByName(materialName);
        if (material == null) return null;
        for (var prefix : List.of( TagPrefix.rawOre, TagPrefix.crushed)) {
            ItemStack stack = ChemicalHelper.get(prefix, material);
            if (!stack.isEmpty()) {
                ItemStack result = stack.copy();
                result.setCount(count);
                return result;
            }
        }
        return null;
    }

    /** The registry id of an item stack (for the log). */
    static String idOf(ItemStack stack) {
        Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key == null ? "?" : key.toString();
    }
}
