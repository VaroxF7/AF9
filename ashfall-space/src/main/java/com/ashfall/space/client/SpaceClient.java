package com.ashfall.space.client;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.ashfall.space.AshfallSpace;
import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.entity.RocketEntity;

public final class SpaceClient {
    private static final float ROCKET_CAMERA = 15F;
    /** Rockets whose engine sound runs. */
    private static final Set<RocketEntity> SOUNDING = Collections.newSetFromMap(new WeakHashMap<>());
    private static final MoonSky SKY = new MoonSky();
    private static CameraType cameraBefore;

    private SpaceClient() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        DependentDeferredRegister.EntityRenderers renderers = DependentDeferredRegister.createEntityRenderers(AshfallSpace.MOD_ID);
        renderers.registerRenderer(SpaceRegistry.ROCKET, RocketRenderer::new);
        renderers.register(modBus);
        DependentDeferredRegister.MenuScreen screens = DependentDeferredRegister.createMenuScreens(AshfallSpace.MOD_ID);
        screens.registerScreen(SpaceRegistry.ROCKET_MENU, RocketScreen::new);
        screens.register(modBus);
        modBus.addListener((RegisterHudLayersEvent event) -> event.registerAbove(VanillaHudLayers.HOTBAR, SpaceHud.ID, new SpaceHud()));
        modBus.addListener((RegisterFluidModelsEvent event) -> {
            FluidModel.Unbaked model = new FluidModel.Unbaked(new Material(AshfallSpace.id("block/rocket_fuel_still")), new Material(AshfallSpace.id("block/rocket_fuel_flow")), null,
                    (net.neoforged.neoforge.client.fluid.FluidTintSource) null);
            event.register(SpaceRegistry.ROCKET_FUEL, model);
        });
        modBus.addListener((RegisterEvent event) -> event.register(NeoForgeClientRegistries.Keys.CUSTOM_SKYBOX_RENDERER, AshfallSpace.id("moon"), () -> SKY));
        gameBus.addListener((RenderFrameEvent.Pre event) -> {
            if (Minecraft.getInstance().level != null) {
                SKY.prepare();
            }
        });
        gameBus.addListener(SpaceClient::onCameraDistance);
        gameBus.addListener(SpaceClient::onMount);
        gameBus.addListener(SpaceClient::onTick);
    }

    private static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        if (event.getCamera().entity() != null && event.getCamera().entity().getVehicle() instanceof RocketEntity) {
            event.setDistance(ROCKET_CAMERA);
        }
    }

    /** The pilot sees the rocket from outside; getting out gives the old view back. */
    private static void onMount(EntityMountEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.getLevel().isClientSide() || event.getEntityMounting() != mc.player || !(event.getEntityBeingMounted() instanceof RocketEntity)) {
            return;
        }
        if (event.isMounting()) {
            if (cameraBefore == null) {
                cameraBefore = mc.options.getCameraType();
            }
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (cameraBefore != null) {
            mc.options.setCameraType(cameraBefore);
            cameraBefore = null;
        }
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            SOUNDING.clear();
            return;
        }
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof RocketEntity rocket) {
                if (!rocket.enginesOn()) {
                    SOUNDING.remove(rocket);
                } else if (SOUNDING.add(rocket)) {
                    mc.getSoundManager().play(new RocketSound(rocket));
                }
            }
        }
    }
}
