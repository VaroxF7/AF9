package com.gregtechceu.gtceu.client;

import com.gregtechceu.gtceu.data.pack.GTDynamicResourcePack;
import net.minecraft.client.model.object.boat.BoatModel;
import com.tterrag.registrate.client.ItemModelHandlers;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import org.jetbrains.annotations.Nullable;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.api.item.PipeBlockItem;
import com.gregtechceu.gtceu.api.item.MetaMachineItem;
import com.gregtechceu.gtceu.client.model.item.LampItemModel;
import com.gregtechceu.gtceu.client.model.item.GTItemModel;
import com.gregtechceu.gtceu.client.model.GTBlockStateModel;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister.ParticleProviders;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister.EntityRenderers;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.cosmetics.event.RegisterGTCapesEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconType;
import com.gregtechceu.gtceu.api.item.IComponentItem;
import com.gregtechceu.gtceu.api.item.IGTTool;
import com.gregtechceu.gtceu.client.model.item.FacadeUnbakedModel;
import com.gregtechceu.gtceu.client.model.machine.MachineModelLoader;
import com.gregtechceu.gtceu.client.model.pipe.PipeModel;
import com.gregtechceu.gtceu.client.model.pipe.PipeModelLoader;
import com.gregtechceu.gtceu.client.model.runtimegen.*;
import com.gregtechceu.gtceu.client.particle.GTParticleManager;
import com.gregtechceu.gtceu.client.particle.HazardParticle;
import com.gregtechceu.gtceu.client.particle.MufflerParticle;
import net.minecraft.client.renderer.entity.TntRenderer;
import com.gregtechceu.gtceu.client.renderer.item.decorator.*;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRenderManager;
import com.gregtechceu.gtceu.client.renderer.machine.impl.*;
import com.gregtechceu.gtceu.client.renderer.machine.impl.BoilerMultiPartRender;
import com.gregtechceu.gtceu.client.util.ModelEventHelper;
import com.gregtechceu.gtceu.common.CommonEventListener;
import com.gregtechceu.gtceu.common.data.GTEntityTypes;
import com.gregtechceu.gtceu.common.data.GTFluids;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTParticleTypes;
import com.gregtechceu.gtceu.common.data.models.GTModels;
import com.gregtechceu.gtceu.common.item.DrumMachineItem;
import com.gregtechceu.gtceu.common.item.LampBlockItem;
import com.gregtechceu.gtceu.common.item.QuantumTankMachineItem;
import com.gregtechceu.gtceu.common.mui.GTGuiTextures;
import com.gregtechceu.gtceu.common.mui.GTGuiTheme;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.model.builder.PipeModelBuilder;
import com.gregtechceu.gtceu.data.pack.event.RegisterDynamicResourcesEvent;
import com.gregtechceu.gtceu.integration.map.ClientCacheManager;
import com.gregtechceu.gtceu.integration.map.cache.client.GTClientCache;
import com.gregtechceu.gtceu.integration.map.layer.Layers;
import com.gregtechceu.gtceu.integration.map.layer.builtin.FluidRenderLayer;
import com.gregtechceu.gtceu.integration.map.layer.builtin.OreRenderLayer;
import com.gregtechceu.gtceu.utils.data.RuntimeBlockstateProvider;
import com.gregtechceu.gtceu.utils.input.SyncedKeyMapping;

import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;

public class ClientProxy {

    private static final ModelLayerLocation RUBBER_BOAT = boatLayer("boat/rubber");
    private static final ModelLayerLocation RUBBER_CHEST_BOAT = boatLayer("chest_boat/rubber");
    private static final ModelLayerLocation TREATED_WOOD_BOAT = boatLayer("boat/treated_wood");
    private static final ModelLayerLocation TREATED_WOOD_CHEST_BOAT = boatLayer("chest_boat/treated_wood");

    /** The texture is looked up below {@code textures/entity/} with the same path. */
    private static ModelLayerLocation boatLayer(String path) {
        return new ModelLayerLocation(GTCEu.id(path), "main");
    }

