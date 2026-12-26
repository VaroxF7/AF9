package novigen.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * ForgeConfigSpec-backed configuration containing all Novigen defaults (from GT:NH 2.9 Realistic World Gen 2),
 * plus live static fields for fast worldgen access and SettingEntry metadata for the UI.
 */
public final class NovigenConfig {

    private static final String WORLDGEN_WARNING =
            "Changing this after creating a world causes borders between old and new chunks.";
    private static final String OFFSET_WARNING =
            "Expert migration setting. Change only before generating new chunks. Positive values sample the generator "
                    + "at larger coordinates, moving the corresponding map features toward negative coordinates.";

    public static final ForgeConfigSpec COMMON_SPEC;
    private static final List<SettingEntry<?>> ALL_ENTRIES = new ArrayList<>();
    private static final Map<NovigenCategory, List<SettingEntry<?>>> BY_CATEGORY = new EnumMap<>(NovigenCategory.class);

    // --- Settings / Features ---
    public static boolean enableMountainLife = true;
    public static boolean enableReefLife = true;
    /** The steps of the sea floor are smoothed into ramps with layers of sand and gravel. */
    public static boolean smoothSeaFloor = true;
    /** Terrain shaped like Minecraft 1.18+ (folded peaks and valleys, jagged crests) in the ranges, plus hill country between the plains and the ranges. */
    public static boolean tectonicTerrain = true;
    /** Compute terrain heights on the GPU (OpenCL) for 256x256-column tiles; the result is identical to the CPU's. Off by default; falls back to the CPU when there is no usable GPU. */
    public static boolean gpuHeight = false;
    /**
     * Pick the biomes of whole blocks of columns on the GPU for SeedGen worker threads that opted in (not saved: it only ever changes speed, the picks are the
     * CPU's, see GpuBiomeTreeParityTest). Switch off with {@code -Dnovigen.nogpubiome=true} should it ever misbehave.
     */
    public static boolean gpuBiome = !Boolean.getBoolean("novigen.nogpubiome");
    public static boolean enableVillageSmeltery = true;
    public static boolean enableFlightSpeedCommand = true;
    public static boolean generateCaves = true;
    public static boolean generateEmeralds = true;
    public static boolean generateMineshafts = true;
    public static boolean generateUndergroundLakes = true;
    /** Rivers that run into some big massifs and go on through them in a cave with a portal at both ends (NovigenColumns.carveMountainRiver; the network decides where, NovigenRivers.cost). */
    public static boolean generateMountainRiverTunnels = true;
    /** Water and lava pockets inside caves (flooded cave cells, pocket lakes). Off for now: they floated in caves; code kept. */
    public static boolean generateCaveFluids = false;
    /**
     * Tectonic-style cheese cavern bonus (0 = vanilla 1.18+ caverns, default 0.1): subtracted from the cheese cavern density, so the big rooms grow wider
     * and more of them join. See NovigenCaveField.
     */
    public static float caveCavernBonus = 0.1f;
    /** Stalactites, stalagmites and columns in the stone of every cave (NovigenCaveFormations). */
    public static boolean generateCaveFormations = true;
    /** Ice Caves, Sand Caves and Volcanic Caves (with lava tubes): cave biomes of their own under snowy land, deserts and deep down (NovigenCaveBiomes). */
    public static boolean generateCaveBiomes = true;
    /** Flooded swim-through caves under the sea floors (NovigenSeabed). */
    public static boolean generateSeaCaves = true;
    /** Clearer, brighter water with a colour of its own in every ocean while the camera is under water (client only). */
    public static boolean oceanLight = true;
    /** Steam over the water of the Hot Springs (client only). */
    public static boolean hotSpringSteam = true;
    /** Lava pools and lava-tube rivers in the Volcanic Caves; placed only where rock holds the lava on every side and below, so it never floats. */
    public static boolean volcanicCaveLava = true;
    public static boolean generateIceCaverns = true;
    /** Teal light in the ice caves (client, CaveAtmosphere). */
    public static boolean iceCaveLight = true;
    /** Teal haze in the ice caves (client, CaveAtmosphere). */
    public static boolean iceCaveFog = true;
    /** Moss, gravel, rubble, flowstone and growths in the ordinary caves (NovigenRockCaves, NovigenCaveLife). */
    public static boolean dressRockCaves = true;
    /** Big closed vibrant caverns under mild land (NovigenVibrantCaverns). */
    public static boolean generateVibrantCaverns = true;
    /** Still, one block deep pools in the floors of ordinary caves and vibrant caverns, only where rock holds them on every side. */
    public static boolean rockCavePools = true;
    /** Soft green light in the vibrant caverns (client, CaveAtmosphere). */
    public static boolean vibrantCavernLight = true;
    /** A thin haze in the vibrant caverns (client, CaveAtmosphere). */
    public static boolean vibrantCavernFog = true;
    /** The caves that Ribben Lites has eaten into the deep rock, with halls, crystals and pools of it (NovigenRibbenCaverns). */
    public static boolean generateRibbenCaves = true;
    /** Soft red light in the Ribben caves (client, CaveAtmosphere). */
    public static boolean ribbenCaveLight = true;
    /** A thin haze in the Ribben caves (client, CaveAtmosphere). */
    public static boolean ribbenCaveFog = true;
    /** The Acidic Plain, a red island out in the ocean (NovigenAcidicPlain). */
    public static boolean generateAcidicPlain = true;
    public static boolean generateSeaIslands = true;
    /** Sulfur caves over hot rock: the biome, the big terrace caverns (NovigenSulfurCaverns) and their dressing. */
    public static boolean generateSulfurCaves = true;
    /** Pale yellow light in the sulfur caves (client, CaveAtmosphere). */
    public static boolean sulfurCaveLight = true;
    /** A thin haze in the sulfur caves (client, CaveAtmosphere). */
    public static boolean sulfurCaveFog = true;
    /** Small winding entrance ramps from the surface into the caves (NovigenCaveField). */
    public static boolean generateCaveShafts = true;
    /** A second network of winding tunnels that joins the caves into one longer system (NovigenCaveField). */
    public static boolean caveLinkTunnels = true;
    public static boolean generateUndergroundLavaLakes = true;
    /** Sealed blobs of GregTech oil inside solid rock (NovigenOilDeposits). */
    public static boolean generateUndergroundOil = true;
    /** One oil deposit per this many chunks on average. */
    public static int undergroundOilChance = 8;
    public static boolean generateVillages = true;
    public static boolean enableBiomesOPlentyIntegration = true;
    public static boolean enableTerralithIntegration = true;

    // --- Continental Novigen ---
    public static float minimumContinentWidth = 4750f;
    public static float maximumContinentWidth = 5450f;
    public static float averageOceanWidth = 3000f;
    public static float minimumOceanWidth = 350f;
    public static float maximumOceanFraction = 1.0f;
    public static float minimumIslandWidth = 150f;
    public static float maximumIslandWidth = 1000f;
    public static float islandPlacementChance = 1.0f;
    public static float largeIslandVolcanoChance = 0.15f;
    public static float averageLandmarksPerTypeAndContinent = 0.25f;
    public static float biomeSizeMultiplier = 8.0f;
    public static boolean perContinentTaintedLand = true;
    public static float averageTaintedLandPerContinent = 0.75f;
    /** Continents are mega archipelagos (see novigen.worldgen.NovigenArchipelago) instead of solid land. */
    public static boolean archipelagoContinents = true;
    /** Share of continents that are Sparse archipelagos (many small islands close together); the rest are Normal (island belt around a mainland heart). */
    public static float sparseArchipelagoShare = 0.4f;

    // --- Climate Bands ---
    public static boolean climateBandsEnabled = false;
    public static float snowWidth = 6000f;
    public static float coldWidth = 6000f;
    public static float hotWidth = 12000f;
    public static float humidityWidth = 6000f;
    public static float blendWidth = 4000f;
    public static float warpStrength = 1500f;
    public static float driftStrength = 6000f;
    public static float driftScale = 16000f;

    // --- Landmark Decorations ---
    public static float twilightForestPortalChance = 0.25f;
    public static float twilightForestPortalUnlitChance = 0.5f;
    public static int twilightForestPortalMinimumSpawnDistance = 3500;

