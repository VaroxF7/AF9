package com.gregtechceu.gtceu.data;

import net.neoforged.neoforge.data.event.GatherDataRegistryEntriesEvent;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.registry.registrate.builder.SoundEntryBuilder;
import com.gregtechceu.gtceu.api.registry.registrate.provider.GTBlockstateProvider;
import com.gregtechceu.gtceu.api.registry.registrate.provider.GTLangProvider;
import com.gregtechceu.gtceu.common.data.*;
import com.gregtechceu.gtceu.common.data.worldgen.GTBiomeModifiers;
import com.gregtechceu.gtceu.common.data.worldgen.GTConfiguredFeatures;
import com.gregtechceu.gtceu.common.data.worldgen.GTDensityFunctions;
import com.gregtechceu.gtceu.common.data.worldgen.GTPlacedFeatures;
import com.gregtechceu.gtceu.common.registry.GTRegistration;
import com.gregtechceu.gtceu.core.mixins.registrate.RegistrateDataProviderAccessor;
import com.gregtechceu.gtceu.data.datamap.DataMapsHandler;
import com.gregtechceu.gtceu.data.lang.LangHandler;
import com.gregtechceu.gtceu.data.loot.GTLootModifications;
import com.gregtechceu.gtceu.data.loot.GTLootTables;
import com.gregtechceu.gtceu.data.model.BlockstateModelLoader;
import com.gregtechceu.gtceu.data.tags.*;

import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.tterrag.registrate.providers.json.ExistingFileHelper;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.tterrag.registrate.providers.ProviderType;


@EventBusSubscriber(modid = GTCEu.MOD_ID)
public class GTDatagen {

    // we only register this so the class gets loaded. the key gets overwritten in #initPre.
    private static final ProviderType<GTBlockstateProvider> BLOCKSTATE_PROVIDER = ProviderType.registerProvider(
            "ex_blockstate", GTBlockstateProvider::new);

    private static final ProviderType<GTLangProvider> LANG_PROVIDER = ProviderType.registerProvider("ex_lang",
            context -> new GTLangProvider(context.parent(), context.output(), context.provider()));

    public static void initPre() {
        // replace some default providers with ours
        RegistrateDataProviderAccessor.gtceu$getTypes().forcePut("blockstate_json", BLOCKSTATE_PROVIDER);
        RegistrateDataProviderAccessor.gtceu$getTypes().forcePut("lang", LANG_PROVIDER);

        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.BLOCKSTATE_JSON,
                p -> BlockstateModelLoader.init((GTBlockstateProvider) p));
    }

    public static void initPost() {
        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.BLOCK_TAGS, BlockTagLoader::init);
        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.ITEM_TAGS, ItemTagLoader::init);
        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.FLUID_TAGS, FluidTagLoader::init);
        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.ENTITY_TAGS, EntityTypeTagLoader::init);
        GTRegistration.REGISTRATE.addDataGenerator(GTProviderTypes.TAG_PREFIX_TAGS, TagPrefixTagLoader::init);

        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.LANG, p -> LangHandler.init((GTLangProvider) p));
        GTRegistration.REGISTRATE.addDataGenerator(ProviderType.DATA_MAP, DataMapsHandler::init);
    }

    @SubscribeEvent
    public static void gatherRegistryEntries(GatherDataRegistryEntriesEvent event) {
        event.add(Registries.DAMAGE_TYPE, GTDamageTypes::bootstrap)
                .add(Registries.FEATURE, GTConfiguredFeatures::bootstrap)
                .add(Registries.PLACED_FEATURE, GTPlacedFeatures::bootstrap)
                .add(Registries.DENSITY_FUNCTION, GTDensityFunctions::bootstrap)
                .add(NeoForgeRegistries.Keys.BIOME_MODIFIERS, GTBiomeModifiers::bootstrap)
                .add(Registries.JUKEBOX_SONG, GTJukeboxSongs::bootstrap)
                .add(Registries.ENCHANTMENT_PROVIDER, GTEnchantmentProviders::bootstrap)
                .add(GTRegistries.Keys.BEDROCK_FLUID, GTBedrockFluids::bootstrap)
                .add(GTRegistries.Keys.ORE_VEIN, GTOreVeins::bootstrap)
                .add(Registries.LOOT_TABLE, new GTLootTables());
    }

    @SubscribeEvent
    public static void gatherData(GatherDataEvent.Client event) {
        event.addProvider(output -> new SoundEntryBuilder.SoundEntryProvider(output, GTCEu.MOD_ID));
        event.addProvider(BiomeTagsLoader::new);
        event.addProvider(DamageTypeTagsLoader::new);
        event.addProvider(GTLootModifications::new);
    }
}
