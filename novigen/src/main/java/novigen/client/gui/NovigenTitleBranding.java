package novigen.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import novigen.api.NovigenApi;

/**
 * Draws the Novigen version label (X.X.X: Full release.Patches.HotFix) on the Minecraft start menu ({@link TitleScreen}).
 */
public final class NovigenTitleBranding {

    private NovigenTitleBranding() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(NovigenTitleBranding::onScreenRender);
    }

    static String resolveDisplayVersion() {
        return ModList.get()
                .getModContainerById(NovigenApi.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .filter(v -> v.matches("\\d+\\.\\d+\\.\\d+"))
                .orElse(NovigenApi.VERSION);
    }

    private static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof TitleScreen screen)) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        String label = "Novigen " + resolveDisplayVersion();
        int x = screen.width - font.width(label) - 4;
        int y = screen.height - 20;
        event.getGuiGraphics().drawString(font, label, x, y, 0xFFE6E6E6, true);
    }
}
