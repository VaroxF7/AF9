package com.gregtechceu.gtceu.client.util;

import net.minecraft.client.renderer.texture.TextureAtlas;

/** Called whenever the sprites of a texture atlas were (re)loaded. */
@FunctionalInterface
public interface AssetEventListener {

    void accept(TextureAtlas atlas);
}
