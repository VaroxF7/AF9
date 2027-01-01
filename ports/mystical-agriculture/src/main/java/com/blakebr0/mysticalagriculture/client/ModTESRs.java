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
import com.blakebr0.mysticalagriculture.client.tesr.state.EnchanterRenderState;
import com.blakebr0.mysticalagriculture.tileentity.EnchanterTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.AwakeningAltarRenderState;
import com.blakebr0.mysticalagriculture.tileentity.AwakeningAltarTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.InfusionAltarRenderState;
import com.blakebr0.mysticalagriculture.tileentity.InfusionAltarTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.InfusionPedestalRenderState;
import com.blakebr0.mysticalagriculture.tileentity.InfusionPedestalTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.SouliumSpawnerRenderState;
import com.blakebr0.mysticalagriculture.tileentity.SouliumSpawnerTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.EssenceVesselRenderState;
import com.blakebr0.mysticalagriculture.tileentity.EssenceVesselTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.AwakeningPedestalRenderState;
import com.blakebr0.mysticalagriculture.tileentity.AwakeningPedestalTileEntity;
import com.blakebr0.mysticalagriculture.client.tesr.state.TinkeringTableRenderState;
import com.blakebr0.mysticalagriculture.tileentity.TinkeringTableTileEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ModTESRs {
    @SubscribeEvent
    public void onRegisterRenderers(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, helper -> {
            helper.register(ModTileEntities.INFUSION_PEDESTAL.getId(), (BlockEntityRendererProvider<InfusionPedestalTileEntity, InfusionPedestalRenderState>) InfusionPedestalRenderer::new);
            helper.register(ModTileEntities.INFUSION_ALTAR.getId(), (BlockEntityRendererProvider<InfusionAltarTileEntity, InfusionAltarRenderState>) InfusionAltarRenderer::new);
            helper.register(ModTileEntities.TINKERING_TABLE.getId(), (BlockEntityRendererProvider<TinkeringTableTileEntity, TinkeringTableRenderState>) TinkeringTableRenderer::new);
            helper.register(ModTileEntities.ENCHANTER.getId(), (BlockEntityRendererProvider<EnchanterTileEntity, EnchanterRenderState>) EnchanterRenderer::new);
            helper.register(ModTileEntities.AWAKENING_PEDESTAL.getId(), (BlockEntityRendererProvider<AwakeningPedestalTileEntity, AwakeningPedestalRenderState>) AwakeningPedestalRenderer::new);
            helper.register(ModTileEntities.AWAKENING_ALTAR.getId(), (BlockEntityRendererProvider<AwakeningAltarTileEntity, AwakeningAltarRenderState>) AwakeningAltarRenderer::new);
            helper.register(ModTileEntities.ESSENCE_VESSEL.getId(), (BlockEntityRendererProvider<EssenceVesselTileEntity, EssenceVesselRenderState>) EssenceVesselRenderer::new);
            helper.register(ModTileEntities.SOULIUM_SPAWNER.getId(), (BlockEntityRendererProvider<SouliumSpawnerTileEntity, SouliumSpawnerRenderState>) SouliumSpawnerRenderer::new);
        });
    }
}
