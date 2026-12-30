package com.blakebr0.mysticalagriculture.client;

import com.blakebr0.mysticalagriculture.client.tesr.renderer.AwakeningAltarRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.AwakeningPedestalRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.EnchanterRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.EssenceVesselRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.InfusionAltarRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.InfusionPedestalRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.SouliumSpawnerRenderer;
import com.blakebr0.mysticalagriculture.client.tesr.renderer.TinkeringTableRenderer;
import com.blakebr0.mysticalagriculture.init.ModTileEntities;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ModTESRs {
    @SubscribeEvent
    public void onRegisterRenderers(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, helper -> {
            helper.register(ModTileEntities.INFUSION_PEDESTAL.getId(), (BlockEntityRendererProvider<?, ?>) InfusionPedestalRenderer::new);
            helper.register(ModTileEntities.INFUSION_ALTAR.getId(), (BlockEntityRendererProvider<?, ?>) InfusionAltarRenderer::new);
            helper.register(ModTileEntities.TINKERING_TABLE.getId(), (BlockEntityRendererProvider<?, ?>) TinkeringTableRenderer::new);
            helper.register(ModTileEntities.ENCHANTER.getId(), (BlockEntityRendererProvider<?, ?>) EnchanterRenderer::new);
            helper.register(ModTileEntities.AWAKENING_PEDESTAL.getId(), (BlockEntityRendererProvider<?, ?>) AwakeningPedestalRenderer::new);
            helper.register(ModTileEntities.AWAKENING_ALTAR.getId(), (BlockEntityRendererProvider<?, ?>) AwakeningAltarRenderer::new);
            helper.register(ModTileEntities.ESSENCE_VESSEL.getId(), (BlockEntityRendererProvider<?, ?>) EssenceVesselRenderer::new);
            helper.register(ModTileEntities.SOULIUM_SPAWNER.getId(), (BlockEntityRendererProvider<?, ?>) SouliumSpawnerRenderer::new);
        });
    }
}
