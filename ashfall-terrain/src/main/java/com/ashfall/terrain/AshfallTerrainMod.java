package com.ashfall.terrain;

import java.util.List;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.ashfall.terrain.api.AshfallTerrainApi;
import com.ashfall.terrain.api.AshfallTerrainQueryService;
import com.ashfall.terrain.api.TerrainQueryRegistry;
import com.ashfall.terrain.command.SpeedCommand;
import com.ashfall.terrain.config.AshfallConfig;
import com.ashfall.terrain.worldgen.AshfallBiomeSource;
import com.ashfall.terrain.worldgen.AshfallChunkGenerator;
import com.ashfall.terrain.worldgen.RemoveOptionalFeaturesBiomeModifier;

@Mod(AshfallTerrainApi.MOD_ID)
public class AshfallTerrainMod {

    public static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, AshfallTerrainApi.MOD_ID);

    public static final DeferredRegister<MapCodec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, AshfallTerrainApi.MOD_ID);

    public static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOME_MODIFIER_SERIALIZERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, AshfallTerrainApi.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends BiomeSource>, MapCodec<AshfallBiomeSource>> ASHFALL_BIOME_SOURCE =
            BIOME_SOURCES.register("ashfall", () -> AshfallBiomeSource.CODEC);

    public static final DeferredHolder<MapCodec<? extends ChunkGenerator>, MapCodec<AshfallChunkGenerator>> ASHFALL_CHUNK_GENERATOR =
            CHUNK_GENERATORS.register("ashfall", () -> AshfallChunkGenerator.CODEC);

    public static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<RemoveOptionalFeaturesBiomeModifier>> REMOVE_OPTIONAL_FEATURES_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("remove_optional_features", () -> RemoveOptionalFeaturesBiomeModifier.CODEC);

    public AshfallTerrainMod(IEventBus modBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.LOCAL, AshfallConfig.COMMON_SPEC, "ashfall_terrain-common.toml");
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        AshfallRocks.init();
        AshfallCaveSlabs.init();
        AshfallBlocks.BLOCKS.register(modBus);
        AshfallBlocks.ITEMS.register(modBus);
        modBus.addListener(this::onCreativeTab);
        BIOME_SOURCES.register(modBus);
        CHUNK_GENERATORS.register(modBus);
        BIOME_MODIFIER_SERIALIZERS.register(modBus);

        // Register lock-free analytical terrain & hydrology query service for ashfall-lod and ashfall-seasons
        TerrainQueryRegistry.register(AshfallTerrainQueryService.INSTANCE);

        NeoForge.EVENT_BUS.addListener(this::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void onCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(AshfallBlocks.SAND_LAYER_ITEM.get());
            event.accept(AshfallBlocks.RED_SAND_LAYER_ITEM.get());
            AshfallRocks.ITEMS.values().forEach(item -> event.accept(item.get()));
            AshfallCaveSlabs.ITEMS.values().forEach(item -> event.accept(item.get()));
            for (DeferredItem<Item> item : List.of(
                    AshfallBlocks.SEA_LETTUCE_ITEM, AshfallBlocks.EELGRASS_ITEM, AshfallBlocks.BULL_KELP_ITEM,
                    AshfallBlocks.GOLDEN_KELP_ITEM, AshfallBlocks.BUTTERCUP_ITEM, AshfallBlocks.HEATHER_ITEM,
                    AshfallBlocks.WILD_LAVENDER_ITEM, AshfallBlocks.YARROW_ITEM, AshfallBlocks.SEDGE_ITEM,
                    AshfallBlocks.FOXGLOVE_ITEM, AshfallBlocks.FIREWEED_ITEM, AshfallBlocks.CATTAIL_ITEM,
                    AshfallBlocks.GOLDENROD_ITEM, AshfallBlocks.PRIMROSE_ITEM, AshfallBlocks.PULSATILLA_ITEM)) {
                event.accept(item.get());
            }
        }
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == AshfallConfig.COMMON_SPEC) {
            AshfallConfig.loadFromSpec();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == AshfallConfig.COMMON_SPEC) {
            AshfallConfig.loadFromSpec();
        }
    }

    private void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            if (serverLevel.getChunkSource().getGenerator() instanceof AshfallChunkGenerator gen) {
                gen.getAshfallBiomeSource().initForSeed(serverLevel.getSeed());
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        if (AshfallConfig.enableFlightSpeedCommand) {
            SpeedCommand.register(event.getDispatcher());
        }
    }
}
