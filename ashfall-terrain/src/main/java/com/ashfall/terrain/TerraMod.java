package com.ashfall.terrain;

import net.minecraft.resources.Identifier;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import com.ashfall.terrain.registry.Register;
import com.ashfall.terrain.registry.RegistryObject;

import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.command.SpeedCommand;
import com.ashfall.terrain.compat.CompatPacks;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.entity.TerraCaveAnimals;
import com.ashfall.terrain.entity.TerraSeaAnimals;
import com.ashfall.terrain.worldgen.TerraBiomeSource;
import com.ashfall.terrain.worldgen.TerraChunkGenerator;
import com.ashfall.terrain.worldgen.OptionalSpawnsBiomeModifier;
import com.ashfall.terrain.worldgen.RemoveOptionalFeaturesBiomeModifier;

@Mod(TerraApi.MOD_ID)
public class TerraMod {

    public static final Register<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            Register.create(Registries.BIOME_SOURCE, TerraApi.MOD_ID);

    public static final Register<MapCodec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            Register.create(Registries.CHUNK_GENERATOR, TerraApi.MOD_ID);

    public static final Register<MapCodec<? extends BiomeModifier>> BIOME_MODIFIER_SERIALIZERS =
            Register.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, TerraApi.MOD_ID);

    public static final RegistryObject<MapCodec<TerraBiomeSource>> TERRA_BIOME_SOURCE =
            BIOME_SOURCES.register("ashfall_terrain", () -> TerraBiomeSource.CODEC);

    public static final RegistryObject<MapCodec<TerraChunkGenerator>> TERRA_CHUNK_GENERATOR =
            CHUNK_GENERATORS.register("ashfall_terrain", () -> TerraChunkGenerator.CODEC);

    public static final RegistryObject<MapCodec<RemoveOptionalFeaturesBiomeModifier>> REMOVE_OPTIONAL_FEATURES_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("remove_optional_features", () -> RemoveOptionalFeaturesBiomeModifier.CODEC);

    public static final RegistryObject<MapCodec<OptionalSpawnsBiomeModifier>> OPTIONAL_SPAWNS_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("add_optional_spawns", () -> OptionalSpawnsBiomeModifier.CODEC);

    /**
     * Legacy registry names. Terra was called rwg2 and then novigen; worlds saved in those days still name the chunk generator and biome source
     * "rwg2:rwg2" or "novigen:novigen" in level.dat, so the old ids lead to the same codecs.
     */
    private static final java.util.List<Identifier> LEGACY_IDS =
            java.util.List.of(Identifier.fromNamespaceAndPath("rwg2", "rwg2"), Identifier.fromNamespaceAndPath("novigen", "novigen"));

    static {
        for (Identifier old : LEGACY_IDS) {
            BIOME_SOURCES.addAlias(old, TERRA_BIOME_SOURCE.getId());
            CHUNK_GENERATORS.addAlias(old, TERRA_CHUNK_GENERATOR.getId());
        }
    }

    public TerraMod(IEventBus modBus, ModContainer container) {
        migrateLegacyConfig();

        container.registerConfig(ModConfig.Type.LOCAL, TerraConfig.COMMON_SPEC, "ashfall_terrain-common.toml");
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        TerraRocks.init();
        TerraCaveSlabs.init();
        TerraRedRocks.init();
        TerraFormations.init();
        TerraIceCaveBlocks.init();
        TerraRockCaveBlocks.init();
        TerraRibbenBlocks.init(modBus);
        TerraSulfurBlocks.init();
        TerraReefCorals.init();
        TerraCorals.init();
        TerraSeaBlocks.init();
        TerraHotSpringBlocks.init(modBus);
        if (net.neoforged.fml.ModList.get().isLoaded("dynamictrees")) com.ashfall.terrain.compat.dt.CoralTrees.register(modBus);
        TerraCaveAnimals.register(modBus);
        TerraBlocks.BLOCKS.register(modBus);
        TerraBlocks.ITEMS.register(modBus);
        TerraSulfurBlocks.BLOCK_ENTITIES.register(modBus);
        TerraSeaAnimals.register(modBus);
        modBus.addListener(this::onCreativeTab);
        modBus.addListener(CompatPacks::onAddPackFinders);
        BIOME_SOURCES.register(modBus);
        CHUNK_GENERATORS.register(modBus);
        BIOME_MODIFIER_SERIALIZERS.register(modBus);

        // client-only work is in its own class: a client class named in this one (even inside a lambda) is loaded by the verifier and NeoForge refuses that on a dedicated server
        if (FMLEnvironment.getDist() == Dist.CLIENT) com.ashfall.terrain.client.TerraClientInit.register(modBus, container);

        NeoForge.EVENT_BUS.addListener(this::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(com.ashfall.terrain.worldgen.TerraTreeSeeding::install));
    }

    private void onCreativeTab(net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) {
            TerraSeaAnimals.EGG_ITEMS.forEach(item -> event.accept(item.get()));
            TerraCaveAnimals.ITEMS.forEach(item -> event.accept(item.get()));
        }
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(TerraBlocks.GRAVEL_LAYER_ITEM.get());
            event.accept(TerraBlocks.SAND_LAYER_ITEM.get());
            event.accept(TerraBlocks.RED_SAND_LAYER_ITEM.get());
            event.accept(TerraBlocks.DUNE_SAND_ITEM.get());
            event.accept(TerraBlocks.DUNE_SAND_LAYER_ITEM.get());
            TerraRocks.ITEMS.values().forEach(item -> event.accept(item.get()));
            TerraCaveSlabs.ITEMS.values().forEach(item -> event.accept(item.get()));
            TerraFormations.ITEMS.values().forEach(item -> event.accept(item.get()));
            event.accept(TerraFormations.ICE_ITEM.get());
            TerraRedRocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraIceCaveBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraRockCaveBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraRibbenBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraSulfurBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraReefCorals.ITEMS.forEach(item -> event.accept(item.get()));
            TerraCorals.ITEMS.forEach(item -> event.accept(item.get()));
            TerraSeaBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            TerraHotSpringBlocks.ITEMS.forEach(item -> event.accept(item.get()));
            for (com.ashfall.terrain.registry.RegistryObject<net.minecraft.world.item.Item> item : java.util.List.of(
                    TerraBlocks.SEA_LETTUCE_ITEM, TerraBlocks.EELGRASS_ITEM, TerraBlocks.SARGASSUM_ITEM, TerraBlocks.BULL_KELP_ITEM,
                    TerraBlocks.GOLDEN_KELP_ITEM, TerraBlocks.BUTTERCUP_ITEM, TerraBlocks.HEATHER_ITEM,
                    TerraBlocks.WILD_LAVENDER_ITEM, TerraBlocks.YARROW_ITEM, TerraBlocks.SEDGE_ITEM,
                    TerraBlocks.FOXGLOVE_ITEM, TerraBlocks.FIREWEED_ITEM, TerraBlocks.CATTAIL_ITEM, TerraBlocks.GOLDENROD_ITEM, TerraBlocks.PRIMROSE_ITEM, TerraBlocks.PULSATILLA_ITEM)) {
                event.accept(item.get());
            }
        }
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == TerraConfig.COMMON_SPEC) {
            TerraConfig.loadFromSpec();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == TerraConfig.COMMON_SPEC) {
            TerraConfig.loadFromSpec();
        }
    }

    private void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            if (serverLevel.getChunkSource().getGenerator() instanceof TerraChunkGenerator terraGen) {
                terraGen.getTerraBiomeSource().initForSeed(serverLevel.getSeed());
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        if (TerraConfig.enableFlightSpeedCommand) {
            SpeedCommand.register(event.getDispatcher());
        }
    }

    /** Copies the pre-rename rwg2-common.toml to ashfall_terrain-common.toml once, so existing settings carry over, and moves shipped continent sizes to the current ones. */
    private static void migrateLegacyConfig() {
        try {
            java.nio.file.Path dir = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get();
            java.nio.file.Path legacy = dir.resolve("rwg2-common.toml");
            java.nio.file.Path current = dir.resolve("ashfall_terrain-common.toml");
            if (java.nio.file.Files.exists(legacy) && !java.nio.file.Files.exists(current)) {
                String text = java.nio.file.Files.readString(legacy).replace("continental_rwg", "continental_terra");
                java.nio.file.Files.writeString(current, text);
            }
            if (java.nio.file.Files.exists(current)) {
                String text = java.nio.file.Files.readString(current);
                String upgraded = com.ashfall.terrain.config.ContinentSizeUpgrade.upgrade(text);
                if (!upgraded.equals(text)) java.nio.file.Files.writeString(current, upgraded);
            }
        } catch (Exception e) {
            // best effort: fall back to defaults
        }
    }
}
