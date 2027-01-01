package com.ashfall.core.compat.powah.client;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.compat.powah.OrbMk2;
import com.ashfall.core.compat.powah.OrbMolds;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import owmii.powah.client.render.tile.EnergizingOrbRenderer;

/** The client side of the Energizing Orb Mk2: its screen and the floating items in it (with Powah loaded only). */
public final class OrbMk2Client {

    private static final DependentDeferredRegister.MenuScreen SCREENS = DependentDeferredRegister
            .createMenuScreens(AshfallCore.MOD_ID);
    private static final DependentDeferredRegister.BlockEntityRenderers RENDERERS = DependentDeferredRegister
            .createBlockEntityRenderers(AshfallCore.MOD_ID);

    static {
        SCREENS.registerScreen(OrbMk2.MENU, OrbMk2Screen::new);
        RENDERERS.registerRenderer(OrbMk2.BLOCK_ENTITY, EnergizingOrbRenderer::new);
    }

    private OrbMk2Client() {}

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(OrbMk2Client::onTooltip);
        SCREENS.register(modBus);
        RENDERERS.register(modBus);
    }

    /** Every item an orb recipe keeps (a mold) says so: a red NC line, not consumed. */
    private static void onTooltip(ItemTooltipEvent event) {
        if (!OrbMolds.isMold(Minecraft.getInstance().level, event.getItemStack())) return;
        event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                Component.translatable("ashfall.orb_mk2.nc").withStyle(ChatFormatting.RED));
    }
}