    // --- Migration Offsets ---
    public static int biomeOffsetX = 0;
    public static int biomeOffsetZ = 0;
    public static int landmassOffsetX = 0;
    public static int landmassOffsetZ = 0;

    // --- Debug ---
    public static boolean enableWorldgenDiagnostics = false;

    // Backing ForgeConfigSpec values
    private static final ForgeConfigSpec.BooleanValue CFG_MOUNTAIN_LIFE;
    private static final ForgeConfigSpec.BooleanValue CFG_REEF_LIFE;
    private static final ForgeConfigSpec.BooleanValue CFG_SMOOTH_SEA_FLOOR;
    private static final ForgeConfigSpec.BooleanValue CFG_TECTONIC;
    private static final ForgeConfigSpec.BooleanValue CFG_GPU_HEIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_VILLAGE_SMELTERY;
    private static final ForgeConfigSpec.BooleanValue CFG_SPEED_CMD;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVES;
    private static final ForgeConfigSpec.BooleanValue CFG_RIVER_TUNNELS;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVE_FLUIDS;
    private static final ForgeConfigSpec.DoubleValue CFG_CAVE_BONUS;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVE_FORMATIONS;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVE_BIOMES;
    private static final ForgeConfigSpec.BooleanValue CFG_SEA_CAVES;
    private static final ForgeConfigSpec.BooleanValue CFG_OCEAN_LIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_HOT_SPRING_STEAM;
    private static final ForgeConfigSpec.BooleanValue CFG_VOLCANIC_LAVA;
    private static final ForgeConfigSpec.BooleanValue CFG_ICE_CAVERNS;
    private static final ForgeConfigSpec.BooleanValue CFG_ICE_CAVE_LIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_ICE_CAVE_FOG;
    private static final ForgeConfigSpec.BooleanValue CFG_ROCK_CAVES;
    private static final ForgeConfigSpec.BooleanValue CFG_VIBRANT_CAVERNS;
    private static final ForgeConfigSpec.BooleanValue CFG_ROCK_CAVE_POOLS;
    private static final ForgeConfigSpec.BooleanValue CFG_VIBRANT_CAVERN_LIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_VIBRANT_CAVERN_FOG;
    private static final ForgeConfigSpec.BooleanValue CFG_RIBBEN_CAVES;
    private static final ForgeConfigSpec.BooleanValue CFG_RIBBEN_CAVE_LIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_RIBBEN_CAVE_FOG;
    private static final ForgeConfigSpec.BooleanValue CFG_SEA_ISLANDS;
    private static final ForgeConfigSpec.BooleanValue CFG_ACIDIC_PLAIN;
    private static final ForgeConfigSpec.BooleanValue CFG_SULFUR_CAVES;
    private static final ForgeConfigSpec.BooleanValue CFG_SULFUR_CAVE_LIGHT;
    private static final ForgeConfigSpec.BooleanValue CFG_SULFUR_CAVE_FOG;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVE_SHAFTS;
    private static final ForgeConfigSpec.BooleanValue CFG_CAVE_LINKS;
    private static final ForgeConfigSpec.BooleanValue CFG_EMERALDS;
    private static final ForgeConfigSpec.BooleanValue CFG_MINESHAFTS;
    private static final ForgeConfigSpec.BooleanValue CFG_WATER_LAKES;
    private static final ForgeConfigSpec.BooleanValue CFG_LAVA_LAKES;
    private static final ForgeConfigSpec.BooleanValue CFG_OIL;
    private static final ForgeConfigSpec.IntValue CFG_OIL_CHANCE;
    private static final ForgeConfigSpec.BooleanValue CFG_VILLAGES;
    private static final ForgeConfigSpec.BooleanValue CFG_BOP_INTEGRATION;
    private static final ForgeConfigSpec.BooleanValue CFG_TERRALITH_INTEGRATION;

    private static final ForgeConfigSpec.DoubleValue CFG_MIN_CONT_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_MAX_CONT_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_AVG_OCEAN_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_MIN_OCEAN_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_MAX_OCEAN_FRAC;
    private static final ForgeConfigSpec.DoubleValue CFG_MIN_ISLAND_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_MAX_ISLAND_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_ISLAND_CHANCE;
    private static final ForgeConfigSpec.DoubleValue CFG_ISLAND_VOLCANO_CHANCE;
    private static final ForgeConfigSpec.DoubleValue CFG_AVG_LANDMARKS;
    private static final ForgeConfigSpec.DoubleValue CFG_BIOME_SIZE_MULT;
    private static final ForgeConfigSpec.BooleanValue CFG_PER_CONT_TAINT;
    private static final ForgeConfigSpec.DoubleValue CFG_AVG_TAINT;
    private static final ForgeConfigSpec.BooleanValue CFG_ARCHIPELAGO;
    private static final ForgeConfigSpec.DoubleValue CFG_SPARSE_SHARE;

    private static final ForgeConfigSpec.BooleanValue CFG_CLIMATE_ENABLED;
    private static final ForgeConfigSpec.DoubleValue CFG_SNOW_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_COLD_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_HOT_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_HUMIDITY_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_BLEND_WIDTH;
    private static final ForgeConfigSpec.DoubleValue CFG_WARP_STRENGTH;
    private static final ForgeConfigSpec.DoubleValue CFG_DRIFT_STRENGTH;
    private static final ForgeConfigSpec.DoubleValue CFG_DRIFT_SCALE;

    private static final ForgeConfigSpec.DoubleValue CFG_TF_PORTAL_CHANCE;
    private static final ForgeConfigSpec.DoubleValue CFG_TF_UNLIT_CHANCE;
    private static final ForgeConfigSpec.IntValue CFG_TF_MIN_DIST;

    private static final ForgeConfigSpec.IntValue CFG_BIOME_OFFSET_X;
    private static final ForgeConfigSpec.IntValue CFG_BIOME_OFFSET_Z;
    private static final ForgeConfigSpec.IntValue CFG_LANDMASS_OFFSET_X;
    private static final ForgeConfigSpec.IntValue CFG_LANDMASS_OFFSET_Z;

    private static final ForgeConfigSpec.BooleanValue CFG_WORLDGEN_DIAG;