    public static void init(IEventBus modBus) {
        modBus.register(ClientProxy.class);
        if (!GTCEu.isDataGen()) {

            ClientCacheManager.registerClientCache(GTClientCache.instance, "gtceu");
            Layers.registerLayer(OreRenderLayer::new, "ore_veins");
            Layers.registerLayer(FluidRenderLayer::new, "bedrock_fluids");
            CommonEventListener.registerCapes(new RegisterGTCapesEvent());
        }
        initializeDynamicRenders();
        ItemModelHandlers.registerModelTypes(ClientProxy::getItemModelType);
        registerRenderers(modBus);
        ModelEventHelper.initInternalAssetReloadListeners();

        NeoForge.EVENT_BUS.register(GTParticleManager.INSTANCE);
        GTGuiTextures.init();
        modBus.addListener(GTGuiTheme::onReloadThemes);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(RUBBER_BOAT, BoatModel::createBoatModel);
        event.registerLayerDefinition(RUBBER_CHEST_BOAT, BoatModel::createChestBoatModel);
        event.registerLayerDefinition(TREATED_WOOD_BOAT, BoatModel::createBoatModel);
        event.registerLayerDefinition(TREATED_WOOD_CHEST_BOAT, BoatModel::createChestBoatModel);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        for (Item item : BuiltInRegistries.ITEM) {
            event.register(item, SpoilProgressDecorator.INSTANCE);

            if (item instanceof IComponentItem) {
                event.register(item, GTComponentItemDecorator.INSTANCE);
            }
            if (item instanceof IGTTool) {
                event.register(item, GTToolBarRenderer.INSTANCE);
            }
            if (item instanceof LampBlockItem) {
                event.register(item, GTLampItemOverlayRenderer.INSTANCE);
            }
            if (item instanceof DrumMachineItem) {
                event.register(item, GTTankItemFluidPreview.DRUM);
            }
            if (item instanceof QuantumTankMachineItem) {
                event.register(item, GTTankItemFluidPreview.QUANTUM_TANK);
            }
        }
    }

    @SubscribeEvent
    public static void registerKeyBindings(RegisterKeyMappingsEvent event) {
        SyncedKeyMapping.onRegisterKeyBinds(event);
    }

    @SubscribeEvent
    public static void onRegisterHudLayers(RegisterHudLayersEvent event) {
        event.registerAboveAll(GTCEu.id("hud"), new HudGuiOverlay());
    }

    @SubscribeEvent
    public static void onAppendDebugProfiles(AppendDebugScreenProfilesEvent event) {
        event.includeInProfile(MachineDebugEntry.KEY, DebugScreenProfile.DEFAULT, DebugScreenEntryStatus.IN_OVERLAY);
    }

    private static void initializeDynamicRenders() {
        DynamicRenderManager.register(GTCEu.id("quantum_tank_fluid"), QuantumTankFluidRender.TYPE);
        DynamicRenderManager.register(GTCEu.id("quantum_chest_item"), QuantumChestItemRender.TYPE);

        DynamicRenderManager.register(GTCEu.id("fusion_ring"), FusionRingRender.TYPE);
        DynamicRenderManager.register(GTCEu.id("boiler_multi_parts"), BoilerMultiPartRender.TYPE);
        DynamicRenderManager.register(GTCEu.id("assembly_line"), AssemblyLineRender.TYPE);

        DynamicRenderManager.register(GTCEu.id("fluid_area"), FluidAreaRender.TYPE);
        DynamicRenderManager.register(GTCEu.id("growing_plant"), GrowingPlantRender.TYPE);

        DynamicRenderManager.register(GTCEu.id("central_monitor"), CentralMonitorRender.TYPE);
    }

    private static final EntityRenderers ENTITY_RENDERERS = DependentDeferredRegister
            .createEntityRenderers(GTCEu.MOD_ID);
    private static final ParticleProviders PARTICLE_PROVIDERS = DependentDeferredRegister
            .createParticleProviders(GTCEu.MOD_ID);

