package com.ashfall.upscale.mixin;

import com.ashfall.upscale.ui.UpscaleSettingsScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds an "Ashfall Upscaling (Vulkan)" section and button directly inside Minecraft 26.4 Video Settings.
 */
@Mixin(VideoSettingsScreen.class)
public abstract class VideoSettingsScreenMixin extends OptionsSubScreen {

    protected VideoSettingsScreenMixin(Screen lastScreen, Options options, Component title) {
        super(lastScreen, options, title);
    }

    @Inject(method = "addOptions", at = @At("TAIL"))
    private void ashfallUpscale$addUpscalingButton(CallbackInfo ci) {
        if (this.list == null) {
            return;
        }
        this.list.addHeader(
                Component.translatable("ashfall_upscale.options.header")
                        .withStyle(ChatFormatting.UNDERLINE, ChatFormatting.BOLD)
        );
        this.list.addBig(
                Button.builder(
                        Component.translatable("ashfall_upscale.options.open"),
                        btn -> {
                            if (this.minecraft != null) {
                                this.minecraft.gui.setScreen(new UpscaleSettingsScreen(this, this.options));
                            }
                        }
                ).build()
        );
    }
}
