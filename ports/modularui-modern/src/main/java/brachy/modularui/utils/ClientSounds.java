package brachy.modularui.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Kept apart from the widgets, because those are also loaded by a dedicated server, which has no client classes. */
public final class ClientSounds {

    private ClientSounds() {}

    public static void playButtonClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
    }
}