    private static void registerRenderers(IEventBus modBus) {
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.DYNAMITE, ThrownItemRenderer::new);
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.POWDERBARREL, TntRenderer::new);
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.INDUSTRIAL_TNT, TntRenderer::new);
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.RUBBER_BOAT,
                context -> new BoatRenderer(context, RUBBER_BOAT));
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.RUBBER_CHEST_BOAT,
                context -> new BoatRenderer(context, RUBBER_CHEST_BOAT));
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.TREATED_WOOD_BOAT,
                context -> new BoatRenderer(context, TREATED_WOOD_BOAT));
        ENTITY_RENDERERS.registerRenderer(GTEntityTypes.TREATED_WOOD_CHEST_BOAT,
                context -> new BoatRenderer(context, TREATED_WOOD_CHEST_BOAT));
        ENTITY_RENDERERS.register(modBus);

        PARTICLE_PROVIDERS.registerSpriteRegistration(GTParticleTypes.HAZARD_PARTICLE, HazardParticle.Provider::new);
        PARTICLE_PROVIDERS.registerSpriteRegistration(GTParticleTypes.MUFFLER_PARTICLE, MufflerParticle.Provider::new);
        PARTICLE_PROVIDERS.register(modBus);
    }

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        event.register(NeoForgeClientRegistries.Keys.UNBAKED_MODEL_LOADER, helper -> {
            helper.register(MachineModelLoader.ID, MachineModelLoader.INSTANCE);
            helper.register(PipeModelLoader.ID, PipeModelLoader.INSTANCE);
            helper.register(GTCEu.id("facade"), FacadeUnbakedModel.Loader.INSTANCE);
        });
        event.register(NeoForgeClientRegistries.Keys.BLOCK_STATE_MODEL_TYPE,
                helper -> helper.register(GTBlockStateModel.Unbaked.ID, GTBlockStateModel.Unbaked.CODEC));
        event.register(ClientRegistries.ITEM_MODEL_TYPE, helper -> {
            helper.register(GTItemModel.ID, GTItemModel.Unbaked.MAP_CODEC);
            helper.register(LampItemModel.ID, LampItemModel.Unbaked.MAP_CODEC);
        });
        event.register(ClientRegistries.DEBUG_SCREEN_ENTRY,
                helper -> helper.register(MachineDebugEntry.KEY, new MachineDebugEntry()));
    }

    /** The type of item model that an item needs, or null if a vanilla one will do. */
    private static @Nullable Identifier getItemModelType(Item item) {
        if (item instanceof LampBlockItem) return LampItemModel.ID;
        if (item instanceof MetaMachineItem || item instanceof PipeBlockItem || GTItems.COVER_FACADE.is(item)) {
            return GTItemModel.ID;
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void preRegisterDynamicAssets(RegisterDynamicResourcesEvent event) {
        PipeModel.DYNAMIC_MODELS.clear();
        MaterialIconType.invalidateCaches();
    }

    @SubscribeEvent
    public static void registerDynamicAssets(RegisterDynamicResourcesEvent event) {
        // regenerate all pipe models in case their textures changed
        // cables may do this, others too if something's removed
        for (var block : GTMaterialBlocks.CABLE_BLOCKS.values()) {
            if (block == null) continue;
            block.get().createPipeModel(RuntimeBlockstateProvider.INSTANCE).dynamicModel();
        }
        for (var block : GTMaterialBlocks.FLUID_PIPE_BLOCKS.values()) {
            if (block == null) continue;
            block.get().createPipeModel(RuntimeBlockstateProvider.INSTANCE).dynamicModel();
        }
        for (var block : GTMaterialBlocks.ITEM_PIPE_BLOCKS.values()) {
            if (block == null) continue;
            block.get().createPipeModel(RuntimeBlockstateProvider.INSTANCE).dynamicModel();
        }

        MaterialBlockModelGenerator.reinitModels();
        TagPrefixItemModelGenerator.reinitModels();
        OreBlockModelGenerator.reinitModels();
        ToolItemModelGenerator.reinitModels();
        ArmorItemModelGenerator.reinitModels();
        SurfaceRockModelGenerator.reinitModels();
        GTModels.registerMaterialFluidModels();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void postRegisterDynamicAssets(RegisterDynamicResourcesEvent event) {
        // do this last so addons can easily add new variants to the registered model set
        PipeModel.initDynamicModels();

        RuntimeBlockstateProvider.INSTANCE.run();
        PipeModelBuilder.clearRestrictorModelCache();

        // all items of ours that only have a model file (or are a block without an item model of its own)
        for (Item item : BuiltInRegistries.ITEM) {
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            if (GTDynamicResourcePack.isOwnNamespace(id.getNamespace())) {
                GTDynamicResourcePack.addMissingItemDefinition(item, id);
            }
        }
    }
}
