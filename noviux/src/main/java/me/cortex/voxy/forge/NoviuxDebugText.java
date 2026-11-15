package me.cortex.voxy.forge;

import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.commonImpl.VoxyCommon;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** F3 screen entry of the port (Voxy's version line): grey = no instance, green = LOD renderer running. Cheap, one line. */
public final class NoviuxDebugText {
    private NoviuxDebugText() {}

    @SubscribeEvent
    public static void onDebugText(CustomizeGuiOverlayEvent.DebugText event) {
        if (!Minecraft.getInstance().options.renderDebug) return;
        String v = VoxyCommon.MOD_VERSION;
        if (!VoxyCommon.isAvailable()) {
            event.getLeft().add(ChatFormatting.RED + "noviux-" + v);
        } else if (VoxyCommon.getInstance() == null) {
            event.getLeft().add(ChatFormatting.YELLOW + "noviux-" + v);
        } else {
            event.getLeft().add((IVoxyRenderSystemHolder.getNullable() == null ? ChatFormatting.DARK_GREEN : ChatFormatting.GREEN) + "noviux-" + v);
        }
    }
}
