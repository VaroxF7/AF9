package com.ashfall.core.mixin.client;

import appeng.client.gui.me.networktool.NetworkStatusScreen;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AE2's Network Details screen (the Network Tool, the ME Network Status part) in Ashfall: no energy and no channels. The AE/FE
 * unit button is not added, the title is plain, and the stored power, maximum power, energy generation, energy usage and channel
 * drain rows are hidden (a network runs on the CU of its members, docs/datacenter.md). Client only; optional injectors.
 */
@Pseudo
@Mixin(value = NetworkStatusScreen.class, remap = false)
public abstract class NetworkStatusScreenMixin {

    private static final String[] ENERGY_ROWS = { "stored_power", "max_power", "power_input_rate", "power_usage_rate",
            "channel_power_rate" };

    @Shadow
    protected abstract void setTextHidden(String id, boolean hidden);

    @Shadow
    protected abstract void setTextContent(String id, Component content);

    /** The button that cycles AE / FE / EU. */
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/networktool/NetworkStatusScreen;addToLeftToolbar(Lnet/minecraft/client/gui/components/Button;)Lnet/minecraft/client/gui/components/Button;"),
            require = 0)
    private Button ashfall$noUnitButton(NetworkStatusScreen screen, Button button) {
        return button;
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"), require = 0)
    private void ashfall$noEnergyRows(CallbackInfo ci) {
        for (String row : ENERGY_ROWS) setTextHidden(row, true);
        setTextContent("dialog_title", Component.translatable("ashfall.ae2.network_details"));
    }
}
