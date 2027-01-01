package com.ashfall.terrain.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.CellNoise;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.util.OpenSimplexNoise;
import com.ashfall.terrain.util.PerlinNoise;

/**
 * 1.20.1 BiomeSource implementing Terra's continental distance field, islands,
 * volcanoes, and biome placement mapped to vanilla 1.20.1 and Biomes O' Plenty biomes.
 */
public class TerraBiomeSource extends BiomeSource {

    public static final MapCodec<TerraBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            RegistryOps.retrieveGetter(Registries.BIOME),
            Codec.BOOL.optionalFieldOf("continental", true).forGetter(s -> s.continental)
    ).apply(instance, TerraBiomeSource::new));

    private static final Logger LOGGER = LogUtils.getLogger();

    private final HolderGetter<Biome> biomeRegistry;
    private final Set<ResourceKey<Biome>> availableBiomeKeys;
    private final boolean continental;

    // Resolved vanilla biome holders
    private final Holder<Biome> ocean;
    private final Holder<Biome> deepOcean;
    private final Holder<Biome> frozenOcean;
    private final Holder<Biome> warmOcean;
    private final Holder<Biome> lukewarmOcean;
    private final Holder<Biome> coldOcean;
    private final Holder<Biome> deepLukewarmOcean;
    private final Holder<Biome> deepColdOcean;
    private final Holder<Biome> deepFrozenOcean;
    private final Holder<Biome> beach;
    private final Holder<Biome> snowyBeach;
    private final Holder<Biome> stonyShore;
    private final Holder<Biome> river;
    private final Holder<Biome> frozenRiver;

    private final Holder<Biome> snowyPlains;
    private final Holder<Biome> iceSpikes;
    private final Holder<Biome> snowyTaiga;
    private final Holder<Biome> taiga;
    private final Holder<Biome> oldGrowthPineTaiga;
    private final Holder<Biome> plains;
    private final Holder<Biome> sunflowerPlains;
    private final Holder<Biome> meadow;
    private final Holder<Biome> forest;
    private final Holder<Biome> birchForest;
    private final Holder<Biome> darkForest;
    private final Holder<Biome> savanna;
    private final Holder<Biome> windsweptSavanna;
    private final Holder<Biome> desert;
    private final Holder<Biome> jungle;
    private final Holder<Biome> sparseJungle;
    private final Holder<Biome> swamp;
    private final Holder<Biome> mangroveSwamp;
    private final Holder<Biome> jaggedPeaks;
    /** ashfall_terrain:emerald_mountains, the cold high mountain biome (empty only if the data file is missing, then jagged peaks stand in). */
    private final Optional<Holder<Biome>> emeraldMountains;
    /** ashfall_terrain:ruby_ranges, the pre-emerald spiky mountain range (empty only if the data file is missing, then the ordinary mountain biomes stay). */
    private final Optional<Holder<Biome>> rubyRanges;
    /** ashfall_terrain:hot_springs, patches of warm lakes in the spruce forests near the mountains (empty only if the data file is missing, then the forest stays). */
    private final Optional<Holder<Biome>> hotSprings;
    /** ashfall_terrain:rocky_ridges, the granite skerry coast of cool and cold seas (empty only if the data file is missing, then the ordinary coast stays). */
    private final Optional<Holder<Biome>> rockyRidges;
    /** ashfall_terrain:basalt_coast, the hexagonal basalt column cliffs on stony coasts (empty only if the data file is missing, then the stony shore stays). */
    private final Optional<Holder<Biome>> basaltCoast;
    private final Optional<Holder<Biome>> sandSwept;
    /** Terra's own Highland Savanna (data/ashfall_terrain/worldgen/biome/highland_savanna.json), in the place of the vanilla Badlands: see {@link TerraHighlands}. */
    private final Holder<Biome> highlandSavanna;
    /** ashfall_terrain:breakaway_ocean (where the pack ice breaks up, between the cold and the ice-cold sea) and ashfall_terrain:arctic_serene (the ice-cold sea); empty only if a data file is missing, then vanilla's cold and frozen oceans stand in. */
    private final Optional<Holder<Biome>> breakawayOcean, arcticSerene;
    /** ashfall_terrain:the_arctic (ice cap, glaciers and the bare peaks that stand out of them) and ashfall_terrain:arctic_tundra (its ice-free coasts), see {@link TerraArctic}. */
    private final Optional<Holder<Biome>> theArctic, arcticTundra;
    /** ashfall_terrain:acidic_plain (the island of {@link TerraAcidicPlain} and the red water at its shore) and the two oceans in which that red thins out. */
    private final Optional<Holder<Biome>> acidicPlain, acidicShallows, acidicDrift;
    /** ashfall_terrain:ribben_caves, only under the Acidic Plain, see {@link TerraRibbenCaverns}. */
    private final Optional<Holder<Biome>> ribbenCaves;
    private final Optional<Holder<Biome>> dells;
    /** Terra's own cave biomes (ashfall_terrain:ice_caves, sand_caves, volcanic_caves, vibrant_caverns, sulfur_caves); empty only if a data file is missing, then those caves stay plain. */
    private final Optional<Holder<Biome>> iceCaves, sandCaves, volcanicCaves, vibrantCaverns, sulfurCaves;
    private final Holder<Biome> stonyPeaks;
    private final Holder<Biome> windsweptHills;

    // Optional Biomes O' Plenty holders (empty if BOP is not installed)
    private final Optional<Holder<Biome>> bopVolcano;
    private final Optional<Holder<Biome>> bopVolcanicPlains;
    private final Optional<Holder<Biome>> bopDuneBeach;
    private final Optional<Holder<Biome>> bopGravelBeach;
    private final Optional<Holder<Biome>> bopMuskeg;
    private final Optional<Holder<Biome>> bopConiferousForest;

    private final List<Holder<Biome>> bopSnowBiomes;
    private final List<Holder<Biome>> bopColdBiomes;
    private final List<Holder<Biome>> bopMountainBiomes;
    private final List<Holder<Biome>> bopTemperateBiomes;
    private final List<Holder<Biome>> bopSwampBiomes;
    private final List<Holder<Biome>> bopHotWetBiomes;
    private final List<Holder<Biome>> bopSavannaBiomes;
    private final List<Holder<Biome>> bopAridBiomes;
    /** rare land biomes that only turn up as small special patches (see {@link #rarePatch}) */
    private final List<Holder<Biome>> rareLandBiomes;

    // Optional Terralith pools (empty if Terralith is not installed)
    private final List<Holder<Biome>> terraSnow;
    private final List<Holder<Biome>> terraCold;
    private final List<Holder<Biome>> terraMountain;
    private final List<Holder<Biome>> terraTemperate;
    private final List<Holder<Biome>> terraSwamp;
    private final List<Holder<Biome>> terraHotWet;
    private final List<Holder<Biome>> terraSavanna;
    private final List<Holder<Biome>> terraArid;
    private final List<Holder<Biome>> terraVolcanic;

    // BOP + Terralith pools, precomputed
    private final List<Holder<Biome>> snowBoth;
    private final List<Holder<Biome>> coldBoth;
    private final List<Holder<Biome>> mountainBoth;
    private final List<Holder<Biome>> temperateBoth;
    private final List<Holder<Biome>> temperateBop, temperateTerra;
    private final List<Holder<Biome>> swampBoth;
    private final List<Holder<Biome>> hotWetBoth;
    private final List<Holder<Biome>> savannaBoth;
    private final List<Holder<Biome>> aridBoth;
    /** the arid and savanna pools for packs with only one of Biomes O' Plenty and Terralith on: the same lists plus Sand Swept Savanna (the pool() choice would drop it) */
    private final List<Holder<Biome>> aridBopSand, aridTerraSand, savannaBopSand, savannaTerraSand, aridNoMod, savannaNoMod;

    private final Holder<Biome> lushCaves;
    private final Holder<Biome> dripstoneCaves;
    private final Holder<Biome> deepDark;
    private final List<Holder<Biome>> terraCaves;

    private final List<Holder<Biome>> allBiomes;

    private volatile long activeSeed = Long.MIN_VALUE;
    /** true once every noise of {@link #activeSeed} is there */
    private volatile boolean ready;
    private volatile ContinentalNoise continents;
    private volatile TerraHotSprings springs;
    private volatile NoiseGenerator terrainNoise;
    private volatile NoiseGenerator climateNoise;
    private volatile CellNoise biomeCell;
    private volatile TerraArctic arctic;
    /** The islands of the Acidic Plain; null in a world without continents or with the switch off. */
    private volatile TerraAcidicPlain acidic;
    /** the islands of the open sea, null when they are switched off */
    private volatile TerraIslands islands;

    private static Optional<Holder<Biome>> own(HolderGetter<Biome> registry, String path) {
        return registry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", path))).map(ref -> (Holder<Biome>) ref);
    }

    public TerraBiomeSource(HolderGetter<Biome> biomeRegistry, boolean continental) {
        this.biomeRegistry = biomeRegistry;
        this.availableBiomeKeys = new HashSet<>();
        if (biomeRegistry instanceof HolderLookup.RegistryLookup<Biome> lookup) {
            lookup.listElementIds().forEach(this.availableBiomeKeys::add);
        }
        this.continental = continental;

        this.ocean = get(Biomes.OCEAN);
        this.deepOcean = get(Biomes.DEEP_OCEAN);
        this.frozenOcean = get(Biomes.FROZEN_OCEAN);
        this.warmOcean = get(Biomes.WARM_OCEAN);
        this.lukewarmOcean = get(Biomes.LUKEWARM_OCEAN);
        this.coldOcean = get(Biomes.COLD_OCEAN);
        this.deepLukewarmOcean = get(Biomes.DEEP_LUKEWARM_OCEAN);
        this.deepColdOcean = get(Biomes.DEEP_COLD_OCEAN);
        this.deepFrozenOcean = get(Biomes.DEEP_FROZEN_OCEAN);
        this.beach = get(Biomes.BEACH);
        this.snowyBeach = get(Biomes.SNOWY_BEACH);
        this.stonyShore = get(Biomes.STONY_SHORE);
        this.river = get(Biomes.RIVER);
        this.frozenRiver = get(Biomes.FROZEN_RIVER);

        this.snowyPlains = get(Biomes.SNOWY_PLAINS);
        this.iceSpikes = get(Biomes.ICE_SPIKES);
        this.snowyTaiga = get(Biomes.SNOWY_TAIGA);
        this.taiga = get(Biomes.TAIGA);
        this.oldGrowthPineTaiga = get(Biomes.OLD_GROWTH_PINE_TAIGA);
        this.plains = get(Biomes.PLAINS);
        this.sunflowerPlains = get(Biomes.SUNFLOWER_PLAINS);
        this.meadow = get(Biomes.MEADOW);
        this.forest = get(Biomes.FOREST);
        this.birchForest = get(Biomes.BIRCH_FOREST);
        this.darkForest = get(Biomes.DARK_FOREST);
        this.savanna = get(Biomes.SAVANNA);
        this.windsweptSavanna = get(Biomes.WINDSWEPT_SAVANNA);
        this.desert = get(Biomes.DESERT);
        this.jungle = get(Biomes.JUNGLE);
        this.sparseJungle = get(Biomes.SPARSE_JUNGLE);
        this.swamp = get(Biomes.SWAMP);
        this.mangroveSwamp = get(Biomes.MANGROVE_SWAMP);
        this.jaggedPeaks = get(Biomes.JAGGED_PEAKS);
        this.emeraldMountains = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "emerald_mountains"))).map(ref -> (Holder<Biome>) ref);
        this.rubyRanges = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "ruby_ranges"))).map(ref -> (Holder<Biome>) ref);
        this.rockyRidges = biomeRegistry.get(ResourceKey.create(Registries.BIOME, ROCKY_RIDGES_ID)).map(ref -> (Holder<Biome>) ref);
        this.basaltCoast = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "basalt_coast"))).map(ref -> (Holder<Biome>) ref);
        this.sandSwept = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "sand_swept_savanna"))).map(ref -> (Holder<Biome>) ref);
        this.highlandSavanna = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.parse(TerraHighlands.ID))).map(ref -> (Holder<Biome>) ref)
                .orElse(this.windsweptSavanna); // a registry without it (unit tests) has the savanna that comes nearest
        this.breakawayOcean = own(biomeRegistry, "breakaway_ocean");
        this.arcticSerene = own(biomeRegistry, "arctic_serene");
        this.theArctic = own(biomeRegistry, "the_arctic");
        this.arcticTundra = own(biomeRegistry, "arctic_tundra");
        this.acidicPlain = own(biomeRegistry, "acidic_plain");
        this.acidicShallows = own(biomeRegistry, "acidic_shallows_ocean");
        this.acidicDrift = own(biomeRegistry, "acidic_drift_ocean");
        this.ribbenCaves = own(biomeRegistry, "ribben_caves");
        this.dells = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "wisconsin_dells"))).map(ref -> (Holder<Biome>) ref);
        this.hotSprings = own(biomeRegistry, "hot_springs");
        this.iceCaves = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "ice_caves"))).map(ref -> (Holder<Biome>) ref);
        this.sandCaves = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "sand_caves"))).map(ref -> (Holder<Biome>) ref);
        this.volcanicCaves = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "volcanic_caves"))).map(ref -> (Holder<Biome>) ref);
        this.vibrantCaverns = biomeRegistry.get(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("ashfall_terrain", "vibrant_caverns"))).map(ref -> (Holder<Biome>) ref);
        this.sulfurCaves = own(biomeRegistry, "sulfur_caves");
        this.stonyPeaks = get(Biomes.STONY_PEAKS);
        this.windsweptHills = get(Biomes.WINDSWEPT_HILLS);

        this.bopVolcano = getBop("volcano");
        this.bopVolcanicPlains = getBop("volcanic_plains");
        this.bopDuneBeach = getBop("dune_beach");
        this.bopGravelBeach = getBop("gravel_beach");
        this.bopMuskeg = getBop("muskeg");
        this.bopConiferousForest = getBop("coniferous_forest");

        // Vanilla biomes are part of every pool (with their own climate in BIOME_CLIMATE), so snowy taiga, taiga, plains, forests, swamp, savanna and
        // desert come up in proportion with the mod biomes instead of only as the fallback when a pool is empty.
        this.bopSnowBiomes = concat(concat(List.of(snowyTaiga, snowyPlains, iceSpikes), collectBop(
                "snowy_coniferous_forest", "snowy_fir_clearing", "snowy_maple_woods",
                "snowblossom_grove", "wintry_origin_valley", "auroral_garden")),
                collectEnv("snowy_pine_barrens", "snowy_old_growth_pine_barrens"));
        this.bopColdBiomes = concat(concat(List.of(taiga, oldGrowthPineTaiga), collectBop(
                "coniferous_forest", "fir_clearing", "tundra",
                "muskeg", "bog", "highland", "moor", "maple_woods", "redwood_forest")),
                collectEnv("pine_barrens", "old_growth_pine_barrens", "pine_slopes"));
        this.bopMountainBiomes = concat(collectBop(
                "crag", "jade_cliffs", "highland"),
                collectEnv("pine_slopes"));
        this.bopTemperateBiomes = concat(concat(List.of(plains, sunflowerPlains, forest, birchForest, darkForest, meadow, get(Biomes.FLOWER_FOREST)), collectBop(
                "aspen_glade", "field", "forested_field", "grassland", "lavender_field",
                "mystic_grove", "old_growth_woodland", "orchard", "origin_valley",
                "pasture", "prairie", "pumpkin_patch", "seasonal_forest", "woodland",
                "ominous_woods", "dead_forest", "old_growth_dead_forest", "jacaranda_glade", "undergrowth")),
                collectEnv("blossom_woods", "blossom_valleys"));
        this.bopSwampBiomes = concat(concat(List.of(swamp), collectBop(
                "bayou", "marsh", "wetland", "floodplain")),
                collectEnv("marsh"));
        // Jungle, bamboo jungle and mangrove swamp are part of the hot wet pool (they are the base of it, BOP's rainforests come on top)
        this.bopHotWetBiomes = concat(collectBop(
                "rainforest", "rocky_rainforest", "tropics", "overgrown_greens", "fungal_jungle"),
                List.of(jungle, jungle, sparseJungle, get(Biomes.BAMBOO_JUNGLE), mangroveSwamp));
        this.bopSavannaBiomes = concat(List.of(savanna, windsweptSavanna), collectBop(
                "lush_savanna", "mediterranean_forest", "dryland", "prairie", "grassland",
                "shrubland", "scrubland", "rocky_shrubland"));
        this.rareLandBiomes = concat(List.of(get(Biomes.FLOWER_FOREST), get(Biomes.CHERRY_GROVE)), collectBop(
                "mystic_grove", "lavender_field", "ominous_woods", "orchard", "pumpkin_patch", "jacaranda_glade", "snowblossom_grove", "auroral_garden",
                "redwood_forest", "old_growth_woodland", "fir_clearing", "fungal_jungle", "seasonal_forest", "maple_woods"));
        this.bopAridBiomes = concat(List.of(desert), collectBop(
                "lush_desert", "wasteland", "wasteland_steppe"));

        this.terraSnow = collectMod("terralith", "glacial_chasm", "ice_marsh", "frozen_cliffs", "wintry_forest",
                "wintry_lowlands", "siberian_grove", "siberian_taiga", "snowy_maple_forest", "snowy_shield",
                "snowy_cherry_grove");
        this.terraCold = collectMod("terralith", "birch_taiga", "alpine_grove", "alpine_highlands",
                "shield", "shield_clearing", "valley_clearing", "highlands", "forested_highlands",
                "temperate_highlands", "steppe");
        this.terraMountain = collectMod("terralith", "emerald_peaks", "painted_mountains", "scarlet_mountains",
                "stony_spires", "windswept_spires", "haze_mountain", "granite_cliffs", "basalt_cliffs", "white_cliffs",
                "yosemite_cliffs", "amethyst_canyon", "rocky_mountains", "mountain_steppe", "gravel_beach");
        this.terraTemperate = collectMod("terralith", "blooming_valley", "blooming_plateau", "lavender_forest",
                "lavender_valley", "lush_valley", "sakura_grove", "sakura_valley", "moonlight_grove",
                "moonlight_valley", "yosemite_lowlands", "forested_highlands", "cloud_forest");
        this.terraSwamp = collectMod("terralith", "orchid_swamp");
        this.terraHotWet = collectMod("terralith", "amethyst_rainforest", "tropical_jungle", "rocky_jungle",
                "jungle_mountains");
        this.terraSavanna = collectMod("terralith", "ashen_savanna", "fractured_savanna", "savanna_slopes",
                "arid_highlands", "savanna_badlands");
        this.terraArid = collectMod("terralith", "ancient_sands", "gravel_desert", "desert_canyon", "desert_spires",
                "lush_desert", "red_oasis", "desert_oasis", "sandstone_valley", "bryce_canyon", "warped_mesa",
                "white_mesa");
        this.terraVolcanic = collectMod("terralith", "yellowstone", "volcanic_peaks");

        List<Holder<Biome>> snowList = new ArrayList<>(concat(bopSnowBiomes, terraSnow));
        List<Holder<Biome>> coldList = new ArrayList<>(concat(bopColdBiomes, terraCold));
        List<Holder<Biome>> mountainList = new ArrayList<>(concat(bopMountainBiomes, terraMountain));
        List<Holder<Biome>> temperateList = new ArrayList<>(concat(bopTemperateBiomes, terraTemperate));
        dells.ifPresent(h -> {
            for (int i = 0; i < DELLS_WEIGHT; i++) temperateList.add(h);
        });
        List<Holder<Biome>> swampList = new ArrayList<>(concat(bopSwampBiomes, terraSwamp));
        List<Holder<Biome>> hotWetList = new ArrayList<>(concat(bopHotWetBiomes, terraHotWet));
        List<Holder<Biome>> savannaList = new ArrayList<>(concat(bopSavannaBiomes, terraSavanna));
        List<Holder<Biome>> aridList = new ArrayList<>(concat(bopAridBiomes, terraArid));
        List<Holder<Biome>> volcanicList = new ArrayList<>(terraVolcanic);
        // Sand Swept Savanna sits between the desert and the savanna: it takes cells of the arid pool (dry end) and of the savanna pool. A biome
        // in a pool more than once is picked proportionally more often (the jungle does the same); the pools are shared with the GPU pick unchanged.
        sandSwept.ifPresent(h -> {
            for (int i = 0; i < SAND_SWEPT_ARID_WEIGHT; i++) aridList.add(h);
            for (int i = 0; i < SAND_SWEPT_SAVANNA_WEIGHT; i++) savannaList.add(h);
        });

        this.lushCaves = get(Biomes.LUSH_CAVES);
        this.dripstoneCaves = get(Biomes.DRIPSTONE_CAVES);
        this.deepDark = get(Biomes.DEEP_DARK);
        this.terraCaves = collectMod("terralith", "cave/andesite_caves", "cave/diorite_caves", "cave/granite_caves",
                "cave/tuff_caves", "cave/desert_caves", "cave/fungal_caves", "cave/ice_caves", "cave/crystal_caves",
                "cave/thermal_caves", "cave/underground_jungle", "cave/infested_caves", "cave/frostfire_caves");

        Set<Holder<Biome>> unique = new LinkedHashSet<>(List.of(
                ocean, deepOcean, frozenOcean, warmOcean, lukewarmOcean, coldOcean,
                deepLukewarmOcean, deepColdOcean, deepFrozenOcean, beach, snowyBeach, stonyShore, river, frozenRiver,
                snowyPlains, iceSpikes, snowyTaiga, taiga, oldGrowthPineTaiga,
                plains, sunflowerPlains, meadow, forest, birchForest, darkForest,
                savanna, windsweptSavanna, desert, highlandSavanna,
                jungle, sparseJungle, swamp, mangroveSwamp,
                jaggedPeaks, stonyPeaks, windsweptHills
        ));
        bopVolcano.ifPresent(unique::add);
        bopVolcanicPlains.ifPresent(unique::add);
        bopDuneBeach.ifPresent(unique::add);
        bopGravelBeach.ifPresent(unique::add);
        unique.addAll(snowList);
        unique.addAll(coldList);
        unique.addAll(mountainList);
        unique.addAll(temperateList);
        unique.addAll(swampList);
        unique.addAll(hotWetList);
        unique.addAll(savannaList);
        unique.addAll(aridList);
        unique.addAll(volcanicList);
        unique.add(lushCaves);
        unique.add(dripstoneCaves);
        unique.add(deepDark);
        unique.addAll(terraCaves);
        emeraldMountains.ifPresent(unique::add);
        sandSwept.ifPresent(unique::add);
        dells.ifPresent(unique::add);
        hotSprings.ifPresent(unique::add); // placed by its own rule only (hotSpringPatch)
        basaltCoast.ifPresent(unique::add); // placed by the coast rule only
        breakawayOcean.ifPresent(unique::add); // these four are placed by the sea and Arctic rules only
        arcticSerene.ifPresent(unique::add);
        theArctic.ifPresent(unique::add);
        arcticTundra.ifPresent(unique::add);
        acidicPlain.ifPresent(unique::add); // these three only by the island
        acidicShallows.ifPresent(unique::add);
        acidicDrift.ifPresent(unique::add);
        rockyRidges.ifPresent(unique::add); // placed by the coast rule only, never by the climate pools (the discovery below skips it)
        iceCaves.ifPresent(unique::add);
        sandCaves.ifPresent(unique::add);
        volcanicCaves.ifPresent(unique::add);
        vibrantCaverns.ifPresent(unique::add);
        ribbenCaves.ifPresent(unique::add);
        sulfurCaves.ifPresent(unique::add);

        // Only the biomes named in this class are placed. Do not search the registry for others: a new world hands this constructor a registry that cannot be listed,
        // a reopened one and Noviux SeedGen a registry that can, so what a search finds is in one and not in the other. It used to put the underground biomes of
        // Darker Depths and Quark on the surface of every world that was opened a second time.

        this.snowBoth = List.copyOf(snowList);
        this.coldBoth = List.copyOf(coldList);
        this.mountainBoth = List.copyOf(mountainList);
        this.temperateBoth = List.copyOf(temperateList);
        this.temperateBop = withDells(bopTemperateBiomes);
        this.temperateTerra = withDells(terraTemperate);
        this.swampBoth = List.copyOf(swampList);
        this.hotWetBoth = List.copyOf(hotWetList);
        this.aridBopSand = withSandSwept(bopAridBiomes, SAND_SWEPT_ARID_WEIGHT);
        this.aridTerraSand = withSandSwept(terraArid, SAND_SWEPT_ARID_WEIGHT);
        this.savannaBopSand = withSandSwept(bopSavannaBiomes, SAND_SWEPT_SAVANNA_WEIGHT);
        this.savannaTerraSand = withSandSwept(terraSavanna, SAND_SWEPT_SAVANNA_WEIGHT);
        // with neither mod on the pools used to be empty (plain desert and savanna only): the vanilla biome next to Sand Swept Savanna in equal share
        this.aridNoMod = withSandSwept(java.util.Collections.nCopies(SAND_SWEPT_ARID_WEIGHT, desert), SAND_SWEPT_ARID_WEIGHT);
        this.savannaNoMod = withSandSwept(java.util.Collections.nCopies(SAND_SWEPT_SAVANNA_WEIGHT, savanna), SAND_SWEPT_SAVANNA_WEIGHT);
        this.savannaBoth = List.copyOf(savannaList);
        this.aridBoth = List.copyOf(aridList);
        this.allBiomes = unique.stream().map(this::standing).distinct().toList();
        LOGGER.info("Terra biome source built on thread '{}': {}", Thread.currentThread().getName(), describe());
    }

    /**
     * A short digest of everything the biome and height placement depends on besides the seed: which biomes each climate pool holds and in which order,
     * and the settings that steer the placement. Two biome sources with the same digest place the same biome and the same flatness at every block.
     * The real world and Noviux SeedGen log it when they build their source; if the two differ, the far LODs cannot match.
     */
    public String fingerprint() {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(poolText().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return String.format("%08x", crc.getValue());
    }

    private String poolText() {
        StringBuilder sb = new StringBuilder();
        appendPool(sb, "snow", snowBoth);
        appendPool(sb, "cold", coldBoth);
        appendPool(sb, "mountain", mountainBoth);
        appendPool(sb, "temperate", temperateBoth);
        appendPool(sb, "swamp", swampBoth);
        appendPool(sb, "hotwet", hotWetBoth);
        appendPool(sb, "savanna", savannaBoth);
        appendPool(sb, "arid", aridBoth);
        appendPool(sb, "bopSnow", bopSnowBiomes);
        appendPool(sb, "bopCold", bopColdBiomes);
        appendPool(sb, "bopMountain", bopMountainBiomes);
        appendPool(sb, "bopTemperate", bopTemperateBiomes);
        appendPool(sb, "bopSwamp", bopSwampBiomes);
        appendPool(sb, "bopHotWet", bopHotWetBiomes);
        appendPool(sb, "bopSavanna", bopSavannaBiomes);
        appendPool(sb, "bopArid", bopAridBiomes);
        appendPool(sb, "terraSnow", terraSnow);
        appendPool(sb, "terraCold", terraCold);
        appendPool(sb, "terraMountain", terraMountain);
        appendPool(sb, "terraTemperate", terraTemperate);
        appendPool(sb, "terraSwamp", terraSwamp);
        appendPool(sb, "terraHotWet", terraHotWet);
        appendPool(sb, "terraSavanna", terraSavanna);
        appendPool(sb, "terraArid", terraArid);
        appendPool(sb, "terraVolcanic", terraVolcanic);
        appendPool(sb, "caves", terraCaves);
        sb.append("bop=").append(bopVolcano.isPresent()).append(bopVolcanicPlains.isPresent()).append(bopDuneBeach.isPresent()).append(bopGravelBeach.isPresent());
        sb.append(";continental=").append(continental).append(";rockyRidges=").append(rockyRidges.isPresent());
        sb.append(";seas=").append(breakawayOcean.isPresent()).append(arcticSerene.isPresent()).append(theArctic.isPresent()).append(arcticTundra.isPresent());
        sb.append(";acidic=").append(acidicPlain.isPresent() && TerraConfig.generateAcidicPlain);
        sb.append(";seaIslands=").append(TerraConfig.generateSeaIslands ? TerraConfig.islandPlacementChance : -1.0f);
        sb.append(";useBop=").append(TerraConfig.enableBiomesOPlentyIntegration).append(";useTerra=").append(TerraConfig.enableTerralithIntegration);
        sb.append(";hotSprings=").append(hotSprings.isPresent());
        sb.append(";size=").append(TerraConfig.biomeSizeMultiplier).append(";offsets=").append(TerraConfig.biomeOffsetX).append(',').append(TerraConfig.biomeOffsetZ)
                .append(',').append(TerraConfig.landmassOffsetX).append(',').append(TerraConfig.landmassOffsetZ);
        return sb.toString();
    }

    private static void appendPool(StringBuilder sb, String name, List<Holder<Biome>> pool) {
        sb.append(name).append('[');
        for (Holder<Biome> h : pool) {
            sb.append(h.unwrapKey().map(k -> k.identifier().toString()).orElse("?")).append(',');
        }
        sb.append("];");
    }

    /** one line for the log: the digest and how many biomes each pool holds */
    public String describe() {
        return "fingerprint " + fingerprint() + ", " + allBiomes.size() + " biomes (snow " + snowBoth.size() + ", cold " + coldBoth.size()
                + ", mountain " + mountainBoth.size() + ", temperate " + temperateBoth.size() + ", swamp " + swampBoth.size()
                + ", hot/wet " + hotWetBoth.size() + ", savanna " + savannaBoth.size() + ", arid " + aridBoth.size()
                + ", terralith " + (terraSnow.size() + terraCold.size() + terraMountain.size() + terraTemperate.size() + terraSwamp.size() + terraHotWet.size()
                + terraSavanna.size() + terraArid.size() + terraVolcanic.size()) + ", biomesoplenty " + (bopSnowBiomes.size() + bopColdBiomes.size()
                + bopMountainBiomes.size() + bopTemperateBiomes.size() + bopSwampBiomes.size() + bopHotWetBiomes.size() + bopSavannaBiomes.size()
                + bopAridBiomes.size()) + ", registry " + availableBiomeKeys.size() + ", continental " + continental + ")";
    }

    private Holder<Biome> get(ResourceKey<Biome> key) {
        return biomeRegistry.getOrThrow(key);
    }

    private Optional<Holder<Biome>> getBop(String id) {
        return getMod("biomesoplenty", id);
    }

    /** Terra's granite skerry coast biome (data/ashfall_terrain/worldgen/biome/rocky_ridges.json). */
    public static final Identifier ROCKY_RIDGES_ID = Identifier.fromNamespaceAndPath("ashfall_terrain", "rocky_ridges");

    /** Biomes the pack does not want Terra to place (Janne's removal list); add ids as "namespace:path". */
    private static final Set<String> EXCLUDED_BIOMES = Set.of(
            "biomesoplenty:origin_valley",
            "biomesoplenty:bayou",
            "biomesoplenty:lush_savanna",
            "biomesoplenty:undergrowth",
            // volcanoes were removed from the pack (Janne, 2026-11-18): no volcano biome, cone or surface anywhere
            "biomesoplenty:volcano",
            "biomesoplenty:volcanic_plains");

    /**
     * Biomes the 1.20.1 world had that do not exist on 26.4 (Biomes O' Plenty dropped three, Environmental has no version for it) and the biome that stands there now.
     * Only the last step swaps them ({@link #getBiomeAtBlock}): every pool still holds the old biome at its old place and with its old climate, and the land is as flat as the
     * old one's name asks, so the map and the ground are those of 1.20.1. The biomes that stand in have about the temperature of the old ones: the snow line and the caves below depend on it.
     */
    private static final java.util.Map<String, String> STAND_INS = java.util.Map.ofEntries(
            java.util.Map.entry("biomesoplenty:aspen_glade", "minecraft:dappled_forest"), // the poplar forest of the game; aspens are poplars
            java.util.Map.entry("biomesoplenty:grassland", "biomesoplenty:pasture"),
            java.util.Map.entry("biomesoplenty:jacaranda_glade", "biomesoplenty:lavender_field"), // where the jacaranda trees are now
            java.util.Map.entry("environmental:blossom_woods", "minecraft:cherry_grove"),
            java.util.Map.entry("environmental:blossom_valleys", "minecraft:cherry_grove"),
            java.util.Map.entry("environmental:marsh", "biomesoplenty:marsh"),
            java.util.Map.entry("environmental:pine_barrens", "minecraft:old_growth_pine_taiga"),
            java.util.Map.entry("environmental:old_growth_pine_barrens", "minecraft:old_growth_pine_taiga"),
            java.util.Map.entry("environmental:pine_slopes", "biomesoplenty:fir_clearing"), // single conifers on open ground
            java.util.Map.entry("environmental:snowy_pine_barrens", "biomesoplenty:snowy_fir_clearing"),
            java.util.Map.entry("environmental:snowy_old_growth_pine_barrens", "biomesoplenty:snowy_coniferous_forest"));

    /** The biomes of {@link #STAND_INS} that are not there, as the pools hold them (only their name is known), and what stands in for each. */
    private final java.util.Map<Holder<Biome>, Holder<Biome>> standIns = new java.util.HashMap<>();
    private final java.util.Map<String, Holder<Biome>> missing = new java.util.HashMap<>();
    private static final net.minecraft.core.HolderOwner<Biome> NOWHERE = new net.minecraft.core.HolderOwner<>() {};

    /** The biome that stands where the pools have this one. */
    private Holder<Biome> standing(Holder<Biome> picked) {
        if (picked.isBound()) return picked;
        Holder<Biome> other = standIns.get(picked);
        return other == null ? picked : other;
    }

    private Optional<Holder<Biome>> getMod(String namespace, String id) {
        if (EXCLUDED_BIOMES.contains(namespace + ":" + id)) {
            return Optional.empty();
        }
        Optional<Holder<Biome>> own = lookUp(namespace, id);
        String name = namespace + ":" + id, standIn = STAND_INS.get(name);
        if (own.isPresent() || standIn == null) return own;
        if (lookUp("biomesoplenty", "field").isEmpty()) return own; // a world without Biomes O' Plenty never had these
        Identifier other = Identifier.parse(standIn);
        Optional<Holder<Biome>> there = lookUp(other.getNamespace(), other.getPath());
        if (there.isEmpty()) return there;
        return Optional.of(missing.computeIfAbsent(name, n -> {
            Holder<Biome> old = Holder.Reference.createStandAlone(NOWHERE, ResourceKey.create(Registries.BIOME, Identifier.parse(n)));
            standIns.put(old, there.get());
            return old;
        }));
    }

    private Optional<Holder<Biome>> lookUp(String namespace, String id) {
        ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(namespace, id));
        if (availableBiomeKeys.isEmpty()) {
            // The registry handed to us at world-load time is a plain HolderGetter that cannot be listed, which used to
            // leave every BOP pool empty (log: "biomesoplenty 0, registry 0"). BOP is a required dependency, so resolve
            // its biomes by their known ids instead; unbound holders are fine, they bind when the registry freezes.
            if ("minecraft".equals(namespace)) return biomeRegistry.get(key).map(ref -> ref);
            if ((("biomesoplenty".equals(namespace) && KNOWN_BOP_BIOMES.contains(id))
                    || ("environmental".equals(namespace) && KNOWN_ENVIRONMENTAL_BIOMES.contains(id)))
                    && net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded(namespace)) {
                return biomeRegistry.get(key).map(ref -> ref);
            }
            return Optional.empty();
        }
        if (!availableBiomeKeys.contains(key)) {
            return Optional.empty();
        }
        return biomeRegistry.get(key).filter(Holder.Reference::isBound).map(ref -> ref);
    }

    /** every overworld biome id in Biomes O' Plenty 26.3 that Terra knows (a list of names, not BOP content), used when the registry cannot be listed */
    private static final Set<String> KNOWN_BOP_BIOMES = Set.of(
            "auroral_garden", "bayou", "bog", "cold_desert", "coniferous_forest", "crag", "dead_forest",
            "dryland", "dune_beach", "field", "fir_clearing", "floodplain", "forested_field", "fungal_jungle",
            "gravel_beach", "highland", "jade_cliffs", "lavender_field", "lush_desert", "lush_savanna",
            "maple_woods", "marsh", "mediterranean_forest", "moor", "muskeg", "mystic_grove", "old_growth_dead_forest",
            "old_growth_woodland", "ominous_woods", "orchard", "origin_valley", "overgrown_greens", "pasture", "prairie",
            "pumpkin_patch", "rainforest", "redwood_forest", "rocky_rainforest", "rocky_shrubland", "scrubland",
            "seasonal_forest", "shrubland", "snowblossom_grove", "snowy_coniferous_forest", "snowy_fir_clearing",
            "snowy_maple_woods", "tropics", "tundra", "undergrowth", "volcanic_plains", "volcano", "wasteland",
            "wasteland_steppe", "wetland", "wintry_origin_valley", "woodland");

    /** every biome id in Environmental 4.1.x (Abnormals; names only, no content), used when the registry cannot be listed */
    private static final Set<String> KNOWN_ENVIRONMENTAL_BIOMES = Set.of(
            "marsh", "blossom_woods", "blossom_valleys", "pine_barrens", "snowy_pine_barrens",
            "old_growth_pine_barrens", "snowy_old_growth_pine_barrens", "pine_slopes");

    /** Environmental biomes appear twice in a pool, which doubles their share of the climate pick (modest boost). */
    private List<Holder<Biome>> collectEnv(String... ids) {
        List<Holder<Biome>> once = collectMod("environmental", ids);
        List<Holder<Biome>> twice = new ArrayList<>(once);
        twice.addAll(once);
        return List.copyOf(twice);
    }

    private List<Holder<Biome>> collectMod(String namespace, String... ids) {
        List<Holder<Biome>> list = new ArrayList<>();
        for (String id : ids) {
            getMod(namespace, id).ifPresent(list::add);
        }
        return List.copyOf(list);
    }

    private static List<Holder<Biome>> concat(List<Holder<Biome>> a, List<Holder<Biome>> b) {
        List<Holder<Biome>> list = new ArrayList<>(a);
        for (Holder<Biome> h : b) {
            if (!list.contains(h) || Collections.frequency(b, h) > 1) list.add(h);
        }
        return List.copyOf(list);
    }

    /** Picks the biome pool for a climate band, honouring the BOP and Terralith toggles. */
    private static List<Holder<Biome>> pool(boolean bop, boolean terra, List<Holder<Biome>> bopList,
            List<Holder<Biome>> terraList, List<Holder<Biome>> both, List<Holder<Biome>> neither) {
        if (!bop && !terra) return neither;
        return pool(bop, terra, bopList, terraList, both);
    }

    private static List<Holder<Biome>> pool(boolean bop, boolean terra, List<Holder<Biome>> bopList,
            List<Holder<Biome>> terraList, List<Holder<Biome>> both) {
        if (bop && terra) return both;
        if (bop) return bopList;
        if (terra) return terraList;
        return List.of();
    }

    private List<Holder<Biome>> withDells(List<Holder<Biome>> base) {
        if (base.isEmpty()) return base;
        List<Holder<Biome>> list = new ArrayList<>(base);
        dells.ifPresent(h -> {
            for (int i = 0; i < DELLS_WEIGHT; i++) list.add(h);
        });
        return List.copyOf(list);
    }

    private List<Holder<Biome>> withSandSwept(List<Holder<Biome>> base, int weight) {
        List<Holder<Biome>> list = new ArrayList<>(base);
        sandSwept.ifPresent(h -> {
            for (int i = 0; i < weight; i++) list.add(h);
        });
        return List.copyOf(list);
    }

    private List<Holder<Biome>> collectBop(String... ids) {
        List<Holder<Biome>> list = new ArrayList<>();
        for (String id : ids) {
            getBop(id).ifPresent(list::add);
        }
        return List.copyOf(list);
    }

    public boolean isContinental() {
        return continental;
    }

    public void initForSeed(long seed) {
        if (this.ready && this.activeSeed == seed) {
            return;
        }
        synchronized (this) {
            if (this.ready && this.activeSeed == seed) {
                return;
            }
            this.continents = continental ? new ContinentalNoise(seed) : null;
            this.terrainNoise = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
            this.climateNoise = new PerlinNoise(seed ^ 0xBF58476D1CE4E5B9L);
            this.biomeCell = new CellNoise(seed ^ 0x94D049BB133111EBL, (short) 0);
            // Minimum biome size: the cell points sit within 0.3 of their cell centre, so two neighbouring points are at least 0.4 cells
            // apart. A cell is 380 * size blocks (see roundedCellValue), so at the default 8x no cell is narrower than about 1200 blocks; no maximum.
            this.biomeCell.setJitter(0.3);
            this.arctic = continental ? new TerraArctic(seed, this.terrainNoise, (x, z) -> naturalClimate(x, z)[0]) : null;
            this.acidic = continental && TerraConfig.generateAcidicPlain && acidicPlain.isPresent() ? new TerraAcidicPlain(seed, this.terrainNoise, new OpenSea()) : null;
            this.islands = continental && TerraConfig.generateSeaIslands ? new TerraIslands(seed, this.terrainNoise, TerraConfig.islandPlacementChance, new FreeSea()) : null;
            this.flatCache.clear();
            this.springs = new TerraHotSprings(this, this.terrainNoise, seed);
            this.groundCache.clear();
            this.wideFlatCache.clear();
            this.surfaceCache.clear();
            this.sandSweptRockCells.clear();
            this.rockHills.clear();
            this.activeSeed = seed;
            this.memoGeneration++;
            this.ready = true; // last: other threads look up biomes as soon as they see it
        }
    }

    /** The world as it is without the Acidic Plain. */
    private final class OpenSea implements TerraAcidicPlain.Sea {
        private final ContinentalNoise land = continents;
        private final TerraArctic frozen = arctic;

        @Override
        public float coast(int x, int z) {
            return TerraTerrain.effectiveCoast(terrainNoise, TerraTerrain.continentValue(land, x + TerraConfig.landmassOffsetX, z + TerraConfig.landmassOffsetZ), x, z);
        }

        @Override
        public double temperature(int x, int z) {
            return naturalClimate(x, z)[0];
        }

        @Override
        public boolean taken(int x, int z) {
            return frozen.at(x, z) != null;
        }
    }

    /** The world as it is without the islands of the open sea ({@link TerraIslands}). */
    private final class FreeSea implements TerraIslands.Sea {
        private final ContinentalNoise land = continents;
        private final TerraArctic frozen = arctic;
        private final TerraAcidicPlain red = acidic;

        @Override
        public float coast(int x, int z) {
            return TerraTerrain.mainlandCoast(terrainNoise, TerraTerrain.continentValue(land, x + TerraConfig.landmassOffsetX, z + TerraConfig.landmassOffsetZ), x, z);
        }

        @Override
        public double[] climate(int x, int z) {
            return naturalClimate(x, z);
        }

        @Override
        public boolean taken(int x, int z) {
            return frozen.at(x, z) != null || red != null && red.at(x, z) != null;
        }
    }

    private void ensureInitialized() {
        if (!this.ready) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            long seed = server != null ? server.getWorldGenSettings().options().seed() : 0L;
            initForSeed(seed);
        }
    }

    /** Blocks from the water at a column (negative at sea), or NaN when the world has no continents. */
    public float coastDistanceAt(int blockX, int blockZ) {
        ensureInitialized();
        ContinentalNoise c = this.continents;
        if (c == null) return Float.NaN;
        float coast = TerraTerrain.effectiveCoast(terrainNoise, TerraTerrain.continentValue(c, blockX + TerraConfig.landmassOffsetX, blockZ + TerraConfig.landmassOffsetZ), blockX, blockZ);
        TerraAcidicPlain.Site island = acidicAt(blockX, blockZ);
        if (island != null) return Math.max(coast, acidicGround(island, blockX, blockZ).inland);
        TerraIslands.Site isle = islandAt(blockX, blockZ);
        if (isle != null) return Math.max(coast, islandGround(isle, blockX, blockZ).inland);
        TerraArctic.Site site = arcticAt(blockX, blockZ);
        if (site == null) return coast;
        // on the Arctic itself there is no such distance: its height stands in for one (it climbs from the water within a few dozen blocks)
        TerraArctic.Ground g = arcticGround(site, blockX, blockZ);
        return g.land() ? Math.max(1.0f, g.height * 4.0f) : Math.max(TerraArctic.retreat(terrainNoise, site, blockX, blockZ, coast), Math.max(-TerraTerrain.SEA_DISTANCE_CAP, g.height * 6.0f));
    }

    public ContinentalNoise getContinents() {
        ensureInitialized();
        return continents;
    }

    /** The seed the biome source is set up for (call {@link #initForSeed} first). */
    public long seed() {
        ensureInitialized();
        return this.activeSeed;
    }

    /** The world seed the noise was set up with (what the Caves and Cliffs aquifer cells hash). */
    public long seedValue() {
        ensureInitialized();
        return activeSeed;
    }

    public NoiseGenerator getTerrainNoise() {
        ensureInitialized();
        return terrainNoise;
    }

    private final ThreadLocal<TerraCaveField> caveFields = new ThreadLocal<>();

    /** This thread's cave field for the current seed: it keeps its noise samples, so it is reused across columns and chunks and never shared. */
    TerraCaveField caveField() {
        NoiseGenerator noise = getTerrainNoise();
        TerraCaveField field = this.caveFields.get();
        long seed = seedValue();
        if (field == null || field.noise() != noise || field.seed() != seed) {
            field = new TerraCaveField(noise, seed);
            field.setZones(this::sandCaveWeight);
            this.caveFields.set(field);
        }
        return field;
    }

    public CellNoise getBiomeCell() {
        ensureInitialized();
        return biomeCell;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return allBiomes.stream();
    }

    /** Terra asks its own noises, never the game's climate. */
    @Override
    public NoiseBiomeResolver createResolver(Climate.Sampler sampler) {
        return this::getNoiseBiome;
    }

    /** the biomes of the cells a thread last asked for by {@link #cellBiomeAt} */
    private static final class Cells {
        static final int SIZE = 1 << 13;
        final long[] keys = new long[SIZE];
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] biomes = new Holder[SIZE];
        long seed;
    }

    private final ThreadLocal<Cells> cells = ThreadLocal.withInitial(Cells::new);

    /**
     * The biome of the 4 x 4 x 4 cell a block lies in, straight from the generator. A chunk of 1.20.1 kept these cells; a chunk of 26.4 keeps a biome per block with
     * the borders already blurred, so the rules that were made for the cells ask here.
     */
    Holder<Biome> cellBiomeAt(int blockX, int blockY, int blockZ) {
        Cells known = this.cells.get();
        if (known.seed != this.seedValue()) {
            java.util.Arrays.fill(known.biomes, null);
            known.seed = this.activeSeed;
        }
        int x = blockX >> 2, y = blockY >> 2, z = blockZ >> 2;
        long key = BlockPos.asLong(x, y, z);
        int slot = (x & 15) << 9 | (z & 15) << 5 | y & 31;
        if (known.biomes[slot] == null || known.keys[slot] != key) {
            known.biomes[slot] = this.getNoiseBiome(x, y, z);
            known.keys[slot] = key;
        }
        return known.biomes[slot];
    }

    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        ensureInitialized();
        int blockX = quartX << 2;
        int blockZ = quartZ << 2;
        Holder<Biome> cave = caveBiomeAt(blockX, quartY << 2, blockZ);
        if (cave != null) return cave;
        return getBiomeAtBlock(blockX, blockZ);
    }

    static final int CAVE_SEA_LEVEL = 63;
    /** lush caves need at least this climate temperature above them */
    static final float LUSH_MIN_TEMPERATURE = 0.08f;
    /**
     * Cave biome shares, set from the measured noise distribution over the underground the rule covers (CaveBiomeShareTest): |n| above 0.12 is about
     * 28% each for lush and dripstone caves (vanilla 1.18+ has them common, not rare patches); the rest of the mid underground stays plain caves.
     * Before, 0.22 gave about 10% each.
     */
    private static final float CAVE_BIOME_THRESHOLD = 0.12f;
    /**
     * Deep dark is rare: only a few percent of the deep underground (below y=-16) is deep dark (Janne 2026-11-29: far too common at 0.0, which gave
     * about half). It starts at y=-16 so an ancient city, which is placed at y=-27, finds its biome. 0.18 gave about 13%, 0.26 should give about 8%.
     */
    private static final float CAVE_DEEP_DARK_THRESHOLD = 0.26f;
    private static final int CAVE_DEEP_DARK_MAX_Y = -16;
    /**
     * Dripstone caves stay out of the deep: the world reaches y=-96 now, and dripstone clusters (placed by TerraCaveDecor wherever the biome is) filled
     * the whole bottom layer (Janne 2026-12-01: "a fuck ton of dripstone caves below the world"). Under this height only deep dark and plain caves remain.
     */
    private static final int DRIPSTONE_MIN_Y = -48;
    /** cave biomes start this far below the local surface (sea floor included), so the surface biome keeps its own top layer */
    private static final int CAVE_SURFACE_MARGIN = 16;
    private final java.util.concurrent.ConcurrentHashMap<Long, Integer> surfaceCache = new java.util.concurrent.ConcurrentHashMap<>();

    private final java.util.concurrent.ConcurrentHashMap<Long, Integer> groundCache = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The REAL ground height of a column, as the chunk generator fills it (mountains and rivers included; {@link #surfaceAt} leaves the mountains
     * out and was up to 100 blocks too low on a massif). The ice caverns are built against this: against the lower value their pools and pillars
     * stood in the open air on top of a mountain.
     */
    int groundAt(int blockX, int blockZ) {
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) blockX << 32) ^ (blockZ & 0xFFFFFFFFL));
        Integer cached = groundCache.get(key);
        if (cached != null) return cached;
        int h = TerraColumns.rawHeight(this, blockX, blockZ, CAVE_SEA_LEVEL);
        if (groundCache.size() > 300_000) groundCache.clear();
        groundCache.put(key, h);
        return h;
    }

    int surfaceAt(int blockX, int blockZ) {
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) blockX << 32) ^ (blockZ & 0xFFFFFFFFL));
        Integer cached = surfaceCache.get(key);
        if (cached != null) return cached;
        int h;
        float coast;
        if (arcticAt(blockX, blockZ) != null || acidicAt(blockX, blockZ) != null || islandAt(blockX, blockZ) != null) {
            h = TerraColumns.rawHeight(this, blockX, blockZ, CAVE_SEA_LEVEL);
        } else if ((coast = coastDistanceAt(blockX, blockZ)) < 0.0f) {
            h = Math.round(TerraTerrain.seaFloor(terrainNoise, blockX, blockZ, CAVE_SEA_LEVEL, coast, climateAt(blockX, blockZ)[0])); // each ocean has a depth of its own
        } else {
            h = TerraTerrain.computeHeight(terrainNoise, continents, blockX, blockZ, CAVE_SEA_LEVEL, 0.0f);
        }
        if (surfaceCache.size() > 300_000) surfaceCache.clear();
        surfaceCache.put(key, h);
        return h;
    }

    /**
     * Underground biomes (Terra's ice, sand and volcanic caves, lush caves, dripstone caves, deep dark, Terralith caves) in 3D noise volumes at
     * least {@link #CAVE_SURFACE_MARGIN} blocks below the local surface or sea floor, so their features (moss, azalea, dripstone, sculk, Immersive
     * Weathering's lush-cave moss and loam, Terra's cave dressing) generate and the biome itself (F3, music, mob spawns, ancient cities) is the cave
     * biome there, as in vanilla 1.18+. Returns null when the position is not in a cave biome.
     *
     * <p>Order: the vibrant caverns, the halls of the Ribben caves and the big sulfur caverns, then deep dark (ancient cities need it at y=-27), then the Ribben caves and Terra's climate caves ({@link #terraCaveAt}), then the rest.
     */
    public Holder<Biome> caveBiomeAt(int blockX, int blockY, int blockZ) {
        ensureInitialized();
        if (blockY > 50) {
            // the ice caverns and vibrant caverns under high land lie above the other cave biomes' height limit
            if (!TerraConfig.generateCaveBiomes) return null;
            if (TerraConfig.generateIceCaverns && iceCaves.isPresent() && TerraIceCaverns.contains(this, blockX, blockY, blockZ)) return iceCaves.get();
            return TerraConfig.generateVibrantCaverns && vibrantCaverns.isPresent() && TerraVibrantCaverns.contains(this, blockX, blockY, blockZ) ? vibrantCaverns.get() : null;
        }
        int surf = surfaceAt(blockX, blockZ);
        //under oceans, rivers, lakes and low land too (they were skipped before: about 40% of all columns had no cave biomes at all)
        if (blockY > surf - CAVE_SURFACE_MARGIN) return null;
        if (TerraConfig.generateCaveBiomes && TerraConfig.generateVibrantCaverns && vibrantCaverns.isPresent() && TerraVibrantCaverns.contains(this, blockX, blockY, blockZ)) {
            return vibrantCaverns.get(); // before the deep dark: no sculk in a green hall
        }
        boolean ribben = TerraConfig.generateCaveBiomes && TerraConfig.generateRibbenCaves && ribbenCaves.isPresent();
        if (ribben && TerraRibbenCaverns.contains(this, blockX, blockY, blockZ)) return ribbenCaves.get(); // nor in a red one
        if (sulfurOn() && TerraSulfurCaverns.contains(this, blockX, blockY, blockZ)) return sulfurCaves.get();
        float n = climateNoise.noise3(blockX / 140.0f + 71.0f, blockY / 64.0f, blockZ / 140.0f - 33.0f);
        if (blockY < CAVE_DEEP_DARK_MAX_Y) {
            float d = climateNoise.noise3(blockX / 110.0f - 400.0f, blockY / 36.0f, blockZ / 110.0f + 150.0f);
            if (d > CAVE_DEEP_DARK_THRESHOLD) return deepDark;
        }
        if (TerraConfig.generateCaveBiomes) {
            Holder<Biome> own = terraCaveAt(blockX, blockY, blockZ, surf);
            if (own != null) return own;
        }
        if (TerraConfig.enableTerralithIntegration && !terraCaves.isEmpty()) {
            float m = climateNoise.noise3(blockX / 140.0f + 900.0f, blockY / 64.0f, blockZ / 140.0f - 600.0f);
            if (m > 0.52f) {
                return pickFrom(terraCaves, clamp01((climateNoise.noise3(blockX / 200.0f, 0.5f, blockZ / 200.0f) + 1.0) * 0.5));
            }
        }
        if (n > CAVE_BIOME_THRESHOLD) {
            // no lush caves under cold land (Janne 2026-12-21): ice caves under icy land, dripstone caves elsewhere in the cold
            int land = landKind(getBiomeAtBlock(blockX, blockZ));
            float temp = (float) climateAt(blockX, blockZ)[0];
            if (land == LAND_SNOWY || temp < LUSH_MIN_TEMPERATURE || getBiomeAtBlock(blockX, blockZ).value().getBaseTemperature() < 0.3f) {
                if (blockY >= ICE_CAVE_BOTTOM && coldness(land, temp, blockX, blockZ, surf) > 0.5f && iceCaves.isPresent()) return iceCaves.get();
                return blockY >= DRIPSTONE_MIN_Y ? dripstoneCaves : null;
            }
            return lushCaves;
        }
        if (n < -CAVE_BIOME_THRESHOLD && blockY >= DRIPSTONE_MIN_Y) return dripstoneCaves;
        return null;
    }

    // ---- Terra's climate cave biomes: ice caves under cold land, sand caves under deserts, volcanic caves deep down

    /** Share of the underground the ice and sand caves take where their climate is full: the mask noise is above this (about 60%). */
    static final float CLIMATE_CAVE_FULL_THRESHOLD = -0.06f;
    /** ... and where the climate weight is just above zero (practically none). */
    static final float CLIMATE_CAVE_EMPTY_THRESHOLD = 0.62f;
    /** Ice caves: full share down to this height, none below {@link #ICE_CAVE_BOTTOM} (deep rock is warm; ice caves are cold traps near the surface). */
    static final int ICE_CAVE_FULL_Y = 8, ICE_CAVE_BOTTOM = -24;
    /** Sand caves: sandstone lies over the deep rock; full share down to this height, none below {@link #SAND_CAVE_BOTTOM}. */
    static final int SAND_CAVE_FULL_Y = 16, SAND_CAVE_BOTTOM = -8;
    /** Volcanic caves start below this height (below {@link #VOLCANIC_TOP_VOLCANIC_LAND} under volcanic land) and are full 16 blocks deeper. */
    static final int VOLCANIC_TOP = -8, VOLCANIC_TOP_VOLCANIC_LAND = 24;
    /** Volcanic caves where their mask noise is above this: about 14% of the deep underground (hot climates and volcanic land lower it). */
    static final float VOLCANIC_THRESHOLD = 0.22f;

    /** What a surface biome means for the caves under it (from its id and climate, never from tags: those are not bound when this source is built). */
    static final int LAND_PLAIN = 0, LAND_SNOWY = 1, LAND_SANDY = 2, LAND_RED_SANDY = 3, LAND_VOLCANIC = 4;
    private final java.util.concurrent.ConcurrentHashMap<Holder<Biome>, Integer> landKinds = new java.util.concurrent.ConcurrentHashMap<>();

    /** The kind of land of a surface biome, see {@link #LAND_PLAIN} etc. */
    int landKind(Holder<Biome> biome) {
        Integer k = landKinds.get(biome);
        if (k == null) {
            k = classifyLand(biome);
            landKinds.put(biome, k);
        }
        return k;
    }

    static int classifyLand(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
        if (path.contains("volcan") || path.contains("caldera") || path.contains("magma") || path.contains("yellowstone") || path.startsWith("ash")
                || path.contains("_ash")) {
            return LAND_VOLCANIC;
        }
        if (path.contains("badlands") || path.contains("mesa") || (path.contains("canyon") && !path.contains("amethyst")) || path.contains("red_")
                || path.contains("bryce") || path.contains("painted") || path.contains("outback") || path.equals("highland_savanna")) {
            return path.contains("ocean") || path.contains("river") ? LAND_PLAIN : LAND_RED_SANDY;
        }
        if (path.contains("desert") || path.contains("dune") || path.contains("wasteland") || path.contains("sand") || path.contains("arid")) {
            return path.contains("ocean") || path.contains("river") || path.contains("beach") ? LAND_PLAIN : LAND_SANDY;
        }
        // vanilla's own snow rule: precipitation falls as snow below 0.15 (snowy plains, taiga, slopes, peaks, frozen rivers, BOP's snowy biomes)
        if (biome.value().getBaseTemperature() < 0.15f) return LAND_SNOWY;
        return LAND_PLAIN;
    }

    private static float smooth(float edge0, float edge1, float v) {
        float t = (v - edge0) / (edge1 - edge0);
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return t * t * (3f - 2f * t);
    }

    /** The mask threshold for a climate weight: the higher the weight, the bigger the share of the underground the biome takes. */
    private static float climateThreshold(float weight) {
        return CLIMATE_CAVE_EMPTY_THRESHOLD + (CLIMATE_CAVE_FULL_THRESHOLD - CLIMATE_CAVE_EMPTY_THRESHOLD) * weight;
    }

    /** Terra's ice, sand or volcanic caves at a position below the surface layer, or null. */
    private Holder<Biome> terraCaveAt(int x, int y, int z, int surf) {
        if (TerraConfig.generateIceCaverns && iceCaves.isPresent() && TerraIceCaverns.contains(this, x, y, z)) return iceCaves.get();
        if (ribbenAt(x, y, z)) return ribbenCaves.get();
        if (volcanicCaves.isPresent() && volcanicMargin(x, y, z) > 0f) return volcanicCaves.get();
        if (sulfurOn() && inSulfurCaves(x, y, z)) return sulfurCaves.get();
        if (y <= ICE_CAVE_BOTTOM && y <= SAND_CAVE_BOTTOM) return null; // below both: no need for the land and the climate
        int land = landKind(getBiomeAtBlock(x, z));
        double[] climate = climateAt(x, z);
        float temp = (float) climate[0];
        float rain = (float) climate[1];
        if (iceCaves.isPresent()) {
            // snowy land, the cold edge of the cold band, and the high mountains above the snow line (alpine ice caves)
            float cold = coldness(land, temp, x, z, surf);
            float w = cold * smooth(ICE_CAVE_BOTTOM, ICE_CAVE_FULL_Y, y);
            if (w > 0.02f && climateNoise.noise3(x / 120.0f + 2100.0f, y / 48.0f, z / 120.0f - 1700.0f) > climateThreshold(w)) return iceCaves.get();
        }
        if (sandCaves.isPresent()) {
            float dry = Math.max(land == LAND_SANDY || land == LAND_RED_SANDY ? 1f : 0f, smooth(0.30f, 0.42f, temp) * smooth(0.0f, -0.12f, rain));
            float w = dry * smooth(SAND_CAVE_BOTTOM, SAND_CAVE_FULL_Y, y);
            if (w > 0.02f && climateNoise.noise3(x / 120.0f - 3300.0f, y / 48.0f, z / 120.0f + 2500.0f) > climateThreshold(w)) return sandCaves.get();
        }
        return null;
    }

    /**
     * 0..1: how much the point lies in the sand caves (the same mask {@link #terraCaveAt} uses, softened at its edge). The cave field cuts the
     * tunnels there about 1.2x wider; sampled on the field's lattice, so the width blends smoothly over the edge of the zone.
     */
    float sandCaveWeight(int x, int y, int z) {
        if (!TerraConfig.generateCaveBiomes || sandCaves.isEmpty() || y > 50 || y <= SAND_CAVE_BOTTOM) return 0f;
        ensureInitialized();
        int land = landKind(getBiomeAtBlock(x, z));
        double[] climate = climateAt(x, z);
        float dry = Math.max(land == LAND_SANDY || land == LAND_RED_SANDY ? 1f : 0f, smooth(0.30f, 0.42f, (float) climate[0]) * smooth(0.0f, -0.12f, (float) climate[1]));
        float w = dry * smooth(SAND_CAVE_BOTTOM, SAND_CAVE_FULL_Y, y);
        if (w <= 0.02f) return 0f;
        float margin = climateNoise.noise3(x / 120.0f - 3300.0f, y / 48.0f, z / 120.0f + 2500.0f) - climateThreshold(w);
        return smooth(-0.05f, 0.05f, margin);
    }

    private float coldness(int land, float temp, int x, int z, int surf) {
        float cold = Math.max(land == LAND_SNOWY ? 1f : 0f, smooth(-0.26f, -0.42f, temp));
        int snowLine = TerraColumns.snowLineAt(this, x, z, CAVE_SEA_LEVEL);
        return Math.max(cold, smooth(snowLine - 40f, snowLine - 10f, surf));
    }

    /** How icy the land above a column is, 0..1 (snowy land, the cold edge of the cold band, mountains near the snow line): where the ice caverns may be. */
    float iceColdness(int x, int z) {
        ensureInitialized();
        return coldness(landKind(getBiomeAtBlock(x, z)), (float) climateAt(x, z)[0], x, z, surfaceAt(x, z));
    }

    /** How well the land above a column suits a vibrant cavern, 0 or 1: neither icy nor sandy nor volcanic, and not dry. */
    float vibrantLand(int x, int z) {
        ensureInitialized();
        double[] climate = climateAt(x, z);
        boolean dry = climate[0] > 0.30 && climate[1] < -0.06;
        return !dry && landKind(getBiomeAtBlock(x, z)) == LAND_PLAIN && iceColdness(x, z) < 0.05f ? 1f : 0f;
    }

    // ---- sulfur caves: where the gas of the volcanic rock below comes up

    /** Sulfur caves lie between these heights, over the volcanic caves, and are full {@link #SULFUR_FADE} blocks further in. */
    static final int SULFUR_BOTTOM = -20, SULFUR_TOP = 46;
    private static final float SULFUR_FADE = 10f;

    /** True when the sulfur caves are switched on and their biome is there. */
    boolean sulfurOn() {
        return TerraConfig.generateCaveBiomes && TerraConfig.generateSulfurCaves && sulfurCaves.isPresent();
    }

    /** 0..1: how hot the deep rock under a column is (the mask of the volcanic caves at one depth), 0 under icy land: the ice caves are there. */
    float sulfurHeat(int x, int z) {
        ensureInitialized();
        float hot = smooth(0.12f, 0.40f, (float) climateAt(x, z)[0]);
        float deep = climateNoise.noise3(x / 170.0f - 1300.0f, -36 / 56.0f, z / 170.0f + 770.0f) + 0.08f * hot;
        float heat = smooth(0.02f, 0.26f, deep);
        return heat <= 0f || iceColdness(x, z) > 0.05f ? 0f : heat;
    }

    /** The smaller sulfur caves: the tunnels and caves of every kind inside a mask of their own over the hot rock. */
    private boolean inSulfurCaves(int x, int y, int z) {
        float height = smooth(SULFUR_BOTTOM, SULFUR_BOTTOM + SULFUR_FADE, y) * (1f - smooth(SULFUR_TOP - SULFUR_FADE, SULFUR_TOP, y));
        if (height <= 0f) return false;
        float mask = climateNoise.noise3(x / 95.0f + 4100.0f, y / 46.0f, z / 95.0f - 2900.0f);
        if (mask < SULFUR_FULL) return false; // most places: no need for the climate
        return mask > SULFUR_NONE + (SULFUR_FULL - SULFUR_NONE) * height * sulfurHeat(x, z);
    }

    /** The mask of the sulfur caves is above this over the hottest rock, and above the other over cold rock (never). */
    static final float SULFUR_FULL = 0.03f, SULFUR_NONE = 1.05f;

    /** True for the caves whose look is not Terra's ordinary one: every cave biome but the vibrant caverns. */
    boolean hasOwnCaveLook(Holder<Biome> h) {
        return h == lushCaves || h == dripstoneCaves || h == deepDark || terraCaves.contains(h) || iceCaves.orElse(null) == h || sandCaves.orElse(null) == h
                || volcanicCaves.orElse(null) == h || ribbenCaves.orElse(null) == h || sulfurCaves.orElse(null) == h;
    }

    /**
     * How far inside the volcanic caves a position is, in mask noise units: above 0 inside. Deep down everywhere, more of it under hot climates,
     * most under volcanic land (where it also reaches up to y=24). Pure function of position and seed, so the lava tubes
     * ({@link TerraLavaTubes}) follow the biome and taper out at its edge.
     */
    public float volcanicMargin(int x, int y, int z) {
        if (!TerraConfig.generateCaveBiomes || volcanicCaves.isEmpty() || y >= Math.max(VOLCANIC_TOP, VOLCANIC_TOP_VOLCANIC_LAND)) return -1f;
        ensureInitialized();
        boolean volcanicLand = landKind(getBiomeAtBlock(x, z)) == LAND_VOLCANIC;
        int top = volcanicLand ? VOLCANIC_TOP_VOLCANIC_LAND : VOLCANIC_TOP;
        if (y >= top) return -1f;
        float depth = smooth(top, top - 16, y);
        float hot = smooth(0.12f, 0.40f, (float) climateAt(x, z)[0]);
        float threshold = VOLCANIC_THRESHOLD - 0.08f * hot - (volcanicLand ? 0.25f : 0f) + (1f - depth) * 0.45f;
        return climateNoise.noise3(x / 170.0f - 1300.0f, y / 56.0f, z / 170.0f + 770.0f) - threshold;
    }

    /** Under the Acidic Plain all caves below this height (it waves by some blocks) are Ribben caves. */
    static final int RIBBEN_UNDER_ISLAND = -18;
    /** How far inside the coast of the island they begin (it waves, too), so none lies under the sea. */
    private static final float RIBBEN_FROM_COAST = 10.0f;

    /**
     * Whether a position lies in the zone of the Ribben caves: everything deep under the land of an Acidic Plain, and nowhere else (Janne 2026-12-26). Pure function of position and
     * seed; the halls ({@link TerraRibbenCaverns}) are laid out in it.
     */
    boolean ribbenAt(int x, int y, int z) {
        if (!TerraConfig.generateCaveBiomes || !TerraConfig.generateRibbenCaves || ribbenCaves.isEmpty() || y > RIBBEN_UNDER_ISLAND + 6) return false;
        TerraAcidicPlain.Site island = acidicAt(x, z);
        if (island == null) return false;
        float wave = climateNoise.noise3(x / 34.0f + 640.0f, y / 24.0f, z / 34.0f - 210.0f) * 6.0f;
        return y < RIBBEN_UNDER_ISLAND + wave && acidicGround(island, x, z).inland > RIBBEN_FROM_COAST + wave;
    }

    /** How many blocks inside the coast of an Acidic Plain a column lies; far below 0 where there is none. */
    float acidicInland(int x, int z) {
        TerraAcidicPlain.Site island = acidicAt(x, z);
        return island == null ? -TerraAcidicPlain.REACH : acidicGround(island, x, z).inland;
    }

    /** True when the sand caves under this column are red (red sandstone and terracotta, under the Highland Savanna and red deserts). */
    public boolean redSandCavesAt(int x, int z) {
        ensureInitialized();
        return landKind(getBiomeAtBlock(x, z)) == LAND_RED_SANDY;
    }

    /** Terra's cave biomes, for the cave dressing (empty when the data file is missing). */
    public Optional<Holder<Biome>> iceCaves() {
        return iceCaves;
    }

    public Optional<Holder<Biome>> sandCaves() {
        return sandCaves;
    }

    public Optional<Holder<Biome>> volcanicCaves() {
        return volcanicCaves;
    }

    public Optional<Holder<Biome>> ribbenCaves() {
        return ribbenCaves;
    }

    public Optional<Holder<Biome>> vibrantCaverns() {
        return vibrantCaverns;
    }

    public Optional<Holder<Biome>> sulfurCaves() {
        return sulfurCaves;
    }

    /**
     * The climate the biome selection uses at a block: {temperature, rain, warped x, warped z}, each roughly in -1..1
     * (temperature below about -0.4 is snow, above about 0.3 is hot). Public so surface rules (river beds and banks)
     * follow exactly the climate the biomes follow.
     */
    public double[] climateAt(int blockX, int blockZ) {
        ensureInitialized();
        Memo m = this.memo();
        long key = Memo.key(blockX, blockZ);
        int slot = Memo.slot(blockX, blockZ);
        if (m.cKeys[slot] == key) return m.cVals[slot];
        double[] climate = computeClimate(blockX, blockZ);
        m.cKeys[slot] = key;
        m.cVals[slot] = climate;
        return climate;
    }

    /**
     * Per-thread memo of the expensive pure functions of a column ({@link #climateAt}, the raw height and the surface biome). One column asks for its own height and
     * the four to sixteen around it (slope, snow and rock rules), and the next column asks for most of the same ones again, so without this every
     * height was computed about 5 to 20 times. A hit returns exactly what the computation returns (both are pure functions of position and seed), so
     * nothing changes in the output. Direct mapped, so it never grows, and thread local, so there is no locking.
     */
    private static final class Memo {
        static final int BITS = 15;
        static final int SIZE = 1 << BITS;
        static final long EMPTY = Long.MIN_VALUE + 1;

        int generation = -1;
        int sea;
        final long[] hKeys = new long[SIZE];
        final int[] hVals = new int[SIZE];
        final long[] fKeys = new long[SIZE];
        final float[] fVals = new float[SIZE];
        final long[] cKeys = new long[SIZE];
        final double[][] cVals = new double[SIZE][];
        final long[] bKeys = new long[SIZE];
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] bVals = (Holder<Biome>[]) new Holder<?>[SIZE];
        /** the block of biomes the GPU computed ahead for this thread (see prefetchGpuBiomes): first column, size, row-major biomes; null when none */
        int tileX0, tileZ0, tileW, tileH;
        Holder<Biome>[] tile;
        /** the shared columns looked at last */
        Area area;
        /** the rock hill of the grid cell looked at last */
        TerraRockHills.Hill hill;
        int hillX, hillZ;

        /** the four grid points around the last column asked for: their terrain classes ({@link #terrainClassAtGrid}) and wide flatness, a new column is nearly always between the same ones */
        int classX = Integer.MIN_VALUE, classZ, wideX = Integer.MIN_VALUE, wideZ;
        byte class00, class10, class01, class11;
        float wide00, wide10, wide01, wide11;

        static long key(int x, int z) {
            return ((long) x << 32) | (z & 0xFFFFFFFFL);
        }

        static int slot(int x, int z) {
            int h = x * 0x9E3779B1 + z * 0x85EBCA6B;
            h ^= h >>> 15;
            h *= 0x2C1B3C6D;
            h ^= h >>> 13;
            return h & (SIZE - 1);
        }

        void reset(int generation, int sea) {
            this.generation = generation;
            this.sea = sea;
            this.classX = Integer.MIN_VALUE;
            this.wideX = Integer.MIN_VALUE;
            this.hill = null;
            java.util.Arrays.fill(hKeys, EMPTY);
            java.util.Arrays.fill(fKeys, EMPTY);
            java.util.Arrays.fill(cKeys, EMPTY);
            java.util.Arrays.fill(cVals, null);
            java.util.Arrays.fill(bKeys, EMPTY);
            java.util.Arrays.fill(bVals, null);
        }
    }

    private volatile int memoGeneration;
    private final ThreadLocal<Memo> memos = ThreadLocal.withInitial(Memo::new);

    /**
     * What the threads worked out for the columns of one chunk, for the others: a chunk also asks for the columns around it, and those belong to chunks other threads are at.
     * Two threads that write the same place at once write the same number, and one that does not see it yet works it out itself, so there is no lock.
     */
    private static final class Area {
        final int generation, sea, chunkX, chunkZ;
        final float[] heights = new float[256];
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] biomes = (Holder<Biome>[]) new Holder<?>[256];

        Area(int generation, int sea, int chunkX, int chunkZ) {
            this.generation = generation;
            this.sea = sea;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            java.util.Arrays.fill(this.heights, Float.NaN);
        }
    }

    private static final int AREA_BITS = 6;
    /** the areas around wherever the threads are, 64 x 64 chunks of them */
    private final java.util.concurrent.atomic.AtomicReferenceArray<Area> areas = new java.util.concurrent.atomic.AtomicReferenceArray<>(1 << 2 * AREA_BITS);

    private Area area(Memo m, int wx, int wz) {
        int chunkX = wx >> 4, chunkZ = wz >> 4;
        Area area = m.area;
        if (area != null && area.chunkX == chunkX && area.chunkZ == chunkZ && area.generation == m.generation && area.sea == m.sea) return area;
        int slot = (chunkX & (1 << AREA_BITS) - 1) << AREA_BITS | chunkZ & (1 << AREA_BITS) - 1;
        area = this.areas.getAcquire(slot);
        if (area == null || area.chunkX != chunkX || area.chunkZ != chunkZ || area.generation != m.generation || area.sea != m.sea) {
            area = new Area(m.generation, m.sea, chunkX, chunkZ);
            this.areas.setRelease(slot, area);
        }
        m.area = area;
        return area;
    }

    private Memo memo() {
        Memo m = this.memos.get();
        if (m.generation != this.memoGeneration) {
            m.reset(this.memoGeneration, m.sea);
            m.tile = null; // another world: the biomes the GPU computed ahead are not its
        }
        return m;
    }

    private static final ThreadLocal<boolean[]> GPU_HEIGHT_THREAD = ThreadLocal.withInitial(() -> new boolean[1]);

    /**
     * Lets {@link #heightAt} on this thread use the GPU (see {@link #prefetchGpuHeights}) even when the {@code gpuHeight} setting is off: for the worker
     * threads of a SeedGen fill, which ask for whole areas. The answers are the same numbers (the parity tests); only the speed differs. Only for threads
     * that were told so; real chunk generation keeps following the setting.
     */
    public static void useGpuHeightOnThisThread(boolean on) {
        GPU_HEIGHT_THREAD.get()[0] = on;
    }

    /** Forgets the GPU height tiles kept so far (benchmarks that compare cold runs). */
    public static void forgetGpuHeights() {
        GpuHeightService.clear();
    }

    static boolean gpuHeightOnThisThread() {
        return GPU_HEIGHT_THREAD.get()[0];
    }

    /**
     * Computes on the GPU the biomes of the area (blocks) and keeps them for this thread, ahead of the {@link #getBiomeAtBlock} calls that will ask for
     * them; replaces the block kept before. The answers are the same biomes as the CPU's (parity test and a canary block). Does nothing unless this thread
     * opted in (see {@link #useGpuHeightOnThisThread}) and the GPU biome switch is on; the CPU answers wherever there is no GPU block.
     */
    public void prefetchGpuBiomes(int x0, int z0, int width, int height) {
        if (!gpuHeightOnThisThread() || !TerraConfig.gpuBiome) return;
        ensureInitialized();
        Memo m = this.memo();
        Holder<Biome>[] tile = GpuBiomeService.compute(this, x0, z0, width, height);
        m.tile = tile;
        m.tileX0 = x0;
        m.tileZ0 = z0;
        m.tileW = width;
        m.tileH = height;
    }

    /** Forgets the biome block kept for this thread. */
    public void forgetGpuBiomes() {
        this.memo().tile = null;
    }

    /** Computes on the GPU the heights of the area (blocks), ahead of the {@link #heightAt} calls that will ask for them. Does nothing unless this thread opted in. */
    public void prefetchGpuHeights(int x0, int z0, int width, int height, int seaLevel) {
        if (!gpuHeightOnThisThread()) return;
        ensureInitialized();
        GpuHeightService.prefetch(this, x0, z0, width, height, seaLevel);
    }

    /**
     * {@link TerraTerrain#computeHeight} with the inputs the generator gives it (the biome layer's flatness and climate), memoised per thread.
     * The returned climate arrays of {@link #climateAt} are shared through the same memo: callers must not modify them.
     */
    public int heightAt(int wx, int wz, int seaLevel) {
        ensureInitialized();
        Memo m = this.memo();
        if (m.sea != seaLevel) m.reset(this.memoGeneration, seaLevel);
        long key = Memo.key(wx, wz);
        int slot = Memo.slot(wx, wz);
        if (m.hKeys[slot] == key) return m.hVals[slot];
        // the kernels do not know the hot springs: their columns are always the CPU's
        if ((TerraConfig.gpuHeight || gpuHeightOnThisThread()) && (hotSprings.isEmpty() || springs.at(wx, wz, seaLevel) == null)) {
            int gpu = GpuHeightService.tryHeight(this, wx, wz, seaLevel);
            if (gpu != Integer.MIN_VALUE) {
                m.hKeys[slot] = key;
                m.hVals[slot] = gpu;
                return gpu;
            }
        }
        int h = Math.round(groundHeight(m, wx, wz, seaLevel));
        m.hKeys[slot] = key;
        m.hVals[slot] = h;
        return h;
    }

    /** The ground of the world: the natural ground with the hot springs cut into it. */
    private float groundHeight(Memo m, int wx, int wz, int seaLevel) {
        float natural = sharedHeight(m, wx, wz, seaLevel);
        return hotSprings.isPresent() ? springs.ground(wx, wz, natural, seaLevel) : natural;
    }

    /** The unrounded ground height before the hot springs are cut into it: they are laid out on it. Every other caller wants {@link #heightFAt}. */
    float naturalHeight(int wx, int wz, int seaLevel) {
        ensureInitialized();
        Memo m = this.memo();
        if (m.sea != seaLevel) m.reset(this.memoGeneration, seaLevel);
        return sharedHeight(m, wx, wz, seaLevel);
    }

    private float sharedHeight(Memo m, int wx, int wz, int seaLevel) {
        return bareHeight(m, wx, wz, seaLevel) + rockLift(m, wx, wz, seaLevel);
    }

    /** The land without the hills of rock. */
    private float bareHeight(Memo m, int wx, int wz, int seaLevel) {
        Area area = area(m, wx, wz);
        int at = (wz & 15) << 4 | wx & 15;
        float h = area.heights[at];
        if (h == h) return h;
        double[] climate = climateAt(wx, wz);
        TerraArctic.Site site = arcticAt(wx, wz);
        h = TerraTerrain.computeHeightF(terrainNoise, continents, wx, wz, seaLevel, flatness(wx, wz), lowland(wx, wz), flooded(wx, wz), terraced(wx, wz), dunes(wx, wz), climate[0], climate[1], site);
        if (site != null) h = arctic.height(site, wx, wz, h, seaLevel);
        TerraAcidicPlain.Site island = acidicAt(wx, wz);
        if (island != null) h = acidic.height(island, wx, wz, h, seaLevel);
        TerraIslands.Site isle = islandAt(wx, wz);
        if (isle != null) h = islands.height(isle, wx, wz, h, seaLevel);
        area.heights[at] = h;
        return h;
    }

    /** The hot springs of the current seed. */
    TerraHotSprings hotSprings() {
        ensureInitialized();
        return springs;
    }

    /** The water level over a column of a hot spring, or {@code Integer.MIN_VALUE} where there is none. */
    int springWaterAt(int wx, int wz, int seaLevel) {
        return hotSprings.isEmpty() ? Integer.MIN_VALUE : hotSprings().waterAt(wx, wz, seaLevel);
    }

    /** {@link #caveRoof}, behind the walls of the Highland Savanna the whole wall, and under a hot spring at least as much rock as keeps its water in. */
    int wholeRoof(int wx, int wz, int groundY, List<StructureTerrainBlender.FootprintRegion> regions) {
        int roof = Math.max(caveRoof(wx, wz, groundY, regions), wallRoof(wx, wz, groundY));
        return springsReach(wx, wz, 1, 1, CAVE_SEA_LEVEL) ? Math.max(roof, TerraHotSprings.ROOF) : roof;
    }

    /** How thick the rock behind a wall of the Highland Savanna stays, and the highest wall a cave may still open in. */
    private static final int WALL_ROCK = 4, LOW_WALL = 3;

    /**
     * How many blocks under the ground of a Highland Savanna column no cave may open: down past the foot of a wall that stands within {@link #WALL_ROCK} blocks, so
     * the walls are whole and no cave shows as a dark hole in them. 0 away from walls, where a cave may come up through the grass as anywhere.
     */
    private int wallRoof(int wx, int wz, int groundY) {
        if (TerraTerrain.highlandMask(terrainNoise, wx, wz, climateAt(wx, wz)[0]) <= 0.3f) return 0;
        int low = groundY;
        for (int dx = -WALL_ROCK; dx <= WALL_ROCK; dx += 2) {
            for (int dz = -WALL_ROCK; dz <= WALL_ROCK; dz += 2) low = Math.min(low, heightAt(wx + dx, wz + dz, CAVE_SEA_LEVEL));
        }
        return groundY - low > LOW_WALL ? groundY - low + 2 : 0;
    }

    /** Whether the Highland Savanna reaches into a chunk. Looks at nine places of it and a little beyond the edge of the region, which is far smoother than that. */
    boolean highlandReaches(int x0, int z0) {
        ensureInitialized();
        for (int dx = 0; dx <= 16; dx += 8) {
            for (int dz = 0; dz <= 16; dz += 8) {
                if (TerraTerrain.highlandRegion(terrainNoise, x0 + dx, z0 + dz) > TerraTerrain.HIGHLAND_EDGE0
                        && TerraTerrain.highlandClimate(climateAt(x0 + dx, z0 + dz)[0]) > 0.0f) return true;
            }
        }
        return false;
    }

    /** Whether a hot spring reaches into an area. */
    boolean springsReach(int x0, int z0, int width, int depth, int seaLevel) {
        return hotSprings.isPresent() && hotSprings().reachInto(x0, z0, width, depth, seaLevel);
    }

    /**
     * The ground height of a column before rounding ({@link TerraTerrain#computeHeightF}); {@link #heightAt} is its {@code Math.round}. The
     * smooth snow and sand layers read the fraction. Always the CPU function (the GPU path only returns whole blocks), memoised per thread.
     */
    public float heightFAt(int wx, int wz, int seaLevel) {
        ensureInitialized();
        Memo m = this.memo();
        if (m.sea != seaLevel) m.reset(this.memoGeneration, seaLevel);
        long key = Memo.key(wx, wz);
        int slot = Memo.slot(wx, wz);
        if (m.fKeys[slot] == key) return m.fVals[slot];
        float h = groundHeight(m, wx, wz, seaLevel);
        m.fKeys[slot] = key;
        m.fVals[slot] = h;
        return h;
    }

    /** {@link #heightFAt} without the hills of rock ({@link TerraRockHills}), which are placed by it. */
    float naturalHeightFAt(int wx, int wz, int seaLevel) {
        ensureInitialized();
        Memo m = this.memo();
        if (m.sea != seaLevel) m.reset(this.memoGeneration, seaLevel);
        return bareHeight(m, wx, wz, seaLevel);
    }

    int naturalHeightAt(int wx, int wz, int seaLevel) {
        return Math.round(naturalHeightFAt(wx, wz, seaLevel));
    }

    private final java.util.concurrent.ConcurrentHashMap<Long, TerraRockHills.Hill> rockHills = new java.util.concurrent.ConcurrentHashMap<>();

    /** The hill of rock of a cell, made once for the current seed; its radius is 0 where there is none. */
    TerraRockHills.Hill rockHill(int cx, int cz, int seaLevel) {
        long key = Memo.key(cx, cz);
        TerraRockHills.Hill hill = this.rockHills.get(key);
        if (hill == null) {
            hill = TerraRockHills.hillOfCell(this, this.activeSeed, cx, cz, seaLevel); // not inside computeIfAbsent: it reads heights and biomes of this source
            if (this.rockHills.size() > 60_000) this.rockHills.clear();
            this.rockHills.put(key, hill);
        }
        return hill;
    }

    /** Whether a hill of rock raises the column (the kernels do not know them). */
    boolean onRockHill(int wx, int wz, int seaLevel) {
        return rockLift(this.memo(), wx, wz, seaLevel) > 0.0f;
    }

    /** What a hill of rock adds to the ground of a column. */
    private float rockLift(Memo m, int wx, int wz, int seaLevel) {
        int cx = Math.floorDiv(wx, TerraRockHills.CELL), cz = Math.floorDiv(wz, TerraRockHills.CELL);
        TerraRockHills.Hill hill = m.hill;
        if (hill == null || m.hillX != cx || m.hillZ != cz) {
            m.hill = hill = this.rockHill(cx, cz, seaLevel);
            m.hillX = cx;
            m.hillZ = cz;
        }
        return hill.radius() == 0.0f ? 0.0f : hill.lift(this.terrainNoise, wx, wz);
    }

    /**
     * The noise the climate is made of only reaches about -0.5..0.55 in temperature and -0.7..0.7 in rain, but every threshold and every biome's own
     * climate (the tables below, the bands -0.40, -0.15, 0.14, 0.38) is written for the full -1..1 range. Measured with the unstretched values: only
     * 1% of the map was hot (temp >= 0.38) and 0.5% snowy, so jungle, desert, snowy taiga and the like almost never appeared. Stretching spreads the
     * climate over the range the tables expect.
     */
    private static final double TEMP_STRETCH = 1.6;
    private static final double RAIN_STRETCH = 1.5;
    /** How much drier the dry belts are, and the temperatures over which they fade in (none in temperate country, full from warm on). */
    static final double DRY_BELT = 0.32, DRY_BELT_WARM0 = 0.12, DRY_BELT_WARM1 = 0.32;

    /**
     * Desert climate: hot and dry, or (the dry end of a Whittaker diagram) warm and very dry. The rain limit falls from -0.05 at the hot band
     * (0.38) to -0.23 at 0.26, so a desert fades through scrub and savanna into wetter country instead of ending at a line.
     */
    static boolean aridClimate(double temp, double rain) {
        if (temp >= 0.38) return rain < -0.05;
        return temp >= 0.26 && rain < -0.05 - (0.38 - temp) * 1.5;
    }

    /** Inside the arid pool the BOP and other desert-like biomes take the cells where this detail noise (0..1) is higher; desert keeps the rest. */
    private static final double ARID_POOL_DETAIL = 0.55;
    /** how far (in climate units) the regional flavour axis shifts the climate a pool pick fits against */
    private static final double FLAVOUR_TEMP = 0.16, FLAVOUR_RAIN = 0.50;

    /** For the GPU climate kernel: the Perlin noise the climate is made of ({@link com.ashfall.terrain.gpu.GpuClimate}). */
    public PerlinNoise gpuClimateNoise() {
        ensureInitialized();
        return (PerlinNoise) climateNoise;
    }

    /** For the GPU climate kernel: biomeOffsetX, biomeOffsetZ, scale, temperature and rain stretch, dry belt strength, warm band start and end. */
    public static double[] gpuClimateParams() {
        return new double[] { TerraConfig.biomeOffsetX, TerraConfig.biomeOffsetZ, Math.max(0.25, TerraConfig.biomeSizeMultiplier), TEMP_STRETCH, RAIN_STRETCH,
                DRY_BELT, DRY_BELT_WARM0, DRY_BELT_WARM1 };
    }

    /** The biomes the pick names directly, in the order of the kernel's NOV_SLOT_ defines. */
    public static final String[] GPU_SLOT_NAMES = {"OCEAN", "DEEP_OCEAN", "FROZEN_OCEAN", "WARM_OCEAN", "LUKEWARM_OCEAN", "COLD_OCEAN", "DEEP_LUKEWARM_OCEAN",
            "DEEP_COLD_OCEAN", "DEEP_FROZEN_OCEAN", "BEACH", "SNOWY_BEACH", "STONY_SHORE", "RIVER", "FROZEN_RIVER", "SNOWY_PLAINS", "ICE_SPIKES", "SNOWY_TAIGA",
            "HOT_SPRINGS", "TAIGA", "OLD_GROWTH_PINE_TAIGA", "PLAINS", "SUNFLOWER_PLAINS", "MEADOW", "FOREST", "BIRCH_FOREST", "DARK_FOREST", "SAVANNA", "WINDSWEPT_SAVANNA",
            "DESERT", "HIGHLAND_SAVANNA", "JUNGLE", "SPARSE_JUNGLE", "SWAMP", "MANGROVE_SWAMP", "JAGGED_PEAKS", "STONY_PEAKS",
            "WINDSWEPT_HILLS", "EMERALD_MOUNTAINS", "ROCKY_RIDGES", "BOP_GRAVEL_BEACH", "BOP_DUNE_BEACH", "BOP_MUSKEG", "BOP_CONIFEROUS_FOREST", "BASALT_COAST",
            "BREAKAWAY_OCEAN", "ARCTIC_SERENE", "RUBY_RANGES", "SAND_SWEPT_SAVANNA"};

    /** The biome palette and the tables of the GPU biome pick ({@code biome_tree.cl}); the kernel returns indices into {@link #palette()}. */
    public record GpuBiomeData(List<Holder<Biome>> palette, com.ashfall.terrain.gpu.GpuBiomeTables tables) {}

    /** Builds the tables for the current config (the pools depend on the BOP and Terralith switches). Call again after a config change. */
    public GpuBiomeData gpuBiomeData() {
        ensureInitialized();
        boolean useBop = TerraConfig.enableBiomesOPlentyIntegration;
        boolean useTerra = TerraConfig.enableTerralithIntegration;
        java.util.Map<String, Holder<Biome>> named = new java.util.HashMap<>();
        named.put("OCEAN", ocean); named.put("DEEP_OCEAN", deepOcean); named.put("FROZEN_OCEAN", frozenOcean); named.put("WARM_OCEAN", warmOcean);
        named.put("LUKEWARM_OCEAN", lukewarmOcean); named.put("COLD_OCEAN", coldOcean); named.put("DEEP_LUKEWARM_OCEAN", deepLukewarmOcean);
        named.put("DEEP_COLD_OCEAN", deepColdOcean); named.put("DEEP_FROZEN_OCEAN", deepFrozenOcean); named.put("BEACH", beach);
        named.put("SNOWY_BEACH", snowyBeach); named.put("STONY_SHORE", stonyShore); named.put("RIVER", river); named.put("FROZEN_RIVER", frozenRiver);
        named.put("SNOWY_PLAINS", snowyPlains); named.put("ICE_SPIKES", iceSpikes); named.put("SNOWY_TAIGA", snowyTaiga); named.put("TAIGA", taiga);
        named.put("OLD_GROWTH_PINE_TAIGA", oldGrowthPineTaiga); named.put("PLAINS", plains); named.put("SUNFLOWER_PLAINS", sunflowerPlains);
        named.put("MEADOW", meadow); named.put("FOREST", forest); named.put("BIRCH_FOREST", birchForest); named.put("DARK_FOREST", darkForest);
        named.put("SAVANNA", savanna); named.put("WINDSWEPT_SAVANNA", windsweptSavanna); named.put("DESERT", desert);
        named.put("HIGHLAND_SAVANNA", highlandSavanna); named.put("JUNGLE", jungle);
        named.put("SPARSE_JUNGLE", sparseJungle); named.put("SWAMP", swamp); named.put("MANGROVE_SWAMP", mangroveSwamp); named.put("JAGGED_PEAKS", jaggedPeaks);
        named.put("STONY_PEAKS", stonyPeaks); named.put("WINDSWEPT_HILLS", windsweptHills);
        hotSprings.ifPresent(h -> named.put("HOT_SPRINGS", h));
        emeraldMountains.ifPresent(h -> named.put("EMERALD_MOUNTAINS", h));
        rubyRanges.ifPresent(h -> named.put("RUBY_RANGES", h));
        sandSwept.ifPresent(h -> named.put("SAND_SWEPT_SAVANNA", h));
        rockyRidges.ifPresent(h -> named.put("ROCKY_RIDGES", h));
        basaltCoast.ifPresent(h -> named.put("BASALT_COAST", h));
        breakawayOcean.ifPresent(h -> named.put("BREAKAWAY_OCEAN", h));
        arcticSerene.ifPresent(h -> named.put("ARCTIC_SERENE", h));
        bopGravelBeach.ifPresent(h -> named.put("BOP_GRAVEL_BEACH", h));
        bopDuneBeach.ifPresent(h -> named.put("BOP_DUNE_BEACH", h));
        bopMuskeg.ifPresent(h -> named.put("BOP_MUSKEG", h));
        bopConiferousForest.ifPresent(h -> named.put("BOP_CONIFEROUS_FOREST", h));

        java.util.LinkedHashMap<Holder<Biome>, Integer> palette = new java.util.LinkedHashMap<>();
        int[] slots = new int[GPU_SLOT_NAMES.length];
        for (int i = 0; i < slots.length; i++) {
            Holder<Biome> h = named.get(GPU_SLOT_NAMES[i]);
            slots[i] = h == null ? -1 : palette.computeIfAbsent(h, k -> palette.size());
        }
        // the pools in the kernel's NOV_POOL_ order: arid, savanna, hot wet, swamp, temperate, cold, snow, mountain, rare
        List<List<Holder<Biome>>> pools = List.of(pool(useBop, useTerra, aridBopSand, aridTerraSand, aridBoth, aridNoMod), pool(useBop, useTerra, savannaBopSand, savannaTerraSand, savannaBoth, savannaNoMod),
                pool(useBop, useTerra, bopHotWetBiomes, terraHotWet, hotWetBoth), pool(useBop, useTerra, bopSwampBiomes, terraSwamp, swampBoth),
                pool(useBop, useTerra, temperateBop, temperateTerra, temperateBoth), pool(useBop, useTerra, bopColdBiomes, terraCold, coldBoth),
                pool(useBop, useTerra, bopSnowBiomes, terraSnow, snowBoth), pool(useBop, useTerra, bopMountainBiomes, terraMountain, mountainBoth), rareLandBiomes);
        int total = 0;
        for (List<Holder<Biome>> p : pools) total += p.size();
        int[] poolStart = new int[pools.size() + 1];
        int[] entIdx = new int[total], entFlags = new int[total];
        float[] entT = new float[total], entR = new float[total];
        int e = 0;
        for (int k = 0; k < pools.size(); k++) {
            poolStart[k] = e;
            for (Holder<Biome> h : pools.get(k)) {
                Fit f = fit(h);
                entIdx[e] = palette.computeIfAbsent(h, x -> palette.size());
                entFlags[e] = (f.climate() != null ? 1 : 0) | (f.hillOnly() ? 2 : 0);
                if (f.climate() != null) {
                    entT[e] = f.climate()[0];
                    entR[e] = f.climate()[1];
                }
                e++;
            }
        }
        poolStart[pools.size()] = e;
        List<Holder<Biome>> list = new ArrayList<>(palette.keySet());
        int[] rareOk = new int[Math.max(1, list.size())];
        for (int i = 0; i < list.size(); i++) rareOk[i] = (rareCandidate(list.get(i)) ? 1 : 0) | (isSpruceForest(list.get(i)) ? 2 : 0);
        return new GpuBiomeData(list, new com.ashfall.terrain.gpu.GpuBiomeTables(slots, poolStart, entIdx, entT, entR, entFlags, rareOk, continental && continents != null));
    }

    /** For the GPU biome pick: the terrain noise the pick reads. */
    public OpenSimplexNoise gpuTerrainNoise() {
        ensureInitialized();
        return (OpenSimplexNoise) terrainNoise;
    }

    /** For the GPU biome pick: the continent field (null in a world without continents). */
    public ContinentalNoise gpuContinents() {
        ensureInitialized();
        return continents;
    }

    /** For the GPU biome pick: the biome cell noise ({@link com.ashfall.terrain.gpu.GpuBiomePick}). */
    public CellNoise gpuBiomeCell() {
        ensureInitialized();
        return biomeCell;
    }

    /** For the GPU biome pick: the (cos, sin) pairs of the cell rounding ring, flattened. */
    public static double[] gpuCellRing() {
        double[] flat = new double[CELL_RING.length * 2];
        for (int i = 0; i < CELL_RING.length; i++) {
            flat[i * 2] = CELL_RING[i][0];
            flat[i * 2 + 1] = CELL_RING[i][1];
        }
        return flat;
    }

    /** For the GPU biome pick: the cell jitter, cell size factor, rounding radius and the biome size scale. */
    public double[] gpuCellParams() {
        ensureInitialized();
        return new double[] { biomeCell.getJitter(), CELL_SIZE_FACTOR, CELL_ROUND_RADIUS, Math.max(0.25, TerraConfig.biomeSizeMultiplier) };
    }

    /** test hook: the noise inputs of the biome pick at a warped position (see {@link #pickInputs}) */
    public double[] pickInputsForTest(double wbx, double wbz) {
        ensureInitialized();
        return pickInputs(wbx, wbz, Math.max(0.25, TerraConfig.biomeSizeMultiplier));
    }

    private double[] computeClimate(int blockX, int blockZ) {
        double[] climate = naturalClimate(blockX, blockZ);
        if (arctic != null) climate[0] = arctic.cool(blockX, blockZ, climate[0]);
        return climate;
    }

    /** The landmass of the Arctic whose surroundings a column lies in, or null (nearly everywhere). */
    TerraArctic.Site arcticAt(int blockX, int blockZ) {
        ensureInitialized();
        return arctic == null ? null : arctic.at(blockX, blockZ);
    }

    /** What the Arctic's map holds at a column (never null where {@link #arcticAt} is not). */
    TerraArctic.Ground arcticGround(TerraArctic.Site site, int blockX, int blockZ) {
        return arctic.ground(site, blockX, blockZ, new TerraArctic.Ground());
    }

    /** Whether a column is land of the Arctic. */
    public boolean isArcticLand(int blockX, int blockZ) {
        TerraArctic.Site site = arcticAt(blockX, blockZ);
        return site != null && site.distance(blockX, blockZ) < TerraArctic.LAND_RADIUS && arcticGround(site, blockX, blockZ).land();
    }

    /**
     * Whether a place lies in the Arctic itself: its landmass, or the sea close around it, from which all ordinary land has withdrawn. The rules for rivers,
     * ponds, islands and mountains read the ordinary terrain's noise, which has no meaning here.
     */
    public boolean inArctic(int blockX, int blockZ) {
        TerraArctic.Site site = arcticAt(blockX, blockZ);
        return site != null && site.distance(blockX, blockZ) < TerraArctic.LAND_RADIUS;
    }

    /** The Acidic Plain whose surroundings a column lies in, or null (nearly everywhere). */
    TerraAcidicPlain.Site acidicAt(int blockX, int blockZ) {
        ensureInitialized();
        return acidic == null ? null : acidic.at(blockX, blockZ);
    }

    /** What the Acidic Plain is at a column. One object per thread: read it before asking for another column. */
    TerraAcidicPlain.Ground acidicGround(TerraAcidicPlain.Site site, int blockX, int blockZ) {
        return acidic.ground(site, blockX, blockZ);
    }

    /** The island of the open sea whose surroundings a column lies in, or null. */
    TerraIslands.Site islandAt(int blockX, int blockZ) {
        ensureInitialized();
        return islands == null ? null : islands.at(blockX, blockZ);
    }

    /** What an island of the open sea is at a column. One object per thread: read it before asking for another column. */
    TerraIslands.Ground islandGround(TerraIslands.Site site, int blockX, int blockZ) {
        return islands.ground(site, blockX, blockZ);
    }

    /** The islands of the open sea of the current seed, or null when there are none. */
    TerraIslands seaIslands() {
        ensureInitialized();
        return islands;
    }

    /** Whether a place lies on an Acidic Plain or close to its shore. */
    public boolean inAcidicPlain(int blockX, int blockZ) {
        TerraAcidicPlain.Site site = acidicAt(blockX, blockZ);
        return site != null && site.distance(blockX, blockZ) < TerraAcidicPlain.LAND_RADIUS + 40.0f;
    }

    /** The middle of the Acidic Plain nearest to a place, or null when there is none within {@code cells} cells of {@link TerraAcidicPlain#CELL} blocks. */
    public int[] nearestAcidicPlain(int blockX, int blockZ, int cells) {
        ensureInitialized();
        return acidic == null ? null : acidic.nearest(blockX, blockZ, cells);
    }

    /** Whether a place belongs to a landmass with rules of its own ({@link #inArctic}, {@link #inAcidicPlain}): no ordinary rivers, ponds, trees or plants. */
    public boolean onOwnLand(int blockX, int blockZ) {
        return inArctic(blockX, blockZ) || inAcidicPlain(blockX, blockZ);
    }

    /** Whether the Arctic, an Acidic Plain or an island of the open sea changes any column of an area: the GPU kernels do not know them, the CPU computes such an area. */
    boolean ownLandReaches(int x0, int z0, int width, int height) {
        ensureInitialized();
        return arctic != null && arctic.reaches(x0, z0, width, height) || acidic != null && acidic.reaches(x0, z0, width, height)
                || islands != null && islands.reaches(x0, z0, width, height);
    }

    /**
     * How many blocks under the ground of a column no cave may open: under village pieces ({@link StructureTerrainBlender#caveRoofDepth}), and under the
     * snow fields and coasts of the Arctic and the terraces of the Acidic Plain, which roll on unbroken but for a few places.
     *
     * @param groundY the ground after the structure blend
     * @param regions the structure foundations around, null or empty when there are none
     */
    int caveRoof(int blockX, int blockZ, int groundY, List<StructureTerrainBlender.FootprintRegion> regions) {
        if (isArcticLand(blockX, blockZ) && terrainNoise.noise2(blockX / 170.0f + 307.0f, blockZ / 170.0f - 129.0f) < 0.48f) return StructureTerrainBlender.STRUCTURE_CAVE_ROOF;
        if (inAcidicPlain(blockX, blockZ) && terrainNoise.noise2(blockX / 170.0f - 91.0f, blockZ / 170.0f + 43.0f) < 0.48f) return StructureTerrainBlender.STRUCTURE_CAVE_ROOF;
        return StructureTerrainBlender.caveRoofDepth(blockX, blockZ, groundY, regions);
    }

    /** The centre of the landmass of the Arctic nearest to a place, or null when there is none within {@code cells} cells of {@link TerraArctic#CELL} blocks. */
    public int[] nearestArctic(int blockX, int blockZ, int cells) {
        ensureInitialized();
        return arctic == null ? null : arctic.nearest(blockX, blockZ, cells);
    }

    /** The climate before the Arctic chills it: temperature, rain and the warped position. */
    private double[] naturalClimate(int blockX, int blockZ) {
        double bx = blockX + TerraConfig.biomeOffsetX;
        double bz = blockZ + TerraConfig.biomeOffsetZ;

        double scale = Math.max(0.25, TerraConfig.biomeSizeMultiplier);
        // Gentle domain warp + subtle edge dither so biome boundaries meander without folding temperature bands
        double warpMacroX = climateNoise.noise2((float) (bx / (520.0 * scale) + 17.3), (float) (bz / (520.0 * scale) - 41.7)) * (75.0 * scale);
        double warpMacroZ = climateNoise.noise2((float) (bx / (520.0 * scale) - 89.1), (float) (bz / (520.0 * scale) + 63.2)) * (75.0 * scale);
        double warpMicroX = climateNoise.noise2((float) (bx / 64.0 + 301.0), (float) (bz / 64.0 - 117.0)) * 10.0;
        double warpMicroZ = climateNoise.noise2((float) (bx / 64.0 - 219.0), (float) (bz / 64.0 + 409.0)) * 10.0;
        double wbx = bx + warpMacroX + warpMicroX;
        double wbz = bz + warpMacroZ + warpMicroZ;

        double tempMacro = climateNoise.noise2((float) (wbx / (1250.0 * scale)), (float) (wbz / (1250.0 * scale)));
        double tempMid = climateNoise.noise2((float) ((wbx + 713.0) / (460.0 * scale)), (float) ((wbz - 391.0) / (460.0 * scale)));
        // No fine dither on the climate: it flipped the biome back and forth over a few blocks at every band edge and made specks
        // far smaller than the minimum biome size. The 64 block micro warp above still makes the borders meander.
        double temp = (tempMacro * 0.78 + tempMid * 0.22) * TEMP_STRETCH;
        double rain = climateNoise.noise2((float) ((wbx + 12345.0) / (850.0 * scale)), (float) ((wbz - 54321.0) / (850.0 * scale))) * RAIN_STRETCH;
        // Dry belts: about half of the warm and hot country lies in a belt of its own noise where the rain is lower, the way the subtropical
        // deserts lie in dry belts. Without them the rain noise was as wet as dry in the heat and deserts (hot AND dry) almost never came up:
        // Janne (2026-12-17) found basically no desert. The other half keeps its jungles and wet savannas. Cold and temperate climates are untouched.
        double warm = smooth((float) DRY_BELT_WARM0, (float) DRY_BELT_WARM1, (float) temp);
        if (warm > 0.0) {
            double belt = smooth(-0.25f, 0.35f, climateNoise.noise2((float) ((wbx - 7717.0) / (900.0 * scale)), (float) ((wbz + 3301.0) / (900.0 * scale))));
            rain = Math.max(-1.0, rain - DRY_BELT * warm * belt);
        }
        return new double[] {temp, rain, wbx, wbz};
    }

    /**
     * The surface biome of a column, memoised per thread: a chunk's biome container asks for the same 16 columns at every height, and the
     * surface rules, features and SeedGen ask again, so without this one column's biome was worked out dozens of times.
     */
    public Holder<Biome> getBiomeAtBlock(int blockX, int blockZ) {
        return standing(pickedBiomeAt(blockX, blockZ));
    }

    /** The biome the pools gave a column, which may be one that only 1.20.1 had ({@link #STAND_INS}): the shape of the land and its rocks follow it, everything else the one that stands there. */
    Holder<Biome> pickedBiomeAt(int blockX, int blockZ) {
        ensureInitialized();
        Memo m = this.memo();
        long key = Memo.key(blockX, blockZ);
        int slot = Memo.slot(blockX, blockZ);
        if (m.bKeys[slot] == key) return m.bVals[slot];
        Holder<Biome> biome = null;
        Holder<Biome>[] tile = m.tile;
        if (tile != null) {
            int dx = blockX - m.tileX0, dz = blockZ - m.tileZ0;
            if (dx >= 0 && dz >= 0 && dx < m.tileW && dz < m.tileH) biome = tile[dz * m.tileW + dx];
        }
        if (biome == null) {
            Area area = area(m, blockX, blockZ);
            int at = (blockZ & 15) << 4 | blockX & 15;
            biome = area.biomes[at];
            if (biome == null) area.biomes[at] = biome = computeBiome(blockX, blockZ);
        }
        m.bKeys[slot] = key;
        m.bVals[slot] = biome;
        return biome;
    }

    private static final String[] RARE_EXCLUDED = {"swamp", "mangrove", "desert", "badlands", "ice", "peaks", "jungle", "river", "ocean", "beach", "shore", "rocky",
            "bog", "marsh", "wetland", "floodplain", "wasteland", "crag", "highland", "moor", "cliffs", "tropics", "rainforest", "spikes", "sand_swept"};

    /** an ordinary land biome (with a climate of its own, not water, coast, wetland, desert, ice or mountain) that a rare patch may replace */
    private static boolean rareCandidate(Holder<Biome> picked) {
        String id = picked.unwrapKey().map(k -> k.identifier().toString()).orElse("");
        if (!BIOME_CLIMATE.containsKey(id)) return false;
        String path = id.substring(id.indexOf(':') + 1);
        for (String bad : RARE_EXCLUDED) {
            if (path.contains(bad)) return false;
        }
        return true;
    }

    /** patches of the rare land biomes are about 250 to 450 blocks across and cover about a tenth of the ordinary land */
    private static final float RARE_PATCH_MIN = 0.50f;

    /**
     * Special patches: where a slow noise is high, an ordinary land biome (a plain, forest, meadow, taiga, grassland of the pool pick) is replaced
     * by one of the rare biomes (flower forest, cherry grove, mystic grove, lavender field, ...) that fits the true climate. Water, coast, rivers,
     * wetlands, deserts, ice and mountain biomes are never replaced, and hill-only biomes are not in the rare list, so the terrain shape and
     * the flatness blend do not change. Pure function of position (SeedGen shares it).
     */
    private Holder<Biome> rarePatch(int blockX, int blockZ, Holder<Biome> picked) {
        if (rareLandBiomes.isEmpty()) return picked;
        if (!rareCandidate(picked)) return picked;
        float n = climateNoise.noise2((float) (blockX / 300.0 + 611.0), (float) (blockZ / 300.0 - 288.0)) * 0.8f
                + climateNoise.noise2((float) (blockX / 100.0 - 19.0), (float) (blockZ / 100.0 + 73.0)) * 0.2f;
        if (n < RARE_PATCH_MIN) return picked;
        double[] c = climateAt(blockX, blockZ);
        // one biome per patch: the patch's own noise value picks, so a patch is not a mix
        double t = clamp01((climateNoise.noise2((float) (blockX / 300.0 + 31.0), (float) (blockZ / 300.0 + 8.0)) + 1.0) * 0.5);
        Holder<Biome> rare = pickByClimate(rareLandBiomes, c[0], c[1], t, false);
        return fitsClimate(rare, c[0], c[1], false) ? rare : picked;
    }

    /** The spruce, fir and pine forests of the cold country and the alpine land they stand in: the only biomes a hot springs patch may lie in. */
    private static final Set<String> SPRUCE_FORESTS = Set.of("minecraft:taiga", "minecraft:old_growth_pine_taiga", "minecraft:old_growth_spruce_taiga",
            "biomesoplenty:coniferous_forest", "biomesoplenty:fir_clearing", "environmental:pine_barrens", "environmental:old_growth_pine_barrens",
            "environmental:pine_slopes", "minecraft:windswept_forest", "minecraft:windswept_hills",
            "biomesoplenty:highland", "biomesoplenty:crag");

    private static boolean isSpruceForest(Holder<Biome> h) {
        return h.unwrapKey().map(k -> SPRUCE_FORESTS.contains(k.identifier().toString())).orElse(false);
    }

    /** Hot springs patches: where the patch noise is above this, and only this near (blocks) to a mountain (mask above the second value). */
    static final float SPRINGS_PATCH_MIN = -0.12f, SPRINGS_ALPINE_MASK = 0.15f;
    static final int SPRINGS_ALPINE_REACH = 320;
    /** Bare alpine land also turns up in milder country, where no spruce grows for a kilometre: a patch needs a climate colder than this. */
    static final double SPRINGS_MAX_TEMP = -0.1;

    /**
     * Hot Springs: patches of a few hundred blocks inside a spruce forest that lies at the foot of a mountain range. Pure function of position;
     * mirrored in biome_tree.cl.
     */
    private boolean hotSpringPatch(int blockX, int blockZ) {
        float n = climateNoise.noise2((float) (blockX / 640.0 - 733.0), (float) (blockZ / 640.0 + 519.0)) * 0.85f
                + climateNoise.noise2((float) (blockX / 90.0 + 57.0), (float) (blockZ / 90.0 - 211.0)) * 0.15f;
        if (n < SPRINGS_PATCH_MIN) return false;
        int r = SPRINGS_ALPINE_REACH;
        return TerraTerrain.mountainMask(terrainNoise, blockX + r, blockZ) > SPRINGS_ALPINE_MASK
                || TerraTerrain.mountainMask(terrainNoise, blockX - r, blockZ) > SPRINGS_ALPINE_MASK
                || TerraTerrain.mountainMask(terrainNoise, blockX, blockZ + r) > SPRINGS_ALPINE_MASK
                || TerraTerrain.mountainMask(terrainNoise, blockX, blockZ - r) > SPRINGS_ALPINE_MASK;
    }

    private Holder<Biome> computeBiome(int blockX, int blockZ) {
        Holder<Biome> picked = rarePatch(blockX, blockZ, computeBiomeUnshrunk(blockX, blockZ));
        if (hotSprings.isPresent() && isSpruceForest(picked)
                && climateAt(blockX + borderFadeX(blockX, blockZ), blockZ + borderFadeZ(blockX, blockZ))[0] < SPRINGS_MAX_TEMP && hotSpringPatch(blockX, blockZ)) return hotSprings.get();
        // Ice spikes patches are about half as big: a mask of its own keeps roughly half the area and cuts the rest of each patch to snowy
        // plains, so no other biome changes. Pure function of position, so SeedGen (which shares this source) agrees.
        if (picked == iceSpikes) {
            double s = Math.max(0.25, TerraConfig.biomeSizeMultiplier);
            if (terrainNoise.noise2((float) (blockX / (150.0 * s) + 131.0), (float) (blockZ / (150.0 * s) - 57.0)) < 0.05f) {
                return snowyPlains;
            }
        }
        // Muskeg (bare snow with dead trees) is rare and small: only the cores of a few patches stay muskeg (the mask keeps about a sixth of
        // the area the climate pick gives it), everywhere else the same ground is coniferous (fir) forest. Pure function of position, so SeedGen agrees.
        if (bopMuskeg.isPresent() && picked == bopMuskeg.get()) {
            double s = Math.max(0.25, TerraConfig.biomeSizeMultiplier);
            if (terrainNoise.noise2((float) (blockX / (110.0 * s) + 77.0), (float) (blockZ / (110.0 * s) - 203.0)) < MUSKEG_MASK_MIN) {
                return bopConiferousForest.orElse(taiga);
            }
        }
        return picked;
    }

    /**
     * Sea that belongs to a rocky coast (call where the Rocky Ridges strength is above 0.5): a feathered strip of 8 to 36 blocks along the shore,
     * so its coves and sounds carry the biome's water, and every skerry whose rock comes up to about the water line (the terrain's own
     * {@link TerraTerrain#rockyShore}), so an islet is Rocky Ridges with its pines and granite, not a stray patch of ocean.
     */
    private boolean rockyWater(int blockX, int blockZ, float coastDist) {
        float band = 44.0f + terrainNoise.noise2(blockX / 31.0f + 407.0f, blockZ / 31.0f - 91.0f) * 14.0f
                + terrainNoise.noise2(blockX / 9.0f - 33.0f, blockZ / 9.0f + 17.0f) * 4.0f;
        if (-coastDist < band) return true;
        return TerraTerrain.rockyShore(terrainNoise, blockX, blockZ, coastDist, 0) > -1.0f;
    }

    /** A biome cell is this many times 190 * size blocks wide (2x the old cells: Janne, 2026-12-16, "make each biome 2x bigger"). */
    static final double CELL_SIZE_FACTOR = 2.0;
    /** Rounding radius as a fraction of a cell: corners of a cell are cut by a majority vote over this ring (the blur-and-argmax of the shape study). */
    private static final double CELL_ROUND_RADIUS = 0.085;
    private static final double[][] CELL_RING = ring(16);

    private static double[][] ring(int n) {
        double[][] r = new double[n][2];
        for (int i = 0; i < n; i++) {
            double a = 2.0 * Math.PI * (i + 0.5) / n;
            r[i][0] = Math.cos(a);
            r[i][1] = Math.sin(a);
        }
        return r;
    }

    /**
     * The biome cell value (-1..1, constant inside a cell) at a warped position, with organic shapes instead of straight Voronoi edges: the
     * position is bent by a large smooth warp (about a quarter of a cell) and each corner is rounded by a majority vote of the cell ids on a ring
     * around the point (centre counts a quarter of the ring). Cells are {@link #CELL_SIZE_FACTOR} x 190 x size blocks wide, their points sit within 0.3 of the
     * cell centre, so no cell is narrower than about 0.4 of that (more than 1200 blocks at size 8, the minimum is 512 = 32 chunks).
     * Pure function of position (SeedGen shares it).
     */
    float roundedCellValue(double x, double z, double scale) {
        double cell = 190.0 * scale * CELL_SIZE_FACTOR;
        double wx = x + climateNoise.noise2((float) (x / (cell * 0.58) + 7.7), (float) (z / (cell * 0.58) - 3.1)) * (cell * 0.23);
        double wz = z + climateNoise.noise2((float) (x / (cell * 0.58) - 55.5), (float) (z / (cell * 0.58) + 21.9)) * (cell * 0.23);
        float centre = biomeCell.noise(wx / cell, wz / cell, 1.0);
        double rr = cell * CELL_ROUND_RADIUS;
        float best = centre;
        float bestW = 4.0f;
        float[] ids = new float[CELL_RING.length];
        float[] ws = new float[CELL_RING.length];
        int n = 0;
        for (double[] d : CELL_RING) {
            float v = biomeCell.noise((wx + d[0] * rr) / cell, (wz + d[1] * rr) / cell, 1.0);
            int k = 0;
            while (k < n && ids[k] != v) k++;
            if (k == n) {
                ids[n] = v;
                ws[n] = 0;
                n++;
            }
            ws[k] += 1.0f;
        }
        for (int k = 0; k < n; k++) {
            float w = ws[k] + (ids[k] == centre ? 4.0f : 0.0f);
            if (w > bestW) {
                bestW = w;
                best = ids[k];
            }
        }
        return best;
    }

    /** Muskeg survives where this mask noise (-1..1) exceeds the value: about 15 to 20 percent of the climate pick's area. */
    private static final float MUSKEG_MASK_MIN = 0.45f;

    /**
     * The noise inputs of the biome pick at a warped climate position: {detail, subDetail, flavT, flavR, tPick}. One definition for the CPU pick
     * ({@link #computeBiomeUnshrunk}) and the parity test of the GPU kernel ({@code biome_pick.cl}).
     */
    double[] pickInputs(double wbx, double wbz, double scale) {
        // the cell noise returns -1..1 (it used to be clamped, which made half of all cells 0 and the first biome of every pool far too common)
        // Cell borders (where the pick of a pool changes) get a ragged edge of about 14 blocks at a 24 block scale, so a border is not a smooth
        // curve; the cell value is constant inside a cell, so only the borders move (RTF's border displacement).
        double edgeX = (climateNoise.noise2((float) (wbx / 24.0 + 41.0), (float) (wbz / 24.0 - 73.0)) * 0.75
                + climateNoise.noise2((float) (wbx / 9.0 - 5.0), (float) (wbz / 9.0 + 19.0)) * 0.25) * 14.0;
        double edgeZ = (climateNoise.noise2((float) (wbx / 24.0 - 97.0), (float) (wbz / 24.0 + 13.0)) * 0.75
                + climateNoise.noise2((float) (wbx / 9.0 + 29.0), (float) (wbz / 9.0 - 61.0)) * 0.25) * 14.0;
        double detail = clamp01((roundedCellValue(wbx + edgeX, wbz + edgeZ, scale) + 1.0) * 0.5);
        double subDetail = clamp01((climateNoise.noise2((float) (wbx / (170.0 * scale)), (float) (wbz / (170.0 * scale))) + 1.0) * 0.5);
        // Regional flavour: a mid-scale axis (700 to 1100 blocks) nudges the climate that the pick FROM A POOL fits against, so neighbouring regions of
        // one climate band draw different biomes from the pool (a cool band gets a dry, a wet and a cold-leaning region). The pool is still chosen
        // by the true temperature and rain, and terrain, snow lines and mountains read the true climate, so only the biome choice changes.
        double flavT = climateNoise.noise2((float) ((wbx + 4421.0) / 650.0), (float) ((wbz - 9137.0) / 650.0));
        double flavR = climateNoise.noise2((float) ((wbx - 2203.0) / 950.0), (float) ((wbz + 6329.0) / 950.0));
        // The cell value is one number for a whole cell (3000 blocks at size 8), so every pool pick in a cell was the same index. Mixing in a local
        // noise (patches of about 800 to 1500 blocks) makes the pick change inside a cell, so a walk through one cell crosses several of the pool's biomes.
        // The shift is stepped in five levels, not smooth: a smooth shift swept the pick across the whole pool several times, so every contour of
        // the noise became a border and the land filled with thin stripes of many biomes. Five levels give at most four borders per patch.
        double pickNoise = climateNoise.noise2((float) (wbx / 700.0 + 77.0), (float) (wbz / 700.0 - 29.0));
        double pickShift = 9.0 + Math.min(4.0, Math.floor((pickNoise + 1.0) * 2.5)) * 0.23;
        // a wrapped sum stays evenly spread over 0..1, so the first and the last biome of a pool still come up as often as the middle ones
        double tPick = clamp01(detail + pickShift - Math.floor(detail + pickShift));
        return new double[] {detail, subDetail, flavT, flavR, tPick};
    }

    /** The Acidic Plain and the sea its rivers colour, in three steps down to the water of the ocean it lies in; null where none of the red is left. */
    private Holder<Biome> acidicBiome(TerraAcidicPlain.Ground g) {
        if (g.inland > 0.0f || g.red > 0.68f) return acidicPlain.get();
        if (g.red > 0.38f) return acidicShallows.orElse(null);
        return g.red > 0.12f ? acidicDrift.orElse(null) : null;
    }

    /** The biome of the Arctic's land at a column, or null where its map has sea: the ice cap and everything above the snow line, or the bare tundra. */
    private Holder<Biome> arcticLand(TerraArctic.Site site, int blockX, int blockZ) {
        if (site.distance(blockX, blockZ) >= TerraArctic.LAND_RADIUS) return null;
        TerraArctic.Ground g = arcticGround(site, blockX, blockZ);
        if (!g.land()) return null;
        return TerraArctic.isIceCountry(terrainNoise, g, blockX, blockZ) ? theArctic.orElse(snowyPlains) : arcticTundra.orElse(snowyPlains);
    }

    /** Reach in blocks of the edge fade between inland biomes: a column's biome is picked at a place up to this far away (see {@link #computeBiomeUnshrunk}). */
    static final double BORDER_FADE = 44.0;

    /** The shift of a column's x for the biome pick: three scales of noise (40, 17 and 7 blocks) so the mixed zone is patchy and ragged. Mirrored in biome_tree.cl. */
    int borderFadeX(int x, int z) {
        double n = climateNoise.noise2((float) (x / 40.0 + 233.0), (float) (z / 40.0 - 61.0)) * 0.5
                + climateNoise.noise2((float) (x / 17.0 - 71.0), (float) (z / 17.0 + 137.0)) * 0.3
                + climateNoise.noise2((float) (x / 7.0 + 19.0), (float) (z / 7.0 - 307.0)) * 0.2;
        return (int) Math.floor(n * BORDER_FADE + 0.5);
    }

    /** The shift of a column's z for the biome pick (see {@link #borderFadeX}). */
    int borderFadeZ(int x, int z) {
        double n = climateNoise.noise2((float) (x / 40.0 - 149.0), (float) (z / 40.0 + 83.0)) * 0.5
                + climateNoise.noise2((float) (x / 17.0 + 211.0), (float) (z / 17.0 - 29.0)) * 0.3
                + climateNoise.noise2((float) (x / 7.0 - 113.0), (float) (z / 7.0 + 53.0)) * 0.2;
        return (int) Math.floor(n * BORDER_FADE + 0.5);
    }

    private Holder<Biome> computeBiomeUnshrunk(int blockX, int blockZ) {
        TerraAcidicPlain.Site island = acidicAt(blockX, blockZ);
        if (island != null) {
            TerraAcidicPlain.Ground g = acidicGround(island, blockX, blockZ);
            Holder<Biome> red = acidicBiome(g);
            // the red water ends at the coast of any other land
            if (red != null && (g.inland > 0.0f || TerraTerrain.effectiveCoast(terrainNoise,
                    TerraTerrain.continentValue(continents, blockX + TerraConfig.landmassOffsetX, blockZ + TerraConfig.landmassOffsetZ), blockX, blockZ) < -6.0f)) return red;
        }
        boolean useBop = TerraConfig.enableBiomesOPlentyIntegration;
        boolean useTerra = TerraConfig.enableTerralithIntegration;
        List<Holder<Biome>> aridPool = pool(useBop, useTerra, aridBopSand, aridTerraSand, aridBoth, aridNoMod);
        List<Holder<Biome>> savannaPool = pool(useBop, useTerra, savannaBopSand, savannaTerraSand, savannaBoth, savannaNoMod);
        List<Holder<Biome>> hotWetPool = pool(useBop, useTerra, bopHotWetBiomes, terraHotWet, hotWetBoth);
        List<Holder<Biome>> swampPool = pool(useBop, useTerra, bopSwampBiomes, terraSwamp, swampBoth);
        List<Holder<Biome>> temperatePool = pool(useBop, useTerra, temperateBop, temperateTerra, temperateBoth);
        List<Holder<Biome>> coldPool = pool(useBop, useTerra, bopColdBiomes, terraCold, coldBoth);
        List<Holder<Biome>> snowPool = pool(useBop, useTerra, bopSnowBiomes, terraSnow, snowBoth);
        List<Holder<Biome>> mountainPool = pool(useBop, useTerra, bopMountainBiomes, terraMountain, mountainBoth);
        // Edge fade: the climate (so the climate bands, the cell borders and the pool picks) is read at a column moved by a fractal noise of up to
        // BORDER_FADE blocks, so near every inland border the two biomes mix in patches over about twice that width instead of meeting on a line.
        // Coast, rivers, mountains and the terrain still read the true column; the GPU kernel (biome_tree.cl nov_biome_at) does the same shift.
        double[] climate = climateAt(blockX + borderFadeX(blockX, blockZ), blockZ + borderFadeZ(blockX, blockZ));
        double scale = Math.max(0.25, TerraConfig.biomeSizeMultiplier);
        double wbx = climate[2];
        double wbz = climate[3];
        double temp = climate[0];
        double rain = climate[1];
        double[] in = pickInputs(wbx, wbz, scale);
        double detail = in[0];
        double subDetail = in[1];
        double flavT = in[2];
        double flavR = in[3];
        double tPick = in[4];
        double ft = temp + flavT * FLAVOUR_TEMP;
        double fr = rain + flavR * FLAVOUR_RAIN;

        float coastForMountains = Float.MAX_VALUE;
        TerraIslands.Site isle = islandAt(blockX, blockZ);
        boolean onIsland = false;
        if (isle != null) {
            TerraIslands.Ground g = islandGround(isle, blockX, blockZ);
            onIsland = g.land() || g.stream();
            if (onIsland) {
                Holder<Biome> own = islandBiome(g, temp);
                if (own != null) return own;
                coastForMountains = 0.0f;
            }
        }
        if (!onIsland && continental && continents != null) {
            int lx = blockX + TerraConfig.landmassOffsetX;
            int lz = blockZ + TerraConfig.landmassOffsetZ;
            float coastDist = TerraTerrain.effectiveCoast(terrainNoise, TerraTerrain.continentValue(continents, lx, lz), blockX, blockZ);
            if (isle != null) coastDist = Math.max(coastDist, Math.min(-0.5f, islandGround(isle, blockX, blockZ).inland));
            TerraArctic.Site site = arctic.at(blockX, blockZ);
            if (site != null) {
                Holder<Biome> frozenLand = arcticLand(site, blockX, blockZ);
                if (frozenLand != null) return frozenLand;
                coastDist = TerraArctic.retreat(terrainNoise, site, blockX, blockZ, coastDist);
            }
            coastForMountains = coastDist;
            // the coasts of the open sea's islands have rocks of their own
            float rocky = isle == null && rockyRidges.isPresent() ? TerraTerrain.rockyRidgeStrength(terrainNoise, blockX, blockZ, temp) : 0.0f;
            if (coastDist < 0.0f) {
                // Rocky Ridges reach out to sea: every skerry that stands out of the water, and the strip of sounds and coves along the shore
                if (rocky > 0.5f && coastDist > -TerraTerrain.SKERRY_REACH && rockyWater(blockX, blockZ, coastDist)) {
                    // a river runs on between the skerries to the open sea
                    if (TerraTerrain.riverChannel(terrainNoise, continents, blockX, blockZ) > 0.5f) return temp < -0.38 ? frozenRiver : river;
                    return rockyRidges.get();
                }
                // Sea stacks off a cliff coast stand in the stony shore biome (stone, with grass on the tall ones)
                if (isle == null && coastDist > -70.0f && coastDist < -8.0f) {
                    float cliffSea = TerraTerrain.cliffStrength(terrainNoise, blockX, blockZ) * (1.0f - rocky);
                    if (cliffSea > 0.3f && TerraTerrain.cliffStack(terrainNoise, blockX, blockZ, -coastDist, cliffSea) > 1.6f) return stonyShore;
                }
                // The edge between ocean and deep ocean is a feathered band, not a line: fine noise moves the comparison by up to ~40 blocks, so the
                // two biomes (and their seagrass, kelp and colours) mix over some tens of blocks instead of a straight cut
                float feather = terrainNoise.noise2(blockX / 13.0f + 17.0f, blockZ / 13.0f - 53.0f) * 26.0f
                        + terrainNoise.noise2(blockX / 5.0f - 9.0f, blockZ / 5.0f + 31.0f) * 10.0f
                        + terrainNoise.noise2(blockX / 37.0f + 3.0f, blockZ / 37.0f - 11.0f) * 14.0f;
                // Which ocean: by the climate, at the same limits as the sea floors (TerraOcean), feathered by some tens of blocks
                float sea = (float) temp + feather * 0.0002f;
                boolean far = coastDist + feather < -TerraTerrain.shallowOceanWidth(terrainNoise, blockX, blockZ);
                if (sea > TerraOcean.WARM_FROM) return warmOcean;
                if (sea > TerraOcean.LUKEWARM_FROM) return far ? deepLukewarmOcean : lukewarmOcean;
                if (sea >= TerraOcean.OCEAN_FROM) return far ? deepOcean : ocean;
                if (sea >= TerraOcean.COLD_FROM) return far ? deepColdOcean : coldOcean;
                if (sea >= TerraOcean.BREAKAWAY_FROM) return breakawayOcean.orElse(far ? deepFrozenOcean : frozenOcean);
                return arcticSerene.orElse(far ? deepFrozenOcean : frozenOcean);
            }

            // Rivers under the open sky (TerraTerrain.riverChannel). Before the coasts, so a river is a river down to the sea: a break at the beach
            // would cut it off for everything that goes by the biome (Streams Reflowing's stream mouths, fish, the colour of the water).
            if (TerraTerrain.riverChannel(terrainNoise, continents, blockX, blockZ) > 0.5f) {
                return temp < -0.38 ? frozenRiver : river;
            }

            // Mangrove coasts: only on warm AND wet coasts, along stretches of coast picked by slow noise (about a third of such coasts), a narrow
            // beach at the water and then a mangrove belt of 60-150 blocks (ocean, coastline, mangrove, then the land biome). The belt used to be
            // 300 blocks wide on every warm coast (noise > -0.4 = ~80% of coasts, rain ignored), so nearly every coast got a mangrove swamp.
            float mangroveStretch = climateNoise.noise2((float) (blockX / 800.0 + 211.0), (float) (blockZ / 800.0 - 97.0));
            float mangroveBelt = 110.0f + 170.0f * (float) clamp01((climateNoise.noise2((float) (blockX / 260.0 - 41.0), (float) (blockZ / 260.0 + 7.0)) + 1.0) * 0.5);
            float cliffLand = TerraTerrain.cliffStrength(terrainNoise, blockX, blockZ) * (1.0f - rocky);
            if (temp >= 0.24 && rain > 0.0 && coastDist < mangroveBelt && !TerraTerrain.stonyShore(terrainNoise, blockX, blockZ)
                    && mangroveStretch > -0.15f && cliffLand < 0.3f) {
                if (coastDist < 20.0f) return beach;
                return mangroveSwamp;
            }

            // Rocky Ridges: the granite skerry coast takes the place of the beach and reaches 48 to 100 blocks inland (a shore band, not a whole biome)
            if (rocky > 0.5f && coastDist < TerraTerrain.rockyRidgeWidth(terrainNoise, blockX, blockZ)) {
                return rockyRidges.get();
            }

            // Sea cliffs: the cliff face and the rim above it are stony shore (no beach), the tableland behind is the ordinary land biome
            if (cliffLand > 0.5f && coastDist < TerraTerrain.cliffWidth(terrainNoise, blockX, blockZ) * 0.6f) {
                return stonyShore;
            }

            // in a desert climate the desert's own sand runs down to a thin beach strip (12 to 22 blocks): the desert meets the sea
            float beachBand = Math.max(28.0f, Math.min(150.0f, TerraTerrain.beachWidth(terrainNoise, blockX, blockZ) * 0.8f));
            if (aridClimate(temp, rain)) {
                beachBand = Math.min(beachBand, 17.0f + terrainNoise.noise2(blockX / 23.0f - 61.0f, blockZ / 23.0f + 47.0f) * 5.0f);
            }
            // Basalt Coast: columns of basalt on the stony basalt stretches of coast, in place of the plain stony shore
            if (basaltCoast.isPresent() && temp >= -0.35 && TerraTerrain.stonyShore(terrainNoise, blockX, blockZ)
                    && TerraTerrain.basaltShore(terrainNoise, blockX, blockZ) && coastDist < TerraBasaltCoast.band(terrainNoise, blockX, blockZ)) {
                return basaltCoast.get();
            }
            if (coastDist < beachBand && cliffLand <= 0.5f) {
                if (temp < -0.35) return snowyBeach;
                if (TerraTerrain.stonyShore(terrainNoise, blockX, blockZ)) {
                    return useBop && bopGravelBeach.isPresent() && subDetail > 0.40 ? bopGravelBeach.get() : stonyShore;
                }
                if (detail > 0.85) {
                    return useBop && bopGravelBeach.isPresent() && subDetail > 0.40 ? bopGravelBeach.get() : stonyShore;
                }
                if (useBop && bopDuneBeach.isPresent() && subDetail > 0.55) {
                    return bopDuneBeach.get();
                }
                return beach;
            }
        }

        // Highland Savanna: white terracotta massifs on a savanna plateau, in hot climates (the climate gate is part of the mask, so the terrain
        // follows the same rule)
        if (continental && !onIsland && TerraTerrain.highlandMask(terrainNoise, blockX, blockZ, temp) > 0.3f) {
            return highlandSavanna;
        }

        // Mountain ridges from TerraMountains. Every column the terrain lifts into a massif gets a mountain biome (no gaps of plains or
        // swamp on a peak); in the foothills around it the ground is rolling, so flat wetland biomes and hill-only biomes are decided by it too.
        float ridge = TerraTerrain.mountainMask(terrainNoise, blockX, blockZ) * TerraTerrain.coastFade(terrainNoise, blockX, blockZ, coastForMountains);
        boolean hilly = ridge > 0.10f || onIsland; // an island is never flat enough for the inland swamps
        // rolling country (the terrain's roughness mask): hill-only biomes (moor, rocky shrubland...) may stand here too, not only in the ranges
        boolean rolling = hilly || terrainNoise.noise2(blockX / 900.0f + 17.0f, blockZ / 900.0f - 91.0f) > 0.15f;
        // Emerald Mountains: the high alpine class (same region noise and climate gate as the terrain shape, see TerraMountains.emeraldWeight).
        // The biome covers the upper foothills too, so a range is one big Emerald range and not a few islands of it on the summits.
        if (ridge > TerraMountains.EMERALD_BIOME_RIDGE && emeraldMountains.isPresent()
                && TerraMountains.isEmeraldMountains(terrainNoise, blockX, blockZ, temp)) {
            return emeraldMountains.get();
        }
        // Ruby Ranges: the pre-emerald class (own region noise, never inside the Emerald region, no hot climate), also covering the upper foothills
        if (ridge > TerraMountains.RUBY_BIOME_RIDGE && rubyRanges.isPresent() && TerraMountains.isRubyRanges(terrainNoise, blockX, blockZ, temp)) {
            return rubyRanges.get();
        }
        if (ridge > 0.30f) {
            TerraMountains.Archetype arch = TerraMountains.dominantArchetype(terrainNoise, blockX, blockZ, temp, rain);
            if (!mountainPool.isEmpty() && subDetail > 0.35 && temp >= -0.22 && anyFits(mountainPool, ft, fr)) {
                return pickByClimate(mountainPool, ft, fr, tPick, true);
            }
            // hot ranges: dry ones are bare rock, wet ones are jungle ridges, in between savanna cliffs (never a temperate crag in a desert)
            if (temp >= 0.38) {
                if (rain > 0.35) return detail > 0.5 ? sparseJungle : jungle;
                if (rain > -0.05) return windsweptSavanna;
                return stonyPeaks;
            }
            // jagged (snowy) peaks only in cold climates; a glacial-spire shape in a warm climate must not put snow biomes next to desert
            if (temp < -0.22) {
                return jaggedPeaks;
            }
            if (arch == TerraMountains.Archetype.PYRAMIDAL_ARETES || arch == TerraMountains.Archetype.ESCARPMENT_MESA) {
                return stonyPeaks;
            }
            return detail > 0.55 ? stonyPeaks : windsweptHills;
        }

        // Sand Swept Savanna: whole stretches of the hot dry country, not cells of a pool
        if (sandSwept.isPresent() && sandSweptRegion(blockX, blockZ, temp, rain)) return sandSwept.get();

        // Snow / Polar (temp < -0.40)
        if (temp < -0.40) {
            if (!snowPool.isEmpty() && subDetail > 0.30) {
                return pickByClimate(snowPool, ft, fr, tPick, rolling);
            }
            if (detail > 0.78) return iceSpikes;
            if (rain > 0.1) return snowyTaiga;
            return snowyPlains;
        }

        // Cold / Boreal (-0.40 .. -0.15)
        if (temp < -0.15) {
            if (!coldPool.isEmpty() && subDetail > 0.25) {
                return pickByClimate(coldPool, ft, fr, tPick, rolling);
            }
            if (rain > 0.25) return oldGrowthPineTaiga;
            if (rain > -0.15) return taiga;
            return detail > 0.5 ? meadow : plains;
        }

        // Cool / Temperate (-0.15 .. 0.14)
        if (temp < 0.14) {
            if (rain > 0.37 && !hilly) {
                if (!swampPool.isEmpty() && subDetail > 0.25) {
                    return pickByClimate(swampPool, ft, fr, tPick, false);
                }
                return swamp;
            }
            if (!temperatePool.isEmpty() && subDetail > 0.22) {
                return pickByClimate(temperatePool, ft, fr, tPick, rolling);
            }
            if (rain > 0.37) return darkForest; // wet foothills: forest, not swamp
            if (rain > 0.15) {
                if (detail > 0.68) return darkForest;
                return detail > 0.35 ? birchForest : forest;
            }
            return detail > 0.7 ? sunflowerPlains : plains;
        }

        // Warm transition band (0.14 .. 0.38): bridges Temperate -> Hot without sudden jumps
        if (temp < 0.38) {
            // its very dry end is already desert (see aridClimate)
            if (aridClimate(temp, rain)) {
                return aridBiome(aridPool, temp, rain, detail, subDetail, rolling);
            }
            if (temp > 0.18 && rain > 0.1 && !hilly && !hotWetPool.isEmpty() && subDetail > 0.1) {
                return pickByClimate(hotWetPool, ft, fr, tPick, false);
            }
            if (rain > 0.38) {
                return detail > 0.55 ? sparseJungle : forest;
            }
            if (rain > -0.05) {
                if (temp > 0.26 && !savannaPool.isEmpty() && subDetail > 0.45) {
                    return pickByClimate(savannaPool, ft, fr, tPick, rolling);
                }
                if (!temperatePool.isEmpty() && subDetail > 0.35) {
                    return pickByClimate(temperatePool, ft, fr, tPick, rolling);
                }
                return detail > 0.55 ? sunflowerPlains : (detail > 0.25 ? forest : plains);
            }
            if (temp > 0.28) {
                if (!savannaPool.isEmpty() && subDetail > 0.25) {
                    return pickByClimate(savannaPool, ft, fr, tPick, rolling);
                }
                return detail > 0.60 ? savanna : sunflowerPlains;
            }
            return detail > 0.5 ? sunflowerPlains : plains;
        }

        // Hot (>= 0.38)
        if (rain > 0.1) {
            if (!hotWetPool.isEmpty() && subDetail > 0.1) {
                return pickByClimate(hotWetPool, ft, fr, tPick, rolling);
            }
            return detail > 0.6 && !hilly ? mangroveSwamp : (detail > 0.25 ? jungle : sparseJungle);
        }

        // Hot / Savanna
        if (rain > -0.05) {
            if (!savannaPool.isEmpty() && subDetail > 0.25) {
                return pickByClimate(savannaPool, ft, fr, tPick, rolling);
            }
            return detail > 0.72 || hilly ? windsweptSavanna : savanna;
        }

        // Hot / Arid
        return aridBiome(aridPool, temp, rain, detail, subDetail, rolling);
    }

    /**
     * The biome of desert climate land: mostly the vanilla desert (the sand sea), with the pack's other arid biomes (lush desert, wasteland,
     * steppe...) on part of the cells. The arid pool used to take 70% of the cells and split them evenly, so the plain desert was only a tenth
     * of the hot dry land.
     */
    private Holder<Biome> aridBiome(List<Holder<Biome>> aridPool, double temp, double rain, double detail, double subDetail, boolean rolling) {
        if (!aridPool.isEmpty() && subDetail > ARID_POOL_DETAIL) {
            return pickByClimate(aridPool, temp, rain, detail, rolling);
        }
        return desert;
    }

    /** The biome of the shores, streams, mesas and dunes of an island of the open sea; null where the climate decides, as on any other land. */
    private Holder<Biome> islandBiome(TerraIslands.Ground g, double temp) {
        if (g.stream()) return temp < -0.38 ? frozenRiver : river;
        if (g.beach) return temp < -0.35 ? snowyBeach : beach;
        if (g.inland <= 0.0f || g.inland < 5.0f && g.bold > 0.5f) return stonyShore;
        if (g.relief != TerraIslands.Relief.MESAS || temp < 0.18) return null;
        if (g.dune) return desert;
        return g.mesa || g.rock ? windsweptSavanna : savanna;
    }

    /** Where the Sand Swept Savanna's climate begins: from warm on, and up to the dry end of the savanna's rain. */
    private static final double SAND_SWEPT_TEMP = 0.15, SAND_SWEPT_RAIN = 0.12;

    /**
     * Sand Swept Savanna country: a slow noise takes connected stretches one to three kilometres across out of the hot dry land, over the border
     * between desert and savanna, so the biome is big enough for its mesas. The noise has to be highest in the driest land (the heart of the
     * deserts), so the sand sea keeps its share, and lowest on the warm edge, which has land to spare; the savanna climate between them also has to hold the
     * rare dry biomes (shrubland, dryland). The two finer waves feather the border over some tens of blocks like the other biome borders. Mirrored in biome_tree.cl.
     */
    boolean sandSweptRegion(int blockX, int blockZ, double temp, double rain) {
        if (temp < SAND_SWEPT_TEMP || rain > SAND_SWEPT_RAIN) return false;
        float n = terrainNoise.noise2(blockX / 1900.0f + 613.0f, blockZ / 1900.0f - 347.0f)
                + terrainNoise.noise2(blockX / 420.0f - 83.0f, blockZ / 420.0f + 129.0f) * 0.16f
                + terrainNoise.noise2(blockX / 41.0f + 27.0f, blockZ / 41.0f - 14.0f) * 0.035f
                + terrainNoise.noise2(blockX / 13.0f - 5.0f, blockZ / 13.0f + 88.0f) * 0.015f;
        return n > (rain < -0.15 ? 0.7f : temp > 0.26 ? -0.25f : -0.8f);
    }

    private record RockCell(int kind, int cx, int cz) {}

    private final java.util.concurrent.ConcurrentHashMap<RockCell, List<TerraSandSweptRocks.Rock>> sandSweptRockCells = new java.util.concurrent.ConcurrentHashMap<>();

    /** The rocks of one grid cell of the Sand Swept Savanna, made once for the current seed. */
    List<TerraSandSweptRocks.Rock> sandSweptRocks(int kind, int cx, int cz, TerraSandSweptRocks.CellMaker maker) {
        RockCell key = new RockCell(kind, cx, cz);
        List<TerraSandSweptRocks.Rock> rocks = sandSweptRockCells.get(key);
        if (rocks == null) {
            rocks = maker.make(kind, cx, cz); // not inside computeIfAbsent: the maker reads heights and biomes of this source
            if (sandSweptRockCells.size() > 60_000) sandSweptRockCells.clear();
            sandSweptRockCells.put(key, rocks);
        }
        return rocks;
    }

    private static final int FLAT_GRID = 32;
    /**
     * The flatness (not the wetland and mangrove bits, whose belts can be under 100 blocks wide) is blended over a wider grid. Each grid point is
     * the share of five biome lookups (its own and four {@link #WIDE_PROBE} blocks out) that are flat, so plains fade into hill country over about
     * 90 blocks of foothills across a biome border, not 32, and the ramp starts under the biome that causes it instead of at the nearest grid
     * point. Interiors stay exactly 0 or 1.
     */
    private static final int WIDE_GRID = 64;
    private static final int WIDE_PROBE = 26;
    private static final Set<String> FLAT_IDS = Set.of(TerraHotSprings.ID, // its lakes need level ground
            "minecraft:plains", "minecraft:sunflower_plains", "minecraft:savanna", "minecraft:desert",
            "minecraft:swamp", "minecraft:meadow", "minecraft:snowy_plains", "minecraft:beach",
            "terralith:shrubland", "terralith:hot_shrubland", "terralith:cold_shrubland", "terralith:brushland",
            "terralith:steppe", "terralith:valley_clearing", "terralith:shield_clearing", "terralith:lavender_valley",
            "terralith:sakura_valley", "terralith:moonlight_valley", "terralith:lush_valley",
            "terralith:blooming_valley", "terralith:ashen_savanna", "terralith:desert_oasis",
            "terralith:sandstone_valley", "terralith:ancient_sands", "terralith:gravel_desert",
            "terralith:yosemite_lowlands", "terralith:wintry_lowlands", "terralith:ice_marsh",
            "terralith:orchid_swamp", "terralith:lush_desert", "terralith:red_oasis");
    private final java.util.concurrent.ConcurrentHashMap<Long, Byte> flatCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, Byte> wideFlatCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** Deserts are smooth dune country: dune terrain ({@link TerraTerrain#duneHeight}) and no small hills. */
    static boolean isDuneBiomePath(String p) {
        return (p.contains("desert") || p.contains("dunes")) && !p.contains("canyon") && !p.contains("spires") && !p.contains("oasis");
    }

    private static boolean isDuneBiome(Holder<Biome> b) {
        return b.unwrapKey().map(k -> isDuneBiomePath(k.identifier().getPath())).orElse(false);
    }

    private static boolean isFlatBiome(Holder<Biome> b) {
        return b.unwrapKey().map(k -> {
            String full = k.identifier().toString();
            if (FLAT_IDS.contains(full)) return true;
            String p = k.identifier().getPath();
            if (p.contains("mountain") || p.contains("peak") || p.contains("cliff") || p.contains("hill")
                    || p.contains("ridge") || p.contains("highland") || p.contains("crag") || p.contains("slopes")) {
                return false;
            }
            return p.contains("plains") || p.contains("meadow") || p.contains("valley") || p.contains("clearing")
                    || p.contains("steppe") || p.contains("prairie") || p.contains("marsh") || p.contains("swamp")
                    || p.contains("lowlands") || p.contains("basin") || p.contains("oasis") || p.contains("flat")
                    || p.contains("wetland") || p.contains("floodplain") || p.contains("bog") || p.contains("muskeg")
                    || p.contains("pasture") || p.contains("grassland") || p.contains("field") || p.contains("tundra")
                    || p.contains("fen") || p.contains("mire") || p.contains("mangrove")
                    || isDuneBiomePath(p);
        }).orElse(false);
    }

    /** Wetland biomes: they lie just above the water table instead of on the broad swell of the land. */
    private static boolean isLowBiome(Holder<Biome> b) {
        return b.unwrapKey().map(k -> {
            String p = k.identifier().getPath();
            return p.contains("swamp") || p.contains("marsh") || p.contains("wetland") || p.contains("floodplain")
                    || p.contains("bog") || p.contains("muskeg") || p.contains("bayou") || p.contains("mire")
                    || p.contains("fen") || p.contains("mangrove");
        }).orElse(false);
    }

    /** bit 0: flat biome, bit 1: wetland biome, bit 2: mangrove, bit 3: Sand Swept Savanna (terraced ground), at one grid point */
    private byte terrainClassAtGrid(int gx, int gz) {
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) gx << 32) ^ (gz & 0xFFFFFFFFL));
        Byte cached = flatCache.get(key);
        if (cached != null) return cached;
        Holder<Biome> b = pickedBiomeAt(gx * FLAT_GRID, gz * FLAT_GRID);
        boolean low = isLowBiome(b);
        boolean mangrove = b.unwrapKey().map(k -> k.identifier().getPath().contains("mangrove")).orElse(false);
        byte f = (byte) ((isFlatBiome(b) || low ? 1 : 0) | (low ? 2 : 0) | (mangrove ? 4 : 0) | (TerraSandSwept.is(b) ? 8 : 0) | (isDuneBiome(b) ? 16 : 0));
        if (flatCache.size() > 400_000) flatCache.clear();
        flatCache.put(key, f);
        return f;
    }

    private float bilinearClass(int wx, int wz, int bit) {
        int gx = Math.floorDiv(wx, FLAT_GRID);
        int gz = Math.floorDiv(wz, FLAT_GRID);
        Memo m = this.memo();
        if (m.classX != gx || m.classZ != gz) {
            byte c00 = terrainClassAtGrid(gx, gz), c10 = terrainClassAtGrid(gx + 1, gz), c01 = terrainClassAtGrid(gx, gz + 1), c11 = terrainClassAtGrid(gx + 1, gz + 1);
            m.class00 = c00;
            m.class10 = c10;
            m.class01 = c01;
            m.class11 = c11;
            m.classX = gx;
            m.classZ = gz;
        }
        int any = (m.class00 | m.class10 | m.class01 | m.class11) & bit;
        if (any == 0) return 0.0f;
        float fx = (wx - gx * FLAT_GRID) / (float) FLAT_GRID;
        float fz = (wz - gz * FLAT_GRID) / (float) FLAT_GRID;
        fx = fx * fx * (3.0f - 2.0f * fx);
        fz = fz * fz * (3.0f - 2.0f * fz);
        float a = (m.class00 & bit) != 0 ? 1.0f : 0.0f;
        float b = (m.class10 & bit) != 0 ? 1.0f : 0.0f;
        float c = (m.class01 & bit) != 0 ? 1.0f : 0.0f;
        float d = (m.class11 & bit) != 0 ? 1.0f : 0.0f;
        return (a + (b - a) * fx) * (1.0f - fz) + (c + (d - c) * fx) * fz;
    }

    /** The share (0..5 fifths, stored 0..5) of the five probes around a wide grid point that lie in a flat or wetland biome. */
    private byte wideFlatAtGrid(int gx, int gz) {
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) gx << 32) ^ (gz & 0xFFFFFFFFL));
        Byte cached = wideFlatCache.get(key);
        if (cached != null) return cached;
        int count = 0;
        for (int i = 0; i < 5; i++) {
            int px = gx * WIDE_GRID + (i == 1 ? WIDE_PROBE : (i == 2 ? -WIDE_PROBE : 0));
            int pz = gz * WIDE_GRID + (i == 3 ? WIDE_PROBE : (i == 4 ? -WIDE_PROBE : 0));
            Holder<Biome> b = pickedBiomeAt(px, pz);
            if (isFlatBiome(b) || isLowBiome(b)) count++;
        }
        if (wideFlatCache.size() > 400_000) wideFlatCache.clear();
        wideFlatCache.put(key, (byte) count);
        return (byte) count;
    }

    /**
     * 0..1 flatness requested by the biome layer: bilinear over a coarse biome grid ({@link #WIDE_GRID}, with probes), so flat biomes (plains,
     * meadows, marshes, valleys and so on) fade into Terra's rolling terrain over foothills instead of forming a hard edge.
     */
    public float flatness(int wx, int wz) {
        int gx = Math.floorDiv(wx, WIDE_GRID);
        int gz = Math.floorDiv(wz, WIDE_GRID);
        float fx = (wx - gx * WIDE_GRID) / (float) WIDE_GRID;
        float fz = (wz - gz * WIDE_GRID) / (float) WIDE_GRID;
        fx = fx * fx * (3.0f - 2.0f * fx);
        fz = fz * fz * (3.0f - 2.0f * fz);
        Memo m = this.memo();
        if (m.wideX != gx || m.wideZ != gz) {
            float w00 = wideFlatAtGrid(gx, gz) / 5.0f, w10 = wideFlatAtGrid(gx + 1, gz) / 5.0f, w01 = wideFlatAtGrid(gx, gz + 1) / 5.0f, w11 = wideFlatAtGrid(gx + 1, gz + 1) / 5.0f;
            m.wide00 = w00;
            m.wide10 = w10;
            m.wide01 = w01;
            m.wide11 = w11;
            m.wideX = gx;
            m.wideZ = gz;
        }
        float a = m.wide00;
        float b = m.wide10;
        float c = m.wide01;
        float d = m.wide11;
        return (a + (b - a) * fx) * (1.0f - fz) + (c + (d - c) * fx) * fz;
    }

    /** 0..1 how much the biome layer wants the ground low (swamps, marshes, floodplains), blended like {@link #flatness}. */
    public float lowland(int wx, int wz) {
        return bilinearClass(wx, wz, 2);
    }

    /** 0..1 how much the biome layer wants the ground flooded (mangrove swamps: shallow water over mud, with mud banks), blended like {@link #flatness}. */
    public float flooded(int wx, int wz) {
        return bilinearClass(wx, wz, 4);
    }

    /** 0..1 how much the biome layer wants desert dune terrain, blended like {@link #flatness}. */
    public float dunes(int wx, int wz) {
        return bilinearClass(wx, wz, 16);
    }

    /** 0..1 how much the biome layer wants terraced sandy ground (Sand Swept Savanna), blended like {@link #flatness}. */
    public float terraced(int wx, int wz) {
        return bilinearClass(wx, wz, 8);
    }

    /** Temperature the biome layer uses at a block (same value {@link #climateAt} feeds the biome selection, so terrain shape and snow follow the biomes). */
    public double getClimateTemp(int blockX, int blockZ) {
        return climateAt(blockX, blockZ)[0];
    }

    public double getClimateRain(int blockX, int blockZ) {
        return climateAt(blockX, blockZ)[1];
    }

    /**
     * Where each Biomes O' Plenty biome belongs on the climate axes the placement uses: {temperature, rain}, both roughly in -1..1 like
     * {@link #climateAt} (below -0.40 snow, -0.40..-0.15 cold, -0.15..0.14 cool, 0.14..0.38 warm, above that hot). Biomes missing here
     * (other mods) are treated as fitting anywhere in the pool they were sorted into.
     */
    private static final java.util.Map<String, float[]> BIOME_CLIMATE = new java.util.HashMap<>();
    private static void clim(String id, float temp, float rain) {
        BIOME_CLIMATE.put("biomesoplenty:" + id, new float[] {temp, rain});
    }
    static {
        clim("snowy_coniferous_forest", -0.60f, 0.30f); clim("snowy_fir_clearing", -0.60f, 0.10f);
        clim("snowy_maple_woods", -0.55f, 0.20f); clim("snowblossom_grove", -0.65f, 0.30f);
        clim("wintry_origin_valley", -0.60f, 0.10f); clim("auroral_garden", -0.70f, 0.10f);
        clim("coniferous_forest", -0.28f, 0.30f); clim("fir_clearing", -0.28f, 0.00f);
        clim("tundra", -0.35f, -0.20f); clim("muskeg", -0.30f, 0.50f); clim("bog", -0.22f, 0.55f);
        clim("highland", -0.20f, -0.10f); clim("moor", -0.22f, 0.20f); clim("maple_woods", -0.18f, 0.30f);
        clim("redwood_forest", -0.15f, 0.40f); clim("crag", -0.10f, 0.00f); clim("jade_cliffs", 0.10f, 0.10f);
        clim("aspen_glade", -0.05f, 0.20f); clim("field", 0.00f, 0.00f); clim("forested_field", 0.00f, 0.20f);
        clim("grassland", 0.05f, -0.10f); clim("prairie", 0.12f, -0.10f); clim("lavender_field", 0.10f, 0.00f);
        clim("mystic_grove", 0.00f, 0.30f); clim("old_growth_woodland", 0.00f, 0.35f); clim("orchard", 0.05f, 0.15f);
        clim("pasture", 0.00f, -0.05f); clim("pumpkin_patch", 0.05f, 0.10f); clim("seasonal_forest", 0.00f, 0.20f);
        clim("woodland", 0.00f, 0.15f); clim("ominous_woods", -0.05f, 0.30f); clim("dead_forest", 0.05f, -0.10f);
        clim("old_growth_dead_forest", 0.05f, 0.00f); clim("jacaranda_glade", 0.10f, 0.20f); clim("undergrowth", 0.08f, 0.40f);
        clim("marsh", 0.10f, 0.60f); clim("wetland", 0.05f, 0.60f); clim("floodplain", 0.10f, 0.60f);
        // The climate rarely gets hotter than 0.54 (about 1% of the map is above 0.38), so the vanilla jungles sit in the warm band
        BIOME_CLIMATE.put("minecraft:jungle", new float[] {0.36f, 0.45f}); BIOME_CLIMATE.put("minecraft:sparse_jungle", new float[] {0.30f, 0.30f});
        BIOME_CLIMATE.put("minecraft:bamboo_jungle", new float[] {0.40f, 0.60f}); BIOME_CLIMATE.put("minecraft:mangrove_swamp", new float[] {0.30f, 0.70f});
        String[][] vanilla = {{"snowy_taiga", "-0.55", "0.20"}, {"snowy_plains", "-0.60", "-0.10"}, {"ice_spikes", "-0.70", "0.00"}, {"taiga", "-0.30", "0.20"},
                {"old_growth_pine_taiga", "-0.30", "0.40"}, {"plains", "0.00", "-0.20"}, {"sunflower_plains", "0.05", "-0.20"}, {"forest", "0.00", "0.20"},
                {"birch_forest", "-0.05", "0.25"}, {"dark_forest", "0.00", "0.45"}, {"meadow", "-0.10", "0.00"}, {"flower_forest", "0.05", "0.30"}, {"cherry_grove", "-0.05", "0.20"},
                {"swamp", "0.10", "0.60"}, {"savanna", "0.50", "-0.20"}, {"windswept_savanna", "0.45", "-0.30"}, {"desert", "0.60", "-0.50"}};
        for (String[] v : vanilla) BIOME_CLIMATE.put("minecraft:" + v[0], new float[] {Float.parseFloat(v[1]), Float.parseFloat(v[2])});
        clim("rainforest", 0.50f, 0.60f); clim("rocky_rainforest", 0.50f, 0.50f); clim("tropics", 0.65f, 0.70f);
        clim("overgrown_greens", 0.55f, 0.55f); clim("fungal_jungle", 0.45f, 0.70f);
        clim("mediterranean_forest", 0.30f, 0.00f); clim("dryland", 0.45f, -0.20f); clim("shrubland", 0.30f, -0.10f);
        clim("scrubland", 0.35f, -0.15f); clim("rocky_shrubland", 0.38f, -0.15f);
        BIOME_CLIMATE.put("ashfall_terrain:wisconsin_dells", new float[] {0.05f, 0.25f});
        BIOME_CLIMATE.put("ashfall_terrain:sand_swept_savanna", new float[] {0.52f, -0.30f});
        clim("lush_desert", 0.55f, -0.30f); clim("wasteland", 0.65f, -0.50f); clim("wasteland_steppe", 0.55f, -0.40f);
    }

    static final int DELLS_WEIGHT = 5;
    static final int SAND_SWEPT_ARID_WEIGHT = 2, SAND_SWEPT_SAVANNA_WEIGHT = 2;

    private static final float PICK_TEMP_WINDOW = 0.22f;
    private static final float PICK_RAIN_WINDOW = 0.60f;

    /** Biomes that only make sense on rolling or rocky ground: kept out of flat country, allowed in the foothills and ranges. */
    private static final Set<String> HILL_ONLY = Set.of(
            "biomesoplenty:highland", "biomesoplenty:moor", "biomesoplenty:crag", "biomesoplenty:jade_cliffs",
            "biomesoplenty:rocky_rainforest", "biomesoplenty:rocky_shrubland", "environmental:pine_slopes");

    private static boolean hillOnly(Holder<Biome> h) {
        return h.unwrapKey().map(k -> HILL_ONLY.contains(k.identifier().toString())).orElse(false);
    }

    /** What the climate pick needs to know about a biome: its place on the climate axes (null: fits anywhere) and whether it needs hills. */
    private record Fit(float[] climate, boolean hillOnly) {}

    /** looked up by name once per biome: building the name for every biome of a pool at every column cost more than the pick itself */
    private final java.util.concurrent.ConcurrentHashMap<Holder<Biome>, Fit> fits = new java.util.concurrent.ConcurrentHashMap<>();

    private Fit fit(Holder<Biome> h) {
        Fit f = this.fits.get(h);
        if (f == null) {
            f = new Fit(h.unwrapKey().map(k -> BIOME_CLIMATE.get(k.identifier().toString())).orElse(null), hillOnly(h));
            this.fits.putIfAbsent(h, f);
        }
        return f;
    }

    private boolean fitsClimate(Holder<Biome> h, double temp, double rain, boolean hilly) {
        Fit fit = fit(h);
        if (!hilly && fit.hillOnly()) return false;
        float[] c = fit.climate();
        return c == null || (Math.abs(c[0] - temp) <= PICK_TEMP_WINDOW && Math.abs(c[1] - rain) <= PICK_RAIN_WINDOW);
    }

    private boolean anyFits(List<Holder<Biome>> pool, double temp, double rain) {
        for (Holder<Biome> h : pool) {
            if (fitsClimate(h, temp, rain, true)) return true;
        }
        return false;
    }

    /**
     * Picks from a pool only among the biomes whose own temperature (and rain) matches the local climate, so snowy biomes sit at the cold
     * end and desert biomes at the hot end with a gradual run of in-between biomes. Hill-only biomes (highland, moor, crag...) are left out
     * unless the ground here is hilly. If none fits, the closest one wins.
     */
    private Holder<Biome> pickByClimate(List<Holder<Biome>> pool, double temp, double rain, double t, boolean hilly) {
        int fit = 0;
        for (Holder<Biome> h : pool) {
            if (fitsClimate(h, temp, rain, hilly)) fit++;
        }
        if (fit == 0) {
            Holder<Biome> best = null;
            double bestD = Double.MAX_VALUE;
            for (Holder<Biome> h : pool) {
                Fit known = fit(h);
                if (!hilly && known.hillOnly()) continue;
                float[] c = known.climate();
                double d = c == null ? 0.0 : Math.abs(c[0] - temp) + 0.3 * Math.abs(c[1] - rain);
                if (d < bestD) {
                    bestD = d;
                    best = h;
                }
            }
            return best != null ? best : pool.get(0);
        }
        // A stable choice: every biome of the pool has its own place on a 0..1 ring (golden-ratio spacing) and the one whose place lies first at or
        // after t wins, among those that fit. Indexing into the list of fitting biomes (floor(t * fit)) renumbered the whole list every time one
        // biome began or stopped fitting, so each climate contour flipped the pick and drew thin stripes of many biomes across the land.
        Holder<Biome> best = null;
        double bestKey = Double.MAX_VALUE;
        for (int i = 0; i < pool.size(); i++) {
            Holder<Biome> h = pool.get(i);
            if (!fitsClimate(h, temp, rain, hilly)) continue;
            double key = (i * 0.6180339887498949 - t) - Math.floor(i * 0.6180339887498949 - t);
            if (key < bestKey) {
                bestKey = key;
                best = h;
            }
        }
        return best != null ? best : pool.get(0);
    }

    private static Holder<Biome> pickFrom(List<Holder<Biome>> pool, double t) {
        int idx = Math.min(pool.size() - 1, Math.max(0, (int) Math.floor(t * pool.size())));
        return pool.get(idx);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(0.999999, v));
    }
}
