package com.ashfall.core.client;

import com.ashfall.core.wafer.WaferContamination;
import com.ashfall.core.wireless.WirelessLink;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import com.ashfall.core.compat.powah.client.OrbMk2Client;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.ashfall.core.client.render.ServerRackRender;
import com.ashfall.core.client.skin.OrbitalTowerRender;
import com.ashfall.core.client.sky.PlanetSky;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.client.render.BioVatRender;
import com.ashfall.core.client.render.FiltrationBasinRender;
import com.ashfall.core.client.render.ForceFieldRender;
import com.ashfall.core.client.render.HearthTurntableRender;
import com.ashfall.core.client.render.LaserEngraverRender;
import com.ashfall.core.client.render.LightRingRender;
import com.ashfall.core.client.render.SawBladeRender;
import com.ashfall.core.client.render.SpaceElevatorRender;
import com.ashfall.core.client.render.WireDrawRender;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/** Client side: the animated parts of the machines. */
@Mod(value = AshfallCore.MOD_ID, dist = Dist.CLIENT)
public final class AshfallClient {

    public AshfallClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        // the render types must exist before the machine models are read
        LightRingRender.register();
        SpaceElevatorRender.register();
        LaserEngraverRender.register();
        HearthTurntableRender.register();
        SawBladeRender.register();
        WireDrawRender.register();
        FiltrationBasinRender.register();
        BioVatRender.register();
        ForceFieldRender.register();
        ServerRackRender.register();
        OrbitalTowerRender.register();
        PlanetSky.register(modBus);
        NeoForge.EVENT_BUS.addListener(AshfallClient::onTooltip);
        if (ModList.get().isLoaded("powah")) OrbMk2Client.init(modBus);
    }

    /** Transistors per chip wafer; must match the wafers of the photolithography recipes. */
    private static final Map<String, Integer> TRANSISTORS = Map.of(
            "gtceu:cpu_wafer", 12000, "ashfall:apu_wafer", 12000, "ashfall:mcu_wafer", 8200, "gtceu:ram_wafer", 8000,
            "gtceu:simple_soc_wafer", 6700, "gtceu:lpic_wafer", 5000, "gtceu:ilc_wafer", 4500,
            "gtceu:ulpic_wafer", 3540, "ashfall:rf_transceiver_wafer", 1200);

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
