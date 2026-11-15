package rwg2.worldgen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraftforge.server.ServerLifecycleHooks;

import rwg2.config.Rwg2Config;
import rwg2.util.CellNoise;
import rwg2.util.ContinentalNoise;
import rwg2.util.NoiseGenerator;
import rwg2.util.OpenSimplexNoise;
import rwg2.util.PerlinNoise;

/**
 * 1.20.1 BiomeSource implementing RWG2's continental distance field, islands,
 * volcanoes, and biome placement mapped to vanilla 1.20.1 and Biomes O' Plenty biomes.
 */
public class RwgBiomeSource extends BiomeSource {

    public static final Codec<RwgBiomeSource> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RegistryOps.retrieveGetter(Registries.BIOME),
            Codec.BOOL.optionalFieldOf("continental", true).forGetter(s -> s.continental)
    ).apply(instance, RwgBiomeSource::new));

    private static final float SHALLOW_OCEAN_WIDTH = 300f;

    private final HolderGetter<Biome> biomeRegistry;
    private final Set<ResourceKey<Biome>> availableBiomeKeys;
    private final boolean continental;

    // Resolved vanilla biome holders
    private final Holder<Biome> ocean;
    private final Holder<Biome> deepOcean;
    private final Holder<Biome> frozenOcean;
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
    private final Holder<Biome> badlands;
    private final Holder<Biome> erodedBadlands;
    private final Holder<Biome> jungle;
    private final Holder<Biome> sparseJungle;
    private final Holder<Biome> swamp;
    private final Holder<Biome> mangroveSwamp;
    private final Holder<Biome> jaggedPeaks;
    private final Holder<Biome> stonyPeaks;
    private final Holder<Biome> windsweptHills;

    // Optional Biomes O' Plenty holders (empty if BOP is not installed)
    private final Optional<Holder<Biome>> bopVolcano;
    private final Optional<Holder<Biome>> bopVolcanicPlains;
    private final Optional<Holder<Biome>> bopDuneBeach;
    private final Optional<Holder<Biome>> bopGravelBeach;

    private final List<Holder<Biome>> bopSnowBiomes;
    private final List<Holder<Biome>> bopColdBiomes;
    private final List<Holder<Biome>> bopMountainBiomes;
    private final List<Holder<Biome>> bopTemperateBiomes;
    private final List<Holder<Biome>> bopSwampBiomes;
    private final List<Holder<Biome>> bopHotWetBiomes;
    private final List<Holder<Biome>> bopSavannaBiomes;
    private final List<Holder<Biome>> bopAridBiomes;

    private final List<Holder<Biome>> allBiomes;

    private volatile long activeSeed = Long.MIN_VALUE;
    private volatile ContinentalNoise continents;
    private volatile NoiseGenerator terrainNoise;
    private volatile NoiseGenerator climateNoise;
    private volatile CellNoise biomeCell;

    public RwgBiomeSource(HolderGetter<Biome> biomeRegistry, boolean continental) {
        this.biomeRegistry = biomeRegistry;
        this.availableBiomeKeys = new HashSet<>();
        if (biomeRegistry instanceof HolderLookup.RegistryLookup<Biome> lookup) {
            lookup.listElementIds().forEach(this.availableBiomeKeys::add);
        }
        this.continental = continental;

        this.ocean = get(Biomes.OCEAN);
        this.deepOcean = get(Biomes.DEEP_OCEAN);
        this.frozenOcean = get(Biomes.FROZEN_OCEAN);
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
        this.badlands = get(Biomes.BADLANDS);
        this.erodedBadlands = get(Biomes.ERODED_BADLANDS);
        this.jungle = get(Biomes.JUNGLE);
        this.sparseJungle = get(Biomes.SPARSE_JUNGLE);
        this.swamp = get(Biomes.SWAMP);
        this.mangroveSwamp = get(Biomes.MANGROVE_SWAMP);
        this.jaggedPeaks = get(Biomes.JAGGED_PEAKS);
        this.stonyPeaks = get(Biomes.STONY_PEAKS);
        this.windsweptHills = get(Biomes.WINDSWEPT_HILLS);

        this.bopVolcano = getBop("volcano");
        this.bopVolcanicPlains = getBop("volcanic_plains");
        this.bopDuneBeach = getBop("dune_beach");
        this.bopGravelBeach = getBop("gravel_beach");

        this.bopSnowBiomes = collectBop(
                "snowy_coniferous_forest", "snowy_fir_clearing", "snowy_maple_woods",
                "snowblossom_grove", "wintry_origin_valley", "auroral_garden");
        this.bopColdBiomes = collectBop(
                "coniferous_forest", "fir_clearing", "tundra", "cold_desert",
                "muskeg", "bog", "highland", "moor", "maple_woods", "redwood_forest");
        this.bopMountainBiomes = collectBop(
                "crag", "jade_cliffs", "highland");
        this.bopTemperateBiomes = collectBop(
                "aspen_glade", "field", "forested_field", "grassland", "lavender_field",
                "mystic_grove", "old_growth_woodland", "orchard", "origin_valley",
                "pasture", "prairie", "pumpkin_patch", "seasonal_forest", "woodland",
                "ominous_woods", "dead_forest", "old_growth_dead_forest");
        this.bopSwampBiomes = collectBop(
                "bayou", "marsh", "wetland", "floodplain");
        this.bopHotWetBiomes = collectBop(
                "rainforest", "rocky_rainforest", "tropics", "overgrown_greens", "fungal_jungle");
        this.bopSavannaBiomes = collectBop(
                "lush_savanna", "mediterranean_forest", "scrubland", "rocky_shrubland",
                "shrubland", "dryland");
        this.bopAridBiomes = collectBop(
                "lush_desert", "wasteland", "wasteland_steppe");

        Set<Holder<Biome>> unique = new LinkedHashSet<>(List.of(
                ocean, deepOcean, frozenOcean, beach, snowyBeach, stonyShore, river, frozenRiver,
                snowyPlains, iceSpikes, snowyTaiga, taiga, oldGrowthPineTaiga,
                plains, sunflowerPlains, meadow, forest, birchForest, darkForest,
                savanna, windsweptSavanna, desert, badlands, erodedBadlands,
                jungle, sparseJungle, swamp, mangroveSwamp,
                jaggedPeaks, stonyPeaks, windsweptHills
        ));
        bopVolcano.ifPresent(unique::add);
        bopVolcanicPlains.ifPresent(unique::add);
        bopDuneBeach.ifPresent(unique::add);
        bopGravelBeach.ifPresent(unique::add);
        unique.addAll(bopSnowBiomes);
        unique.addAll(bopColdBiomes);
        unique.addAll(bopMountainBiomes);
        unique.addAll(bopTemperateBiomes);
        unique.addAll(bopSwampBiomes);
        unique.addAll(bopHotWetBiomes);
        unique.addAll(bopSavannaBiomes);
        unique.addAll(bopAridBiomes);
        this.allBiomes = List.copyOf(unique);
    }

    private Holder<Biome> get(ResourceKey<Biome> key) {
        return biomeRegistry.getOrThrow(key);
    }

    private Optional<Holder<Biome>> getBop(String id) {
        ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, new ResourceLocation("biomesoplenty", id));
        if (!availableBiomeKeys.contains(key)) {
            return Optional.empty();
        }
        return biomeRegistry.get(key).filter(Holder.Reference::isBound).map(ref -> ref);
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
        if (this.activeSeed == seed && this.continents != null) {
            return;
        }
        synchronized (this) {
            if (this.activeSeed == seed && this.continents != null) {
                return;
            }
            this.continents = continental ? new ContinentalNoise(seed) : null;
            this.terrainNoise = new OpenSimplexNoise(seed ^ 0x9E3779B97F4A7C15L);
            this.climateNoise = new PerlinNoise(seed ^ 0xBF58476D1CE4E5B9L);
            this.biomeCell = new CellNoise(seed ^ 0x94D049BB133111EBL, (short) 0);
            this.activeSeed = seed;
        }
    }

    private void ensureInitialized() {
        if (this.terrainNoise == null) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            long seed = server != null ? server.getWorldData().worldGenOptions().seed() : 0L;
            initForSeed(seed);
        }
    }

    public ContinentalNoise getContinents() {
        ensureInitialized();
        return continents;
    }

    public NoiseGenerator getTerrainNoise() {
        ensureInitialized();
        return terrainNoise;
    }

    public CellNoise getBiomeCell() {
        ensureInitialized();
        return biomeCell;
    }

    @Override
    protected Codec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return allBiomes.stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
        ensureInitialized();
        int blockX = quartX << 2;
        int blockZ = quartZ << 2;
        return getBiomeAtBlock(blockX, blockZ);
    }

    public Holder<Biome> getBiomeAtBlock(int blockX, int blockZ) {
        ensureInitialized();
        boolean useBop = Rwg2Config.enableBiomesOPlentyIntegration;
        double bx = blockX + Rwg2Config.biomeOffsetX;
        double bz = blockZ + Rwg2Config.biomeOffsetZ;

        double scale = Math.max(0.25, Rwg2Config.biomeSizeMultiplier);
        double temp = climateNoise.noise2((float) (bx / (1800.0 * scale)), (float) (bz / (1800.0 * scale)));
        double rain = climateNoise.noise2((float) ((bx + 12345.0) / (1600.0 * scale)), (float) ((bz - 54321.0) / (1600.0 * scale)));
        double detail = clamp01(biomeCell.noise(bx / (480.0 * scale), bz / (480.0 * scale), 1.0));
        double subDetail = clamp01((climateNoise.noise2((float) (bx / (420.0 * scale)), (float) (bz / (420.0 * scale))) + 1.0) * 0.5);

        if (continental && continents != null) {
            int lx = blockX + Rwg2Config.landmassOffsetX;
            int lz = blockZ + Rwg2Config.landmassOffsetZ;
            float coastDist = continents.getValue(lx, lz);
            if (coastDist < 0.0f) {
                if (coastDist < -SHALLOW_OCEAN_WIDTH) {
                    return temp < -0.42 ? frozenOcean : deepOcean;
                }
                return temp < -0.45 ? frozenOcean : ocean;
            }

            // Volcanoes on continents and large islands
            long packed = continents.getVolcanoCoordinates(lx, lz);
            if (packed != Long.MIN_VALUE) {
                float vx = ContinentalNoise.unpackVolcanoX(packed);
                float vz = ContinentalNoise.unpackVolcanoY(packed);
                double dist = Math.hypot(lx - vx, lz - vz);
                if (dist < ContinentalNoise.VOLCANO_RADIUS * 0.65) {
                    if (useBop && bopVolcano.isPresent()) return bopVolcano.get();
                    return stonyPeaks;
                }
                if (dist < ContinentalNoise.VOLCANO_RADIUS && useBop && bopVolcanicPlains.isPresent()) {
                    return bopVolcanicPlains.get();
                }
            }

            if (coastDist < 28.0f) {
                if (temp < -0.35) return snowyBeach;
                if (detail > 0.65) {
                    return useBop && bopGravelBeach.isPresent() && subDetail > 0.4 ? bopGravelBeach.get() : stonyShore;
                }
                if (useBop && bopDuneBeach.isPresent() && subDetail > 0.55) {
                    return bopDuneBeach.get();
                }
                return beach;
            }
        }

        // Narrow rivers (never inside mountain ranges, see RwgTerrain.riverChannel)
        if (continental && RwgTerrain.riverChannel(terrainNoise, blockX, blockZ) > 0.5f) {
            return temp < -0.38 ? frozenRiver : river;
        }

        // Mountain ridges from OpenSimplex
        float ridge = RwgTerrain.mountainMask(terrainNoise, blockX, blockZ);
        if (ridge > 0.3f && detail > 0.2) {
            if (useBop && !bopMountainBiomes.isEmpty() && subDetail > 0.35 && temp >= -0.25) {
                return pickFrom(bopMountainBiomes, subDetail);
            }
            if (temp < -0.2) return jaggedPeaks;
            return detail > 0.65 ? stonyPeaks : windsweptHills;
        }

        // Snow / Polar
        if (temp < -0.38) {
            if (useBop && !bopSnowBiomes.isEmpty() && subDetail > 0.30) {
                return pickFrom(bopSnowBiomes, detail);
            }
            if (detail > 0.78) return iceSpikes;
            if (rain > 0.1) return snowyTaiga;
            return snowyPlains;
        }

        // Cold / Boreal
        if (temp < -0.05) {
            if (useBop && !bopColdBiomes.isEmpty() && subDetail > 0.25) {
                return pickFrom(bopColdBiomes, detail);
            }
            if (rain > 0.25) return oldGrowthPineTaiga;
            if (rain > -0.15) return taiga;
            return detail > 0.5 ? meadow : plains;
        }

        // Temperate
        if (temp < 0.32) {
            if (rain > 0.42) {
                if (useBop && !bopSwampBiomes.isEmpty() && subDetail > 0.25) {
                    return pickFrom(bopSwampBiomes, detail);
                }
                return swamp;
            }
            if (useBop && !bopTemperateBiomes.isEmpty() && subDetail > 0.22) {
                return pickFrom(bopTemperateBiomes, detail);
            }
            if (rain > 0.15) {
                if (detail > 0.68) return darkForest;
                return detail > 0.35 ? birchForest : forest;
            }
            return detail > 0.7 ? sunflowerPlains : plains;
        }

        // Hot / Wet
        if (rain > 0.35) {
            if (useBop && !bopHotWetBiomes.isEmpty() && subDetail > 0.25) {
                return pickFrom(bopHotWetBiomes, detail);
            }
            return detail > 0.6 ? mangroveSwamp : (detail > 0.25 ? jungle : sparseJungle);
        }

        // Hot / Savanna
        if (rain > -0.05) {
            if (useBop && !bopSavannaBiomes.isEmpty() && subDetail > 0.25) {
                return pickFrom(bopSavannaBiomes, detail);
            }
            return detail > 0.72 ? windsweptSavanna : savanna;
        }

        // Arid
        if (useBop && !bopAridBiomes.isEmpty() && subDetail > 0.30) {
            return pickFrom(bopAridBiomes, detail);
        }
        if (detail > 0.68) {
            return detail > 0.84 ? erodedBadlands : badlands;
        }
        return desert;
    }

    private static Holder<Biome> pickFrom(List<Holder<Biome>> pool, double t) {
        int idx = Math.min(pool.size() - 1, Math.max(0, (int) Math.floor(t * pool.size())));
        return pool.get(idx);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(0.999999, v));
    }
}
