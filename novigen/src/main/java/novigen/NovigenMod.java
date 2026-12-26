package novigen;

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

import novigen.api.NovigenApi;
import novigen.command.SpeedCommand;
import novigen.compat.CompatPacks;
import novigen.config.NovigenConfig;
import novigen.entity.NovigenCaveAnimals;
import novigen.entity.NovigenSeaAnimals;
import novigen.worldgen.NovigenBiomeSource;
import novigen.worldgen.NovigenChunkGenerator;
import novigen.worldgen.OptionalSpawnsBiomeModifier;
import novigen.worldgen.RemoveOptionalFeaturesBiomeModifier;

@Mod(NovigenApi.MOD_ID)
public class NovigenMod {

    public static final DeferredRegister<Codec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, NovigenApi.MOD_ID);

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, NovigenApi.MOD_ID);

    public static final DeferredRegister<Codec<? extends BiomeModifier>> BIOME_MODIFIER_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, NovigenApi.MOD_ID);

    public static final RegistryObject<Codec<NovigenBiomeSource>> NOVIGEN_BIOME_SOURCE =
            BIOME_SOURCES.register("novigen", () -> NovigenBiomeSource.CODEC);

    public static final RegistryObject<Codec<NovigenChunkGenerator>> NOVIGEN_CHUNK_GENERATOR =
            CHUNK_GENERATORS.register("novigen", () -> NovigenChunkGenerator.CODEC);

    public static final RegistryObject<Codec<RemoveOptionalFeaturesBiomeModifier>> REMOVE_OPTIONAL_FEATURES_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("remove_optional_features", () -> RemoveOptionalFeaturesBiomeModifier.CODEC);

    public static final RegistryObject<Codec<OptionalSpawnsBiomeModifier>> OPTIONAL_SPAWNS_MODIFIER =
            BIOME_MODIFIER_SERIALIZERS.register("add_optional_spawns", () -> OptionalSpawnsBiomeModifier.CODEC);

    /**
     * Legacy registry names. Novigen was called rwg2 until the rename; worlds saved before it still name the chunk generator
     * and biome source "rwg2:rwg2" in level.dat, so the old ids stay registered as aliases of the same codecs.
     */
    private static final String LEGACY_NAMESPACE = "rwg2";

    public static final DeferredRegister<Codec<? extends BiomeSource>> LEGACY_BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, LEGACY_NAMESPACE);

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> LEGACY_CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, LEGACY_NAMESPACE);

    static {
        LEGACY_BIOME_SOURCES.register("rwg2", () -> NovigenBiomeSource.CODEC);
        LEGACY_CHUNK_GENERATORS.register("rwg2", () -> NovigenChunkGenerator.CODEC);
    }

    public NovigenMod() {
        migrateLegacyConfig();
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, NovigenConfig.COMMON_SPEC, "novigen-common.toml");
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        NovigenRocks.init();
        NovigenCaveSlabs.init();
        NovigenRedRocks.init();
        NovigenFormations.init();
        NovigenIceCaveBlocks.init();
        NovigenRockCaveBlocks.init();
        NovigenRibbenBlocks.init(modBus);
        NovigenSulfurBlocks.init();
        NovigenReefCorals.init();
        NovigenCorals.init();
        NovigenSeaBlocks.init();
        NovigenHotSpringBlocks.init(modBus);
        if (net.minecraftforge.fml.ModList.get().isLoaded("dynamictrees")) novigen.compat.dt.CoralTrees.register(modBus);
        NovigenCaveAnimals.register(modBus);
        NovigenBlocks.BLOCKS.register(modBus);
        NovigenBlocks.ITEMS.register(modBus);
        NovigenSulfurBlocks.BLOCK_ENTITIES.register(modBus);
        NovigenSeaAnimals.register(modBus);
        modBus.addListener(this::onCreativeTab);
        modBus.addListener(CompatPacks::onAddPackFinders);
        BIOME_SOURCES.register(modBus);
        CHUNK_GENERATORS.register(modBus);
        BIOME_MODIFIER_SERIALIZERS.register(modBus);
        LEGACY_BIOME_SOURCES.register(modBus);
        LEGACY_CHUNK_GENERATORS.register(modBus);

        // client-only work is in its own class: a client class named in this one (even inside a lambda) is loaded by the verifier and Forge refuses that on a dedicated server
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> novigen.client.NovigenClientInit::register);

        MinecraftForge.EVENT_BUS.addListener(this::onLevelLoad);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(novigen.worldgen.NovigenTreeSeeding::install));
    }

    private void onCreativeTab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS) {
            NovigenSeaAnimals.EGG_ITEMS.forEach(event::accept);
            NovigenCaveAnimals.ITEMS.forEach(event::accept);
        }
        if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(NovigenBlocks.GRAVEL_LAYER_ITEM);
            event.accept(NovigenBlocks.SAND_LAYER_ITEM);
            event.accept(NovigenBlocks.RED_SAND_LAYER_ITEM);
            event.accept(NovigenBlocks.DUNE_SAND_ITEM);
            event.accept(NovigenBlocks.DUNE_SAND_LAYER_ITEM);
            NovigenRocks.ITEMS.values().forEach(event::accept);
            NovigenCaveSlabs.ITEMS.values().forEach(event::accept);
            NovigenFormations.ITEMS.values().forEach(event::accept);
            event.accept(NovigenFormations.ICE_ITEM);
            NovigenRedRocks.ITEMS.forEach(event::accept);
            NovigenIceCaveBlocks.ITEMS.forEach(event::accept);
            NovigenRockCaveBlocks.ITEMS.forEach(event::accept);
            NovigenRibbenBlocks.ITEMS.forEach(event::accept);
            NovigenSulfurBlocks.ITEMS.forEach(event::accept);
            NovigenReefCorals.ITEMS.forEach(event::accept);
            NovigenCorals.ITEMS.forEach(event::accept);
            NovigenSeaBlocks.ITEMS.forEach(event::accept);
            NovigenHotSpringBlocks.ITEMS.forEach(event::accept);
            for (net.minecraftforge.registries.RegistryObject<net.minecraft.world.item.Item> item : java.util.List.of(
                    NovigenBlocks.SEA_LETTUCE_ITEM, NovigenBlocks.EELGRASS_ITEM, NovigenBlocks.SARGASSUM_ITEM, NovigenBlocks.BULL_KELP_ITEM,
                    NovigenBlocks.GOLDEN_KELP_ITEM, NovigenBlocks.BUTTERCUP_ITEM, NovigenBlocks.HEATHER_ITEM,
                    NovigenBlocks.WILD_LAVENDER_ITEM, NovigenBlocks.YARROW_ITEM, NovigenBlocks.SEDGE_ITEM,
                    NovigenBlocks.FOXGLOVE_ITEM, NovigenBlocks.FIREWEED_ITEM, NovigenBlocks.CATTAIL_ITEM, NovigenBlocks.GOLDENROD_ITEM, NovigenBlocks.PRIMROSE_ITEM, NovigenBlocks.PULSATILLA_ITEM)) {
                event.accept(item);
            }
        }
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == NovigenConfig.COMMON_SPEC) {
            NovigenConfig.loadFromSpec();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == NovigenConfig.COMMON_SPEC) {
            NovigenConfig.loadFromSpec();
        }
    }

    private void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            if (serverLevel.getChunkSource().getGenerator() instanceof NovigenChunkGenerator novigenGen) {
                novigenGen.getNovigenBiomeSource().initForSeed(serverLevel.getSeed());
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        if (NovigenConfig.enableFlightSpeedCommand) {
            SpeedCommand.register(event.getDispatcher());
        }
    }

    /** Copies the pre-rename rwg2-common.toml to novigen-common.toml once, so existing settings carry over, and moves shipped continent sizes to the current ones. */
    private static void migrateLegacyConfig() {
        try {
            java.nio.file.Path dir = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
            java.nio.file.Path legacy = dir.resolve("rwg2-common.toml");
            java.nio.file.Path current = dir.resolve("novigen-common.toml");
            if (java.nio.file.Files.exists(legacy) && !java.nio.file.Files.exists(current)) {
                String text = java.nio.file.Files.readString(legacy).replace("continental_rwg", "continental_novigen");
                java.nio.file.Files.writeString(current, text);
            }
            if (java.nio.file.Files.exists(current)) {
                String text = java.nio.file.Files.readString(current);
                String upgraded = novigen.config.ContinentSizeUpgrade.upgrade(text);
                if (!upgraded.equals(text)) java.nio.file.Files.writeString(current, upgraded);
            }
        } catch (Exception e) {
            // best effort: fall back to defaults
        }
    }
}
