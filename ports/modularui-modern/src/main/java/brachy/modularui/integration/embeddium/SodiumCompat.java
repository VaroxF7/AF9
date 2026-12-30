package brachy.modularui.integration.embeddium;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.util.Collection;

public class SodiumCompat {

    public static void markSpritesAsActive(Collection<TextureAtlasSprite> sprites) {
        // Sodium 0.9.4 for MC 26.4 removed SpriteUtil.INSTANCE.markSpriteActive;
        // animated GUI sprites are tracked automatically by MC 26.4 GuiRenderer.
    }
}
