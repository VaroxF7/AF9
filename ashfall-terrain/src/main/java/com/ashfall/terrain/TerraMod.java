package com.ashfall.terrain;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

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

    public static final DeferredRegister<Codec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, TerraApi.MOD_ID);

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, TerraApi.MOD_ID);

    public static final DeferredRegister<Codec<? extends BiomeModifier>> BIOME_MODIFIER_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, TerraApi.MOD_ID);

    public static final RegistryObject<Codec<TerraBiomeSource>> TERRA_BIOME_SOURCE =
            BIOME_SOURCES.register("ashfall_terrain", () -> TerraBiomeSource.CODEC);

    public static final RegistryObject<Codec<TerraChunkGenerator>> TERRA_CHUNK_GENERATOR =
            CHUNK_GENERATORS.register("ashfall_terrain", () -> TerraChunkGenerator.CODEC);

    public static final RegistryObject<Codec<RemoveOptionalFeaturesBiomeModifier>> REMOVE_OPTIONAL_FEATURES_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("remove_optional_features", () -> RemoveOptionalFeaturesBiomeModifier.CODEC);

    public static final RegistryObject<Codec<OptionalSpawnsBiomeModifier>> OPTIONAL_SPAWNS_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("add_optional_spawns", () -> OptionalSpawnsBiomeModifier.CODEC);

    /**
     * Legacy registry names. Terra was called rwg2 until the rename; worlds saved before it still name the chunk generator
     * and biome source "rwg2:rwg2" in level.dat, so the old ids stay registered as aliases of the same codecs.
     */
    private static final String LEGACY_NAMESPACE = "rwg2";

    public static final DeferredRegister<Codec<? extends BiomeSource>> LEGACY_BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, LEGACY_NAMESPACE);

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> LEGACY_CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, LEGACY_NAMESPACE);

    static {
        LEGACY_BIOME_SOURCES.register("rwg2", () -> TerraBiomeSource.CODEC);
        LEGACY_CHUNK_GENERATORS.register("rwg2", () -> TerraChunkGenerator.CODEC);
    }

    public TerraMod() {
        migrateLegacyConfig();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, TerraConfig.COMMON_SPEC, "ashfall_terrain-common.toml");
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
        if (net.minecraftforge.fml.ModList.get().isLoaded("dynamictrees")) com.ashfall.terrain.compat.dt.CoralTrees.register(modBus);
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
        LEGACY_BIOME_SOURCES.register(modBus);
        LEGACY_CHUNK_GENERATORS.register(modBus);

        // client-only work is in its own class: a client class named in this one (even inside a lambda) is loaded by the verifier and Forge refuses that on a dedicated server
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> com.ashfall.terrain.client.TerraClientInit::register);

        MinecraftForge.EVENT_BUS.addListener(this::onLevelLoad);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(com.ashfall.terrain.worldgen.TerraTreeSeeding::install));
    }

    private void onCreativeTab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) {
            TerraSeaAnimals.EGG_ITEMS.forEach(event::accept);
            TerraCaveAnimals.ITEMS.forEach(event::accept);
        }
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(TerraBlocks.GRAVEL_LAYER_ITEM);
            event.accept(TerraBlocks.SAND_LAYER_ITEM);
            event.accept(TerraBlocks.RED_SAND_LAYER_ITEM);
            event.accept(TerraBlocks.DUNE_SAND_ITEM);
            event.accept(TerraBlocks.DUNE_SAND_LAYER_ITEM);
            TerraRocks.ITEMS.values().forEach(event::accept);
            TerraCaveSlabs.ITEMS.values().forEach(event::accept);
            TerraFormations.ITEMS.values().forEach(event::accept);
            event.accept(TerraFormations.ICE_ITEM);
            TerraRedRocks.ITEMS.forEach(event::accept);
            TerraIceCaveBlocks.ITEMS.forEach(event::accept);
            TerraRockCaveBlocks.ITEMS.forEach(event::accept);
            TerraRibbenBlocks.ITEMS.forEach(event::accept);
            TerraSulfurBlocks.ITEMS.forEach(event::accept);
            TerraReefCorals.ITEMS.forEach(event::accept);
            TerraCorals.ITEMS.forEach(event::accept);
            TerraSeaBlocks.ITEMS.forEach(event::accept);
            TerraHotSpringBlocks.ITEMS.forEach(event::accept);
            for (net.minecraftforge.registries.RegistryObject<net.minecraft.world.item.Item> item : java.util.List.of(
                    TerraBlocks.SEA_LETTUCE_ITEM, TerraBlocks.EELGRASS_ITEM, TerraBlocks.SARGASSUM_ITEM, TerraBlocks.BULL_KELP_ITEM,
                    TerraBlocks.GOLDEN_KELP_ITEM, TerraBlocks.BUTTERCUP_ITEM, TerraBlocks.HEATHER_ITEM,
                    TerraBlocks.WILD_LAVENDER_ITEM, TerraBlocks.YARROW_ITEM, TerraBlocks.SEDGE_ITEM,
                    TerraBlocks.FOXGLOVE_ITEM, TerraBlocks.FIREWEED_ITEM, TerraBlocks.CATTAIL_ITEM, TerraBlocks.GOLDENROD_ITEM, TerraBlocks.PRIMROSE_ITEM, TerraBlocks.PULSATILLA_ITEM)) {
                event.accept(item);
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
            java.nio.file.Path dir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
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
