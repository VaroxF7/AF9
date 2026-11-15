package rwg2;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.common.MinecraftForge;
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
import net.minecraftforge.registries.RegistryObject;

import rwg2.api.Rwg2Api;
import rwg2.client.gui.Rwg2SettingsScreen;
import rwg2.command.SpeedCommand;
import rwg2.config.Rwg2Config;
import rwg2.worldgen.RwgBiomeSource;
import rwg2.worldgen.RwgChunkGenerator;

@Mod(Rwg2Api.MOD_ID)
public class Rwg2Mod {

    public static final DeferredRegister<Codec<? extends BiomeSource>> BIOME_SOURCES =
            DeferredRegister.create(Registries.BIOME_SOURCE, Rwg2Api.MOD_ID);

    public static final DeferredRegister<Codec<? extends ChunkGenerator>> CHUNK_GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, Rwg2Api.MOD_ID);

    public static final RegistryObject<Codec<RwgBiomeSource>> RWG_BIOME_SOURCE =
            BIOME_SOURCES.register("rwg2", () -> RwgBiomeSource.CODEC);

    public static final RegistryObject<Codec<RwgChunkGenerator>> RWG_CHUNK_GENERATOR =
            CHUNK_GENERATORS.register("rwg2", () -> RwgChunkGenerator.CODEC);

    public Rwg2Mod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Rwg2Config.COMMON_SPEC, "rwg2-common.toml");
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        BIOME_SOURCES.register(modBus);
        CHUNK_GENERATORS.register(modBus);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ModLoadingContext.get().registerExtensionPoint(
                        ConfigScreenHandler.ConfigScreenFactory.class,
                        () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new Rwg2SettingsScreen(parent))
                ));

        MinecraftForge.EVENT_BUS.addListener(this::onLevelLoad);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == Rwg2Config.COMMON_SPEC) {
            Rwg2Config.loadFromSpec();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == Rwg2Config.COMMON_SPEC) {
            Rwg2Config.loadFromSpec();
        }
    }

    private void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            if (serverLevel.getChunkSource().getGenerator() instanceof RwgChunkGenerator rwgGen) {
                rwgGen.getRwgBiomeSource().initForSeed(serverLevel.getSeed());
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        if (Rwg2Config.enableFlightSpeedCommand) {
            SpeedCommand.register(event.getDispatcher());
        }
    }
}
