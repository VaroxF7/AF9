package brachy.modularui.core.mixins.client;

import brachy.modularui.screen.ClientScreenHandler;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class GuiMixin {

    @Shadow
    private @Nullable Screen screen;

    @Inject(method = "setScreen",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;removed()V"))
    private void modularui$trackRealScreenClose(@Nullable Screen newScreen, CallbackInfo ci) {
        if (newScreen == null) {
            // the ScreenEvent.Closing is also closed when the screen is transitioning to another screen,
            // but we only want to know when the next screen is null, so that all screens close.
            ClientScreenHandler.onCloseScreens(this.screen);
        }
    }
}