    static {
        for (NovigenCategory cat : NovigenCategory.values()) {
            BY_CATEGORY.put(cat, new ArrayList<>());
        }

        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Feature toggles read while chunks generate.").push("settings");
        CFG_MOUNTAIN_LIFE = b.comment("Mountain plants (alpine meadow, shrubs, moss) on and around mountain ranges.")
                .define("enableMountainLife", true);
        CFG_REEF_LIFE = b.comment("Coral reefs in warm oceans: colonies of corals on rock and sand, with big branching corals (trees of Dynamic Trees where it is installed), table corals, sea plumes, sponges and anemones.")
                .define("enableReefLife", true);
        CFG_SMOOTH_SEA_FLOOR = b.comment("Smooth the steps of the sea floor into ramps with layers of sand and gravel.").define("smoothSeaFloor", true);
        CFG_TECTONIC = b.comment("Mountains and hills shaped like Minecraft 1.18+ terrain (long connected ridges and valleys, jagged crests, hill country between plains and ranges). Changing it changes the terrain of chunks that are not generated yet.")
                .define("tectonicTerrain", true);
        CFG_GPU_HEIGHT = b.comment("Experimental: compute terrain heights on the GPU (OpenCL, needs the CCVA GPU module's OpenCL binding and a GPU with a working driver). The heights are identical to the CPU's; any problem falls back to the CPU for the rest of the session. Off by default.")
                .define("gpuHeight", false);
        CFG_VILLAGE_SMELTERY = b.comment("Add a Tinkers' Construct smeltery next to the blacksmith of every village (needs Tinkers' Construct).")
                .define("enableVillageSmeltery", true);
        CFG_SPEED_CMD = b.comment("Registers Novigen's /speed command. Takes effect on next world or server start.")
                .worldRestart().define("enableFlightSpeedCommand", true);
        CFG_CAVES = b.comment("Generate Caves.").define("generateCaves", true);
        CFG_RIVER_TUNNELS = b.comment("Let rivers run through mountains in caves with open portals. Off: a river stops where it meets a mountain and goes on behind it.").define("riversThroughMountains", true);
        CFG_CAVE_FORMATIONS = b.comment("Stalactites, stalagmites and columns in the rock of every cave.").define("generateCaveFormations", true);
        CFG_CAVE_BIOMES = b.comment("Ice Caves under snowy land, Sand Caves under deserts and the Highland Savanna, Volcanic Caves with lava tubes deep down. Applies to new chunks.").define("generateCaveBiomes", true);
        CFG_SEA_CAVES = b.comment("Flooded caves with openings in the walls and floors of the deep oceans. Applies to new chunks.").define("generateSeaCaves", true);
        CFG_OCEAN_LIGHT = b.comment("Clearer, brighter water with a colour of its own in every ocean while you are under water. Client only.").define("oceanLight", true);
        CFG_HOT_SPRING_STEAM = b.comment("Steam over the water of the Hot Springs. Client only.").define("hotSpringSteam", true);
        CFG_VOLCANIC_LAVA = b.comment("Lava pools and lava-tube rivers in the Volcanic Caves (only where rock holds the lava on every side and below).").define("volcanicCaveLava", true);
        CFG_ICE_CAVERNS = b.comment("Glacier caves under snowy and icy land: shafts, river tunnels, ice halls and rooms between ice and rock. Applies to new chunks.").define("generateIceCaverns", true);
        CFG_ICE_CAVE_LIGHT = b.comment("Weak light is teal inside the ice caves; torches stay warm. Client side, no effect with a shader pack.").define("iceCaveLight", true);
        CFG_ICE_CAVE_FOG = b.comment("A teal haze inside the ice caves, nowhere else. Client side, no effect with a shader pack.").define("iceCaveFog", true);
        CFG_ROCK_CAVES = b.comment("Moss, gravel, rubble and flowstone on the floors and walls of ordinary caves, with ferns, glowing mushrooms, loose stones and crystals. Applies to new chunks.").define("dressRockCaves", true);
        CFG_VIBRANT_CAVERNS = b.comment("Vibrant Caverns: big closed green halls with a stream, under mild land, part of the cave biomes. Applies to new chunks.").define("generateVibrantCaverns", true);
        CFG_ROCK_CAVE_POOLS = b.comment("Still pools, one block deep, in the floors of ordinary caves and vibrant caverns, only where rock holds the water on every side. Applies to new chunks.").define("rockCavePools", true);
        CFG_VIBRANT_CAVERN_LIGHT = b.comment("Weak light is green inside the vibrant caverns; torches stay warm. Client side, no effect with a shader pack.").define("vibrantCavernLight", true);
        CFG_VIBRANT_CAVERN_FOG = b.comment("A thin haze inside the vibrant caverns, nowhere else. Client side, no effect with a shader pack.").define("vibrantCavernFog", true);
        CFG_RIBBEN_CAVES = b.comment("Ribben Caves: deep halls with red crystals and pools of Ribben Lites, below the volcanic caves and under the Acidic Plain, part of the cave biomes. Applies to new chunks.").define("generateRibbenCaves", true);
        CFG_RIBBEN_CAVE_LIGHT = b.comment("Weak light is red inside the Ribben caves; torches stay warm. Client side, no effect with a shader pack.").define("ribbenCaveLight", true);
        CFG_RIBBEN_CAVE_FOG = b.comment("A thin haze inside the Ribben caves, nowhere else. Client side, no effect with a shader pack.").define("ribbenCaveFog", true);
        CFG_SEA_ISLANDS = b.comment("Islands of the open sea, from islets to 1,500 blocks across: jungle spires, pale tables, cliff terraces, red mesas with dunes, stepped headlands, soft hills. Applies to new chunks.").define("generateSeaIslands", true);
        CFG_ACIDIC_PLAIN = b.comment("Acidic Plain: a lone red island far out in the ocean, with rivers of Ribben Lites that run into the sea. Applies to new chunks.").define("generateAcidicPlain", true);
        CFG_SULFUR_CAVES = b.comment("Sulfur Caves: sulfur and cinnabar beds in the caves over hot rock, and big caverns with terraces of green pools and geysers, part of the cave biomes. Applies to new chunks.").define("generateSulfurCaves", true);
        CFG_SULFUR_CAVE_LIGHT = b.comment("Weak light is pale yellow inside the sulfur caves; torches stay warm. Client side, no effect with a shader pack.").define("sulfurCaveLight", true);
        CFG_SULFUR_CAVE_FOG = b.comment("A thin haze inside the sulfur caves, nowhere else. Client side, no effect with a shader pack.").define("sulfurCaveFog", true);
        CFG_CAVE_SHAFTS = b.comment("Small winding entrance ramps (2-3 blocks wide) from the surface down into the caves, so caves can be found from above. Applies to new chunks.").define("generateCaveShafts", true);
        CFG_CAVE_LINKS = b.comment("A second network of winding tunnels that joins the caves into one much longer system. Applies to new chunks.").define("caveLinkTunnels", true);
        CFG_CAVE_FLUIDS = b.comment("Allow water and lava pockets inside caves (flooded caves, underground lakes). Disabled for now: they floated.").define("generateCaveFluids", false);
        CFG_CAVE_BONUS = b.comment("Makes the big cheese caverns wider (Tectonic-style 'cheese additive'). 0 = vanilla 1.18+ caves, 0.1 = clearly bigger rooms (default), 0.25 = very large halls. Applies to new chunks.").defineInRange("caveCavernBonus", 0.1, 0.0, 0.4);
        CFG_EMERALDS = b.comment("Generate Emeralds in mountain biomes.").define("generateEmeralds", true);
        CFG_MINESHAFTS = b.comment("Generate Mineshafts.").define("generateMineshafts", true);
        CFG_WATER_LAKES = b.comment("Generate Underground Water Lakes.").define("generateUndergroundLakes", true);
        CFG_LAVA_LAKES = b.comment("Generate Underground Lava Lakes.").define("generateUndergroundLavaLakes", true);
        CFG_OIL = b.comment("Generate sealed underground blobs of GregTech oil inside solid rock.").define("generateUndergroundOil", true);
        CFG_OIL_CHANCE = b.comment("One oil deposit per this many chunks on average (lower = more oil).").defineInRange("undergroundOilChance", 8, 1, 1000);
        CFG_VILLAGES = b.comment("Generate Villages.").define("generateVillages", true);
        CFG_BOP_INTEGRATION = b.comment("Place Biomes O' Plenty biomes on top of Novigen's terrain layer when BOP is installed.")
                .worldRestart().define("enableBiomesOPlentyIntegration", true);
        CFG_TERRALITH_INTEGRATION = b.comment("Place Terralith biomes on top of Novigen's terrain layer when Terralith is installed.")
                .worldRestart().define("enableTerralithIntegration", true);
        b.pop();

        b.comment("Continent, ocean and island geometry used by the Novigen Smooth world type.").push("continental_novigen");
        CFG_MIN_CONT_WIDTH = b.comment("Distance in blocks from a continent's Voronoi centre to its coast (half its size across). " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("minimumContinentWidth", 4750.0, 1.0, 100000.0);
        CFG_MAX_CONT_WIDTH = b.comment("Distance in blocks from a continent's Voronoi centre to its coast (half its size across). " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("maximumContinentWidth", 5450.0, 1.0, 100000.0);
        CFG_AVG_OCEAN_WIDTH = b.comment("Average ocean band width in blocks; continent plus ocean width sets the Voronoi radius. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("averageOceanWidth", 3000.0, 1.0, 100000.0);
        CFG_MIN_OCEAN_WIDTH = b.comment("Minimum total water gap in blocks between two maximum-sized continents, before the coastline warp. Coasts that come too close also draw back from each other: at 350 the next continent is about 2450 blocks away on average and at least 1500. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("minimumOceanWidth", 350.0, 0.0, 100000.0);
        CFG_MAX_OCEAN_FRAC = b.comment("Approximate upper limit on the fraction of the world covered by ocean. 1.0 disables the limit; a lower limit grows the continents and closes the sea between them. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("maximumOceanFraction", 1.0, 0.0, 1.0);
        CFG_MIN_ISLAND_WIDTH = b.comment("Distance in blocks from an island seed to its coast. Only read when generateSeaIslands is off: those islands have sizes of their own. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("minimumIslandWidth", 150.0, 1.0, 100000.0);
        CFG_MAX_ISLAND_WIDTH = b.comment("Distance in blocks from an island seed to its coast. Only read when generateSeaIslands is off: those islands have sizes of their own. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("maximumIslandWidth", 1000.0, 1.0, 100000.0);
        CFG_ISLAND_CHANCE = b.comment("Share of the islands of the open sea that are kept, 0 to 1. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("islandPlacementChance", 1.0, 0.0, 1.0);
        CFG_ISLAND_VOLCANO_CHANCE = b.comment("Chance for a large island to contain a volcano. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("largeIslandVolcanoChance", 0.15, 0.0, 1.0);
        CFG_AVG_LANDMARKS = b.comment("Approximate average number of each enabled landmark type per continent. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("averageLandmarksPerTypeAndContinent", 0.25, 0.0, 100.0);
        CFG_BIOME_SIZE_MULT = b.comment("Scales biome extent by this factor, conceptually similar to vanilla Large Biomes. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("biomeSizeMultiplier", 8.0, 0.25, 10.0);
        CFG_PER_CONT_TAINT = b.comment("Seeds Tainted Land from a per-continent budget instead of the shared small-biome field. " + WORLDGEN_WARNING)
                .worldRestart().define("perContinentTaintedLand", true);
        CFG_AVG_TAINT = b.comment("Average Tainted Land patches per continent when per-continent seeding is enabled. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("averageTaintedLandPerContinent", 0.75, 0.0, 16.0);
        CFG_ARCHIPELAGO = b.comment("Continents are mega archipelagos: Normal ones are a wide belt of big islands split by winding sounds around a mainland heart with the mountains, Sparse ones are many smaller islands close together. " + WORLDGEN_WARNING)
                .worldRestart().define("archipelagoContinents", true);
        CFG_SPARSE_SHARE = b.comment("Share of continents that are Sparse archipelagos (0 = all Normal, 1 = all Sparse). " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("sparseArchipelagoShare", 0.4, 0.0, 1.0);
        b.pop();

        b.comment("Optional north-south temperature and east-west humidity climate bands (disabled by default).").push("climate_bands");
        CFG_CLIMATE_ENABLED = b.comment("Uses climate bands instead of random climate placement. " + WORLDGEN_WARNING)
                .worldRestart().define("enabled", false);
        CFG_SNOW_WIDTH = b.comment("North-south width of snow band in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("snowWidth", 6000.0, 256.0, 1000000.0);
        CFG_COLD_WIDTH = b.comment("North-south width of cold band in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("coldWidth", 6000.0, 256.0, 1000000.0);
        CFG_HOT_WIDTH = b.comment("North-south width of hot/wet band in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("hotWidth", 12000.0, 256.0, 1000000.0);
        CFG_HUMIDITY_WIDTH = b.comment("East-west width of alternating dry/wet bands in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("humidityWidth", 6000.0, 256.0, 1000000.0);
        CFG_BLEND_WIDTH = b.comment("Width of boundary blend zone in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("blendWidth", 4000.0, 0.0, 100000.0);
        CFG_WARP_STRENGTH = b.comment("Maximum boundary waviness displacement in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("warpStrength", 1500.0, 0.0, 100000.0);
        CFG_DRIFT_STRENGTH = b.comment("Maximum large-scale band drift in blocks. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("driftStrength", 6000.0, 0.0, 100000.0);
        CFG_DRIFT_SCALE = b.comment("Approximate distance in blocks over which band drift changes. " + WORLDGEN_WARNING)
                .worldRestart().defineInRange("driftScale", 16000.0, 256.0, 1000000.0);
        b.pop();

        b.comment("Centerpieces placed on top of Novigen's landmark pillars.").push("landmark_decorations");
        CFG_TF_PORTAL_CHANCE = b.comment("Chance for an eligible river junction landmark to carry a Twilight Forest portal.")
                .defineInRange("twilightForestPortalChance", 0.25, 0.0, 1.0);
        CFG_TF_UNLIT_CHANCE = b.comment("Chance for a portal landmark to generate as an unlit water pool.")
                .defineInRange("twilightForestPortalUnlitChance", 0.5, 0.0, 1.0);
        CFG_TF_MIN_DIST = b.comment("Twilight Forest portals are not placed within this many blocks of x=0, z=0.")
                .defineInRange("twilightForestPortalMinimumSpawnDistance", 3500, 0, 30000000);
        b.pop();

        b.comment("Expert migration offsets for aligning existing worlds.").push("migration");
        CFG_BIOME_OFFSET_X = b.comment("Offsets climate and biome selection X without moving terrain noise. " + OFFSET_WARNING)
                .worldRestart().defineInRange("biomeOffsetX", 0, -30000000, 30000000);
        CFG_BIOME_OFFSET_Z = b.comment("Offsets climate and biome selection Z without moving terrain noise. " + OFFSET_WARNING)
                .worldRestart().defineInRange("biomeOffsetZ", 0, -30000000, 30000000);
        CFG_LANDMASS_OFFSET_X = b.comment("Offsets continent and island placement X without moving biome terrain noise. " + OFFSET_WARNING)
                .worldRestart().defineInRange("landmassOffsetX", 0, -30000000, 30000000);
        CFG_LANDMASS_OFFSET_Z = b.comment("Offsets continent and island placement Z without moving biome terrain noise. " + OFFSET_WARNING)
                .worldRestart().defineInRange("landmassOffsetZ", 0, -30000000, 30000000);
        b.pop();

        b.comment("Diagnostic options.").push("debug");
        CFG_WORLDGEN_DIAG = b.comment("Logs cross-chunk tree and structure generation diagnostics. Requires restart.")
                .worldRestart().define("enableWorldgenDiagnostics", false);
        b.pop();

        COMMON_SPEC = b.build();

        registerDescriptors();
    }

    private NovigenConfig() {}

    private static void registerDescriptors() {
        // Features
        addBool("enableMountainLife", "Enable Mountain Life",
                "Alpine plants, shrubs and moss on and around mountain ranges.",
                NovigenCategory.SETTINGS, true, false,
                () -> enableMountainLife, v -> enableMountainLife = v);
        addBool("enableReefLife", "Enable Coral Reefs",
                "Coral reefs in warm oceans: colonies of corals on rock and sand, with big branching corals, table corals, sea plumes, sponges and anemones.",
                NovigenCategory.SETTINGS, true, false,
                () -> enableReefLife, v -> enableReefLife = v);
        addBool("smoothSeaFloor", "Smooth Sea Floor",
                "Turns the steps of the sea floor into smooth ramps with layers of sand and gravel.",
                NovigenCategory.SETTINGS, true, false,
                () -> smoothSeaFloor, v -> smoothSeaFloor = v);
        addBool("tectonicTerrain", "Tectonic Terrain",
                "Mountains and hills shaped like Minecraft 1.18+ terrain: long ridges and valleys, rough crests, hill country between plains and ranges. Only affects chunks that are not generated yet.",
                NovigenCategory.SETTINGS, true, false,
                () -> tectonicTerrain, v -> tectonicTerrain = v);
        addBool("gpuHeight", "GPU Terrain Height (experimental)",
                "Computes terrain heights on the GPU through OpenCL. Same heights as the CPU; falls back to the CPU on any problem or when there is no GPU.",
                NovigenCategory.SETTINGS, false, false,
                () -> gpuHeight, v -> gpuHeight = v);
        addBool("enableVillageSmeltery", "Village Smeltery",
                "Adds a Tinkers' Construct smeltery next to the blacksmith of every village (needs Tinkers' Construct).",
                NovigenCategory.SETTINGS, true, false,
                () -> enableVillageSmeltery, v -> enableVillageSmeltery = v);
        addBool("enableFlightSpeedCommand", "Enable Flight Speed Command",
                "Registers Novigen's /speed <0-10> command. Takes effect on next world/server start.",
                NovigenCategory.SETTINGS, true, true,
                () -> enableFlightSpeedCommand, v -> enableFlightSpeedCommand = v);
        addBool("generateCaves", "Generate Caves",
                "Enables underground cave carving.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateCaves, v -> generateCaves = v);
        addBool("generateEmeralds", "Generate Emeralds",
                "Enables emerald ore generation in mountain biomes.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateEmeralds, v -> generateEmeralds = v);
        addBool("generateMineshafts", "Generate Mineshafts",
                "Enables mineshaft structure generation.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateMineshafts, v -> generateMineshafts = v);
        addBool("generateMountainRiverTunnels", "Mountain River Tunnels",
                "Lets rivers continue through some big mountains as tunnels with an open portal. The other mountains end the river at their foot.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateMountainRiverTunnels, v -> generateMountainRiverTunnels = v);
        addBool("generateCaveFormations", "Cave Formations",
                "Stalactites, stalagmites and columns in the stone of every cave.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateCaveFormations, v -> generateCaveFormations = v);
        addBool("generateCaveBiomes", "Ice, Sand and Volcanic Caves",
                "Ice Caves under snowy land, Sand Caves under deserts and the Highland Savanna, Volcanic Caves with lava tubes deep down. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateCaveBiomes, v -> generateCaveBiomes = v);
        addBool("generateSeaCaves", "Sea Caves",
                "Flooded caves with openings in the walls and floors of the deep oceans. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateSeaCaves, v -> generateSeaCaves = v);
        addBool("oceanLight", "Ocean Light",
                "Clearer, brighter water with a colour of its own in every ocean while you are under water.",
                NovigenCategory.SETTINGS, true, false,
                () -> oceanLight, v -> oceanLight = v);
        addBool("hotSpringSteam", "Hot Spring Steam",
                "Steam over the water of the Hot Springs.",
                NovigenCategory.SETTINGS, true, false,
                () -> hotSpringSteam, v -> hotSpringSteam = v);
        addBool("generateCaveShafts", "Small Cave Entrances",
                "Small winding ramps from the surface into the caves (never big open ravines). New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateCaveShafts, v -> generateCaveShafts = v);
        addBool("caveLinkTunnels", "Linked Cave Tunnels",
                "A second tunnel network that joins the caves into one much longer system. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> caveLinkTunnels, v -> caveLinkTunnels = v);
        addBool("generateIceCaverns", "Ice Caverns",
                "Glacier caves under snowy and icy land: shafts, river tunnels, ice halls and rooms between ice and rock. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateIceCaverns, v -> generateIceCaverns = v);
        addBool("iceCaveLight", "Ice Cave Light",
                "Weak light is teal inside the ice caves, torches stay warm. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> iceCaveLight, v -> iceCaveLight = v);
        addBool("iceCaveFog", "Ice Cave Fog",
                "A teal haze inside the ice caves, nowhere else. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> iceCaveFog, v -> iceCaveFog = v);
        addBool("dressRockCaves", "Dressed Rock Caves",
                "Moss, gravel, rubble and flowstone in ordinary caves, with ferns, glowing mushrooms, loose stones and crystals. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> dressRockCaves, v -> dressRockCaves = v);
        addBool("generateVibrantCaverns", "Vibrant Caverns",
                "Big closed green halls with a stream, under mild land. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateVibrantCaverns, v -> generateVibrantCaverns = v);
        addBool("rockCavePools", "Cave Pools",
                "Still pools, one block deep, in cave floors, only where rock holds the water on every side. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> rockCavePools, v -> rockCavePools = v);
        addBool("vibrantCavernLight", "Vibrant Cavern Light",
                "Weak light is green inside the vibrant caverns, torches stay warm. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> vibrantCavernLight, v -> vibrantCavernLight = v);
        addBool("vibrantCavernFog", "Vibrant Cavern Fog",
                "A thin haze inside the vibrant caverns, nowhere else. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> vibrantCavernFog, v -> vibrantCavernFog = v);
        addBool("generateRibbenCaves", "Ribben Caves",
                "Deep halls with red crystals and pools of Ribben Lites, below the volcanic caves and under the Acidic Plain. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateRibbenCaves, v -> generateRibbenCaves = v);
        addBool("ribbenCaveLight", "Ribben Cave Light",
                "Weak light is red inside the Ribben caves, torches stay warm. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> ribbenCaveLight, v -> ribbenCaveLight = v);
        addBool("ribbenCaveFog", "Ribben Cave Fog",
                "A thin haze inside the Ribben caves, nowhere else. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> ribbenCaveFog, v -> ribbenCaveFog = v);
        addBool("generateSeaIslands", "Sea Islands",
                "Islands of the open sea in many shapes: spires, tables, cliff terraces, mesas with dunes, headlands. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateSeaIslands, v -> generateSeaIslands = v);
        addBool("generateAcidicPlain", "Acidic Plain",
                "A lone red island far out in the ocean, with rivers of Ribben Lites that run into the sea. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateAcidicPlain, v -> generateAcidicPlain = v);
        addBool("generateSulfurCaves", "Sulfur Caves",
                "Sulfur and cinnabar caves over hot rock, with big caverns of terraced green pools and geysers. New chunks only.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateSulfurCaves, v -> generateSulfurCaves = v);
        addBool("sulfurCaveLight", "Sulfur Cave Light",
                "Weak light is pale yellow inside the sulfur caves, torches stay warm. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> sulfurCaveLight, v -> sulfurCaveLight = v);
        addBool("sulfurCaveFog", "Sulfur Cave Fog",
                "A thin haze inside the sulfur caves, nowhere else. No effect with a shader pack.",
                NovigenCategory.SETTINGS, true, false,
                () -> sulfurCaveFog, v -> sulfurCaveFog = v);
        addBool("volcanicCaveLava", "Volcanic Cave Lava",
                "Lava pools and lava-tube rivers in the Volcanic Caves, only where rock holds the lava on every side and below.",
                NovigenCategory.SETTINGS, true, false,
                () -> volcanicCaveLava, v -> volcanicCaveLava = v);
        addBool("generateCaveFluids", "Cave Fluid Pockets",
                "Allows water and lava pockets inside caves. Off by default.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateCaveFluids, v -> generateCaveFluids = v);
        addFloat("caveCavernBonus", "Cave Cavern Bonus",
                "Makes the big caverns wider (0 = vanilla 1.18+ caves, 0.1 = bigger rooms (default), 0.25 = very large halls). New chunks only.",
                NovigenCategory.SETTINGS, 0.1f, 0.0f, 0.4f, false,
                () -> caveCavernBonus, v -> caveCavernBonus = v);
        addBool("generateUndergroundLakes", "Generate Underground Lakes",
                "Enables underground water lake pockets.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateUndergroundLakes, v -> generateUndergroundLakes = v);
        addBool("generateUndergroundLavaLakes", "Generate Underground Lava Lakes",
                "Enables underground lava lake pockets.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateUndergroundLavaLakes, v -> generateUndergroundLavaLakes = v);
        addBool("generateUndergroundOil", "Generate Underground Oil",
                "Sealed blobs of GregTech oil inside solid rock.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateUndergroundOil, v -> generateUndergroundOil = v);
        addInt("undergroundOilChance", "Oil Deposit Rarity",
                "One oil deposit per this many chunks on average (lower = more oil).",
                NovigenCategory.SETTINGS, 8, 1, 1000, false,
                () -> undergroundOilChance, v -> undergroundOilChance = v);
        addBool("generateVillages", "Generate Villages",
                "Enables village structure generation.",
                NovigenCategory.SETTINGS, true, false,
                () -> generateVillages, v -> generateVillages = v);
        addBool("enableBiomesOPlentyIntegration", "Biomes O' Plenty Integration",
                "Uses Biomes O' Plenty biomes on top of Novigen's terrain layer when BOP is installed.",
                NovigenCategory.SETTINGS, true, true,
                () -> enableBiomesOPlentyIntegration, v -> enableBiomesOPlentyIntegration = v);
        addBool("enableTerralithIntegration", "Terralith Integration",
                "Uses Terralith biomes on top of Novigen's terrain layer when Terralith is installed.",
                NovigenCategory.SETTINGS, true, true,
                () -> enableTerralithIntegration, v -> enableTerralithIntegration = v);

        // Continental
        addFloat("minimumContinentWidth", "Minimum Continent Width",
                "Distance in blocks from a continent's Voronoi centre to its coast (half its size across). " + WORLDGEN_WARNING,
                NovigenCategory.CONTINENTAL, 4750f, 1f, 100000f, true,
                () -> minimumContinentWidth, v -> minimumContinentWidth = v);
        addFloat("maximumContinentWidth", "Maximum Continent Width",
                "Distance in blocks from a continent's Voronoi centre to its coast (half its size across). " + WORLDGEN_WARNING,
                NovigenCategory.CONTINENTAL, 5450f, 1f, 100000f, true,
                () -> maximumContinentWidth, v -> maximumContinentWidth = v);
        addFloat("averageOceanWidth", "Average Ocean Width",
                "Average ocean band width in blocks; continent + ocean width sets the Voronoi radius.",
                NovigenCategory.CONTINENTAL, 3000f, 1f, 100000f, true,
                () -> averageOceanWidth, v -> averageOceanWidth = v);
        addFloat("minimumOceanWidth", "Minimum Ocean Width",
                "Minimum total water gap in blocks between two maximum-sized continents, before the coastline warp. Coasts that come too close also draw back from each other: at 350 the next continent is about 2450 blocks away on average and at least 1500.",
                NovigenCategory.CONTINENTAL, 350f, 0f, 100000f, true,
                () -> minimumOceanWidth, v -> minimumOceanWidth = v);
        addFloat("maximumOceanFraction", "Maximum Ocean Fraction",
                "Approximate upper limit on world fraction covered by ocean (1.0 disables limit).",
                NovigenCategory.CONTINENTAL, 1.0f, 0f, 1f, true,
                () -> maximumOceanFraction, v -> maximumOceanFraction = v);
        addFloat("minimumIslandWidth", "Minimum Island Width",
                "Distance in blocks from an island seed to its coast. Not read while Sea Islands is on.",
                NovigenCategory.CONTINENTAL, 150f, 1f, 100000f, true,
                () -> minimumIslandWidth, v -> minimumIslandWidth = v);
        addFloat("maximumIslandWidth", "Maximum Island Width",
                "Distance in blocks from an island seed to its coast. Not read while Sea Islands is on.",
                NovigenCategory.CONTINENTAL, 1000f, 1f, 100000f, true,
                () -> maximumIslandWidth, v -> maximumIslandWidth = v);
        addFloat("islandPlacementChance", "Island Placement Chance",
                "Share of the islands of the open sea that are kept.",
                NovigenCategory.CONTINENTAL, 1.0f, 0f, 1f, true,
                () -> islandPlacementChance, v -> islandPlacementChance = v);
        addFloat("largeIslandVolcanoChance", "Large Island Volcano Chance",
                "Chance for a large island to contain a volcano.",
                NovigenCategory.CONTINENTAL, 0.15f, 0f, 1f, true,
                () -> largeIslandVolcanoChance, v -> largeIslandVolcanoChance = v);
        addFloat("averageLandmarksPerTypeAndContinent", "Landmarks Per Type / Continent",
                "Approximate average number of each enabled landmark type per continent.",
                NovigenCategory.CONTINENTAL, 0.25f, 0f, 100f, true,
                () -> averageLandmarksPerTypeAndContinent, v -> averageLandmarksPerTypeAndContinent = v);
        addFloat("biomeSizeMultiplier", "Biome Size Multiplier",
                "Scales biome extent by this factor, similar to Large Biomes.",
                NovigenCategory.CONTINENTAL, 8.0f, 0.25f, 10f, true,
                () -> biomeSizeMultiplier, v -> biomeSizeMultiplier = v);
        addBool("perContinentTaintedLand", "Per Continent Tainted Land",
                "Seeds special/tainted patches from a per-continent budget instead of the shared small-biome field.",
                NovigenCategory.CONTINENTAL, true, true,
                () -> perContinentTaintedLand, v -> perContinentTaintedLand = v);
        addFloat("averageTaintedLandPerContinent", "Avg Tainted Land / Continent",
                "Average special/tainted patches per continent when per-continent seeding is enabled.",
                NovigenCategory.CONTINENTAL, 0.75f, 0f, 16f, true,
                () -> averageTaintedLandPerContinent, v -> averageTaintedLandPerContinent = v);
        addBool("archipelagoContinents", "Mega Archipelago Continents",
                "Continents are mega archipelagos: Normal ones are a wide belt of big islands split by winding sounds around a mainland heart with the mountains, Sparse ones are many smaller islands close together.",
                NovigenCategory.CONTINENTAL, true, true,
                () -> archipelagoContinents, v -> archipelagoContinents = v);
        addFloat("sparseArchipelagoShare", "Sparse Archipelago Share",
                "Share of continents that are Sparse archipelagos (0 = all Normal, 1 = all Sparse).",
                NovigenCategory.CONTINENTAL, 0.4f, 0f, 1f, true,
                () -> sparseArchipelagoShare, v -> sparseArchipelagoShare = v);

        // Climate Bands
        addBool("climateBandsEnabled", "Enable Climate Bands",
                "Replaces random climate placement with north-south temperature and east-west humidity bands.",
                NovigenCategory.CLIMATE_BANDS, false, true,
                () -> climateBandsEnabled, v -> climateBandsEnabled = v);
        addFloat("snowWidth", "Snow Band Width",
                "North-south width of the snow band in blocks.",
                NovigenCategory.CLIMATE_BANDS, 6000f, 256f, 1000000f, true,
                () -> snowWidth, v -> snowWidth = v);
        addFloat("coldWidth", "Cold Band Width",
                "North-south width of the cold band in blocks.",
                NovigenCategory.CLIMATE_BANDS, 6000f, 256f, 1000000f, true,
                () -> coldWidth, v -> coldWidth = v);
        addFloat("hotWidth", "Hot Band Width",
                "North-south width of the band shared by hot and wet climates in blocks.",
                NovigenCategory.CLIMATE_BANDS, 12000f, 256f, 1000000f, true,
                () -> hotWidth, v -> hotWidth = v);
        addFloat("humidityWidth", "Humidity Band Width",
                "East-west width of alternating dry and wet bands in blocks.",
                NovigenCategory.CLIMATE_BANDS, 6000f, 256f, 1000000f, true,
                () -> humidityWidth, v -> humidityWidth = v);
        addFloat("blendWidth", "Blend Width",
                "Width in blocks of the zone where climates interleave at each boundary.",
                NovigenCategory.CLIMATE_BANDS, 4000f, 0f, 100000f, true,
                () -> blendWidth, v -> blendWidth = v);
        addFloat("warpStrength", "Boundary Warp Strength",
                "Maximum displacement in blocks that makes band boundaries wavy.",
                NovigenCategory.CLIMATE_BANDS, 1500f, 0f, 100000f, true,
                () -> warpStrength, v -> warpStrength = v);
        addFloat("driftStrength", "Band Drift Strength",
                "Maximum large-scale displacement in blocks that bends bands.",
                NovigenCategory.CLIMATE_BANDS, 6000f, 0f, 100000f, true,
                () -> driftStrength, v -> driftStrength = v);
        addFloat("driftScale", "Band Drift Scale",
                "Approximate distance in blocks over which band drift changes.",
                NovigenCategory.CLIMATE_BANDS, 16000f, 256f, 1000000f, true,
                () -> driftScale, v -> driftScale = v);

        // Landmarks
        addFloat("twilightForestPortalChance", "Twilight Forest Portal Chance",
                "Chance for an eligible river junction landmark to carry a portal.",
                NovigenCategory.LANDMARKS, 0.25f, 0f, 1f, false,
                () -> twilightForestPortalChance, v -> twilightForestPortalChance = v);
        addFloat("twilightForestPortalUnlitChance", "Twilight Forest Portal Unlit Chance",
                "Chance for a portal landmark to generate as an unlit water pool.",
                NovigenCategory.LANDMARKS, 0.5f, 0f, 1f, false,
                () -> twilightForestPortalUnlitChance, v -> twilightForestPortalUnlitChance = v);
        addInt("twilightForestPortalMinimumSpawnDistance", "Portal Min Spawn Distance",
                "Portals are not placed within this many blocks of x=0, z=0.",
                NovigenCategory.LANDMARKS, 3500, 0, 30000000, false,
                () -> twilightForestPortalMinimumSpawnDistance, v -> twilightForestPortalMinimumSpawnDistance = v);

        // Migration
        addInt("biomeOffsetX", "Biome Placement Offset X",
                "Offsets climate and biome selection X without moving terrain noise. " + OFFSET_WARNING,
                NovigenCategory.MIGRATION, 0, -30000000, 30000000, true,
                () -> biomeOffsetX, v -> biomeOffsetX = v);
        addInt("biomeOffsetZ", "Biome Placement Offset Z",
                "Offsets climate and biome selection Z without moving terrain noise. " + OFFSET_WARNING,
                NovigenCategory.MIGRATION, 0, -30000000, 30000000, true,
                () -> biomeOffsetZ, v -> biomeOffsetZ = v);
        addInt("landmassOffsetX", "Landmass Placement Offset X",
                "Offsets continent and island placement X without moving biome terrain noise. " + OFFSET_WARNING,
                NovigenCategory.MIGRATION, 0, -30000000, 30000000, true,
                () -> landmassOffsetX, v -> landmassOffsetX = v);
        addInt("landmassOffsetZ", "Landmass Placement Offset Z",
                "Offsets continent and island placement Z without moving biome terrain noise. " + OFFSET_WARNING,
                NovigenCategory.MIGRATION, 0, -30000000, 30000000, true,
                () -> landmassOffsetZ, v -> landmassOffsetZ = v);

        // Debug
        addBool("enableWorldgenDiagnostics", "Enable Worldgen Diagnostics",
                "Logs cross-chunk tree and structure generation diagnostics. Requires restart.",
                NovigenCategory.DEBUG, false, true,
                () -> enableWorldgenDiagnostics, v -> enableWorldgenDiagnostics = v);
    }

    private static void addBool(
            String key, String name, String comment, NovigenCategory category,
            boolean def, boolean restart,
            java.util.function.Supplier<Boolean> getter, java.util.function.Consumer<Boolean> setter) {
        SettingEntry<Boolean> entry = new SettingEntry<>(
                key, name, comment, category, SettingEntry.ValueType.BOOLEAN,
                def, 0, 1, restart, getter, setter);
        ALL_ENTRIES.add(entry);
        BY_CATEGORY.get(category).add(entry);
    }

    private static void addFloat(
            String key, String name, String comment, NovigenCategory category,
            float def, float min, float max, boolean restart,
            java.util.function.Supplier<Float> getter, java.util.function.Consumer<Float> setter) {
        SettingEntry<Float> entry = new SettingEntry<>(
                key, name, comment, category, SettingEntry.ValueType.FLOAT,
                def, min, max, restart, getter, setter);
        ALL_ENTRIES.add(entry);
        BY_CATEGORY.get(category).add(entry);
    }

    private static void addInt(
            String key, String name, String comment, NovigenCategory category,
            int def, int min, int max, boolean restart,
            java.util.function.Supplier<Integer> getter, java.util.function.Consumer<Integer> setter) {
        SettingEntry<Integer> entry = new SettingEntry<>(
                key, name, comment, category, SettingEntry.ValueType.INTEGER,
                def, min, max, restart, getter, setter);
        ALL_ENTRIES.add(entry);
        BY_CATEGORY.get(category).add(entry);
    }

    public static List<SettingEntry<?>> getAllEntries() {
        return Collections.unmodifiableList(ALL_ENTRIES);
    }

    public static List<SettingEntry<?>> getEntries(NovigenCategory category) {
        return Collections.unmodifiableList(BY_CATEGORY.get(category));
    }

    public static void loadFromSpec() {
        enableMountainLife = CFG_MOUNTAIN_LIFE.get();
        enableReefLife = CFG_REEF_LIFE.get();
        smoothSeaFloor = CFG_SMOOTH_SEA_FLOOR.get();
        tectonicTerrain = CFG_TECTONIC.get();
        gpuHeight = CFG_GPU_HEIGHT.get();
        enableVillageSmeltery = CFG_VILLAGE_SMELTERY.get();
        enableFlightSpeedCommand = CFG_SPEED_CMD.get();
        generateCaves = CFG_CAVES.get();
        generateMountainRiverTunnels = CFG_RIVER_TUNNELS.get();
        generateCaveFluids = CFG_CAVE_FLUIDS.get();
        caveCavernBonus = CFG_CAVE_BONUS.get().floatValue();
        generateCaveFormations = CFG_CAVE_FORMATIONS.get();
        generateCaveBiomes = CFG_CAVE_BIOMES.get();
        generateSeaCaves = CFG_SEA_CAVES.get();
        oceanLight = CFG_OCEAN_LIGHT.get();
        hotSpringSteam = CFG_HOT_SPRING_STEAM.get();
        volcanicCaveLava = CFG_VOLCANIC_LAVA.get();
        generateIceCaverns = CFG_ICE_CAVERNS.get();
        iceCaveLight = CFG_ICE_CAVE_LIGHT.get();
        iceCaveFog = CFG_ICE_CAVE_FOG.get();
        dressRockCaves = CFG_ROCK_CAVES.get();
        generateVibrantCaverns = CFG_VIBRANT_CAVERNS.get();
        rockCavePools = CFG_ROCK_CAVE_POOLS.get();
        vibrantCavernLight = CFG_VIBRANT_CAVERN_LIGHT.get();
        vibrantCavernFog = CFG_VIBRANT_CAVERN_FOG.get();
        generateRibbenCaves = CFG_RIBBEN_CAVES.get();
        ribbenCaveLight = CFG_RIBBEN_CAVE_LIGHT.get();
        ribbenCaveFog = CFG_RIBBEN_CAVE_FOG.get();
        generateSeaIslands = CFG_SEA_ISLANDS.get();
        generateAcidicPlain = CFG_ACIDIC_PLAIN.get();
        generateSulfurCaves = CFG_SULFUR_CAVES.get();
        sulfurCaveLight = CFG_SULFUR_CAVE_LIGHT.get();
        sulfurCaveFog = CFG_SULFUR_CAVE_FOG.get();
        generateCaveShafts = CFG_CAVE_SHAFTS.get();
        caveLinkTunnels = CFG_CAVE_LINKS.get();
        generateEmeralds = CFG_EMERALDS.get();
        generateMineshafts = CFG_MINESHAFTS.get();
        generateUndergroundLakes = CFG_WATER_LAKES.get();
        generateUndergroundLavaLakes = CFG_LAVA_LAKES.get();
        generateUndergroundOil = CFG_OIL.get();
        undergroundOilChance = CFG_OIL_CHANCE.get();
        generateVillages = CFG_VILLAGES.get();
        enableBiomesOPlentyIntegration = CFG_BOP_INTEGRATION.get();
        enableTerralithIntegration = CFG_TERRALITH_INTEGRATION.get();

        minimumContinentWidth = CFG_MIN_CONT_WIDTH.get().floatValue();
        maximumContinentWidth = CFG_MAX_CONT_WIDTH.get().floatValue();
        averageOceanWidth = CFG_AVG_OCEAN_WIDTH.get().floatValue();
        minimumOceanWidth = CFG_MIN_OCEAN_WIDTH.get().floatValue();
        maximumOceanFraction = CFG_MAX_OCEAN_FRAC.get().floatValue();
        minimumIslandWidth = CFG_MIN_ISLAND_WIDTH.get().floatValue();
        maximumIslandWidth = CFG_MAX_ISLAND_WIDTH.get().floatValue();
        islandPlacementChance = CFG_ISLAND_CHANCE.get().floatValue();
        largeIslandVolcanoChance = CFG_ISLAND_VOLCANO_CHANCE.get().floatValue();
        averageLandmarksPerTypeAndContinent = CFG_AVG_LANDMARKS.get().floatValue();
        biomeSizeMultiplier = CFG_BIOME_SIZE_MULT.get().floatValue();
        perContinentTaintedLand = CFG_PER_CONT_TAINT.get();
        averageTaintedLandPerContinent = CFG_AVG_TAINT.get().floatValue();
        archipelagoContinents = CFG_ARCHIPELAGO.get();
        sparseArchipelagoShare = CFG_SPARSE_SHARE.get().floatValue();

        climateBandsEnabled = CFG_CLIMATE_ENABLED.get();
        snowWidth = CFG_SNOW_WIDTH.get().floatValue();
        coldWidth = CFG_COLD_WIDTH.get().floatValue();
        hotWidth = CFG_HOT_WIDTH.get().floatValue();
        humidityWidth = CFG_HUMIDITY_WIDTH.get().floatValue();
        blendWidth = CFG_BLEND_WIDTH.get().floatValue();
        warpStrength = CFG_WARP_STRENGTH.get().floatValue();
        driftStrength = CFG_DRIFT_STRENGTH.get().floatValue();
        driftScale = CFG_DRIFT_SCALE.get().floatValue();

        twilightForestPortalChance = CFG_TF_PORTAL_CHANCE.get().floatValue();
        twilightForestPortalUnlitChance = CFG_TF_UNLIT_CHANCE.get().floatValue();
        twilightForestPortalMinimumSpawnDistance = CFG_TF_MIN_DIST.get();

        biomeOffsetX = CFG_BIOME_OFFSET_X.get();
        biomeOffsetZ = CFG_BIOME_OFFSET_Z.get();
        landmassOffsetX = CFG_LANDMASS_OFFSET_X.get();
        landmassOffsetZ = CFG_LANDMASS_OFFSET_Z.get();

        enableWorldgenDiagnostics = CFG_WORLDGEN_DIAG.get();
    }

    public static void saveToSpec() {
        CFG_MOUNTAIN_LIFE.set(enableMountainLife);
        CFG_REEF_LIFE.set(enableReefLife);
        CFG_SMOOTH_SEA_FLOOR.set(smoothSeaFloor);
        CFG_TECTONIC.set(tectonicTerrain);
        CFG_GPU_HEIGHT.set(gpuHeight);
        CFG_VILLAGE_SMELTERY.set(enableVillageSmeltery);
        CFG_SPEED_CMD.set(enableFlightSpeedCommand);
        CFG_CAVES.set(generateCaves);
        CFG_RIVER_TUNNELS.set(generateMountainRiverTunnels);
        CFG_CAVE_FLUIDS.set(generateCaveFluids);
        CFG_CAVE_BONUS.set((double) caveCavernBonus);
        CFG_CAVE_FORMATIONS.set(generateCaveFormations);
        CFG_CAVE_BIOMES.set(generateCaveBiomes);
        CFG_SEA_CAVES.set(generateSeaCaves);
        CFG_OCEAN_LIGHT.set(oceanLight);
        CFG_HOT_SPRING_STEAM.set(hotSpringSteam);
        CFG_VOLCANIC_LAVA.set(volcanicCaveLava);
        CFG_ICE_CAVERNS.set(generateIceCaverns);
        CFG_ICE_CAVE_LIGHT.set(iceCaveLight);
        CFG_ICE_CAVE_FOG.set(iceCaveFog);
        CFG_ROCK_CAVES.set(dressRockCaves);
        CFG_VIBRANT_CAVERNS.set(generateVibrantCaverns);
        CFG_ROCK_CAVE_POOLS.set(rockCavePools);
        CFG_VIBRANT_CAVERN_LIGHT.set(vibrantCavernLight);
        CFG_VIBRANT_CAVERN_FOG.set(vibrantCavernFog);
        CFG_RIBBEN_CAVES.set(generateRibbenCaves);
        CFG_RIBBEN_CAVE_LIGHT.set(ribbenCaveLight);
        CFG_RIBBEN_CAVE_FOG.set(ribbenCaveFog);
        CFG_SEA_ISLANDS.set(generateSeaIslands);
        CFG_ACIDIC_PLAIN.set(generateAcidicPlain);
        CFG_SULFUR_CAVES.set(generateSulfurCaves);
        CFG_SULFUR_CAVE_LIGHT.set(sulfurCaveLight);
        CFG_SULFUR_CAVE_FOG.set(sulfurCaveFog);
        CFG_CAVE_SHAFTS.set(generateCaveShafts);
        CFG_CAVE_LINKS.set(caveLinkTunnels);
        CFG_EMERALDS.set(generateEmeralds);
        CFG_MINESHAFTS.set(generateMineshafts);
        CFG_WATER_LAKES.set(generateUndergroundLakes);
        CFG_LAVA_LAKES.set(generateUndergroundLavaLakes);
        CFG_OIL.set(generateUndergroundOil);
        CFG_OIL_CHANCE.set(undergroundOilChance);
        CFG_VILLAGES.set(generateVillages);
        CFG_BOP_INTEGRATION.set(enableBiomesOPlentyIntegration);
        CFG_TERRALITH_INTEGRATION.set(enableTerralithIntegration);

        CFG_MIN_CONT_WIDTH.set((double) minimumContinentWidth);
        CFG_MAX_CONT_WIDTH.set((double) maximumContinentWidth);
        CFG_AVG_OCEAN_WIDTH.set((double) averageOceanWidth);
        CFG_MIN_OCEAN_WIDTH.set((double) minimumOceanWidth);
        CFG_MAX_OCEAN_FRAC.set((double) maximumOceanFraction);
        CFG_MIN_ISLAND_WIDTH.set((double) minimumIslandWidth);
        CFG_MAX_ISLAND_WIDTH.set((double) maximumIslandWidth);
        CFG_ISLAND_CHANCE.set((double) islandPlacementChance);
        CFG_ISLAND_VOLCANO_CHANCE.set((double) largeIslandVolcanoChance);
        CFG_AVG_LANDMARKS.set((double) averageLandmarksPerTypeAndContinent);
        CFG_BIOME_SIZE_MULT.set((double) biomeSizeMultiplier);
        CFG_PER_CONT_TAINT.set(perContinentTaintedLand);
        CFG_AVG_TAINT.set((double) averageTaintedLandPerContinent);
        CFG_ARCHIPELAGO.set(archipelagoContinents);
        CFG_SPARSE_SHARE.set((double) sparseArchipelagoShare);

        CFG_CLIMATE_ENABLED.set(climateBandsEnabled);
        CFG_SNOW_WIDTH.set((double) snowWidth);
        CFG_COLD_WIDTH.set((double) coldWidth);
        CFG_HOT_WIDTH.set((double) hotWidth);
        CFG_HUMIDITY_WIDTH.set((double) humidityWidth);
        CFG_BLEND_WIDTH.set((double) blendWidth);
        CFG_WARP_STRENGTH.set((double) warpStrength);
        CFG_DRIFT_STRENGTH.set((double) driftStrength);
        CFG_DRIFT_SCALE.set((double) driftScale);

        CFG_TF_PORTAL_CHANCE.set((double) twilightForestPortalChance);
        CFG_TF_UNLIT_CHANCE.set((double) twilightForestPortalUnlitChance);
        CFG_TF_MIN_DIST.set(twilightForestPortalMinimumSpawnDistance);

        CFG_BIOME_OFFSET_X.set(biomeOffsetX);
        CFG_BIOME_OFFSET_Z.set(biomeOffsetZ);
        CFG_LANDMASS_OFFSET_X.set(landmassOffsetX);
        CFG_LANDMASS_OFFSET_Z.set(landmassOffsetZ);

        CFG_WORLDGEN_DIAG.set(enableWorldgenDiagnostics);

        COMMON_SPEC.save();
    }

    public static void resetCategory(NovigenCategory category) {
        for (SettingEntry<?> entry : BY_CATEGORY.get(category)) {
            entry.resetToDefault();
        }
    }

    public static void resetAll() {
        for (SettingEntry<?> entry : ALL_ENTRIES) {
            entry.resetToDefault();
        }
    }
}
