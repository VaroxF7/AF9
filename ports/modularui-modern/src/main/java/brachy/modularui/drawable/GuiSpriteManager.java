package brachy.modularui.drawable;

import brachy.modularui.ModularUI;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

import org.jetbrains.annotations.NotNull;

/**
 * Provides access to the vanilla MC 26.4 GUI sprite atlas via {@link net.minecraft.client.resources.model.sprite.AtlasManager}.
 */
public class GuiSpriteManager {

    public static final Identifier LOCATION_GUI = ModularUI.id("textures/atlas/gui.png");
    private static final GuiSpriteManager INSTANCE = new GuiSpriteManager();

    private GuiSpriteManager() {}

    public static GuiSpriteManager getInstance() {
        return INSTANCE;
    }

    public @NotNull TextureAtlas getAtlas() {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.GUI);
    }

    public @NotNull TextureAtlasSprite getSprite(@NotNull Identifier location) {
        return getAtlas().getSprite(location);
    }
}
