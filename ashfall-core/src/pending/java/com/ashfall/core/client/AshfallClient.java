package com.ashfall.core.client;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.client.blur.MenuBlur;
import com.ashfall.core.client.render.AgriSimRender;
import com.ashfall.core.client.render.BioVatRender;
import com.ashfall.core.client.render.HearthTurntableRender;
import com.ashfall.core.client.render.FiltrationBasinRender;
import com.ashfall.core.client.render.ForceFieldRender;
import com.ashfall.core.client.render.LaserEngraverRender;
import com.ashfall.core.client.render.LightRingRender;
import com.ashfall.core.client.render.SawBladeRender;
import com.ashfall.core.client.render.ServerRackRender;
import com.ashfall.core.client.render.SpaceElevatorRender;
import com.ashfall.core.client.render.WireDrawRender;
import com.ashfall.core.client.skin.StructureSkinRender;
import com.ashfall.core.client.skin.StructureSkins;
import com.ashfall.core.compat.MergedMods;
import com.ashfall.core.compat.emi.EmiAcceleratorCompat;
import com.ashfall.core.wafer.WaferContamination;
import com.ashfall.core.wireless.WirelessLink;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraftforge.event.TickEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client side: the dynamic machine renders, the tooltip of everything that contaminates in a player's inventory,
 * the wireless link a data stick carries, and EMI Accelerator's cache kept in step with the pack's items.
 */
public final class AshfallClient {

    private AshfallClient() {}

    /** Mod construction: the render types must exist before the machine models are built. */
    @SuppressWarnings("removal") // FMLJavaModLoadingContext.get() is the only way on 47.x
    public static void init() {
        LightRingRender.register();
        SpaceElevatorRender.register();
        LaserEngraverRender.register();
        HearthTurntableRender.register();
        SawBladeRender.register();
        WireDrawRender.register();
        FiltrationBasinRender.register();
        BioVatRender.register();
        AgriSimRender.register();
        ForceFieldRender.register();
        ServerRackRender.register();
        StructureSkinRender.register();
        // the blurred world behind open screens
        if (MergedMods.replaces(MergedMods.BLUR)) MenuBlur.init(FMLJavaModLoadingContext.get().getModEventBus());
        // the map of Ad Astra's planet screen gets Ashfall's bodies
        AdAstraMap.register();
        // every item is registered by client setup, and EMI has not loaded its list yet
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener((FMLClientSetupEvent event) -> EmiAcceleratorCompat.checkCache());
        // formed multiblocks drawn as one model (the Electric Blast Furnace)
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(StructureSkins::registerModels);
        modBus.addListener(StructureSkins::attachRenders);
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(StructureSkins::registerEmbeddium));
        // the Distillation Facility's preview: its pipes get their connections and frames in the preview world (fork patch 0028)
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> com.gregtechceu.gtceu.api.gui.widget.PatternPreviewWidget.PREVIEW_HOOKS
                .add(com.ashfall.core.pattern.DistillationFacilityPipes::previewHook)));
        NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> StructureSkins.onClientTick(event));
        NeoForge.EVENT_BUS.addListener(com.ashfall.core.client.skin.HiddenBlocks::onHighlight);
    }

    @EventBusSubscriber(modid = AshfallCore.MOD_ID, value = Dist.CLIENT)
    public static final class ForgeBusEvents {

        /** Transistors per chip wafer; must match ASHFALL_WAFERS in kubejs/server_scripts/mods/gtceu/photolithography.js. */
        private static final Map<String, Integer> TRANSISTORS = Map.of(
                "gtceu:cpu_wafer", 12000, "ashfall:apu_wafer", 12000, "ashfall:mcu_wafer", 8200, "gtceu:ram_wafer", 8000,
                "gtceu:simple_soc_wafer", 6700, "gtceu:lpic_wafer", 5000, "gtceu:ilc_wafer", 4500,
                "gtceu:ulpic_wafer", 3540, "ashfall:rf_transceiver_wafer", 1200);

        @SubscribeEvent
        public static void onTooltip(ItemTooltipEvent event) {
            WirelessLink link = WirelessLink.read(event.getItemStack());
            if (link != null) {
                event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                        Component.translatable("ashfall.wireless.stick_tooltip", link.where())
                                .withStyle(ChatFormatting.AQUA));
            }
            var stack = event.getItemStack();
            List<Component> tooltip = event.getToolTip();
            // right below the item name: the transistor count (per wafer, and for the whole stack), then the warning
            int at = 1;
            var key = stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem());
            Integer transistors = key == null ? null : TRANSISTORS.get(key.toString());
            if (transistors != null) {
                Component line = stack.getCount() > 1
                        ? Component.translatable("ashfall.wafer.tooltip.transistors_stack", count(transistors),
                                count((long) transistors * stack.getCount()))
                        : Component.translatable("ashfall.wafer.tooltip.transistors", count(transistors));
                tooltip.add(Math.min(at++, tooltip.size()), line.copy().withStyle(ChatFormatting.AQUA));
            }
            if (!WaferContamination.isSensitive(stack)) return;
            tooltip.add(Math.min(at++, tooltip.size()),
                    Component.translatable("ashfall.wafer.tooltip.contaminates").withStyle(ChatFormatting.RED));
            tooltip.add(Math.min(at, tooltip.size()),
                    Component.translatable("ashfall.wafer.tooltip.protection").withStyle(ChatFormatting.GRAY));
        }

        private static String count(long n) {
            return String.format(Locale.ROOT, "%,d", n);
        }
    }
}
