package com.gregtechceu.gtceu.client.util;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.model.ctm.GTTextureMetadata;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;

import lombok.experimental.UtilityClass;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@UtilityClass
public class TextureMetadataHelper {

    private static final Map<Identifier, Optional<GTTextureMetadata>> metadataCache = new ConcurrentHashMap<>();

    public static Optional<GTTextureMetadata> getMetadata(Identifier res) {
        return metadataCache.computeIfAbsent(res, loc -> {
            try {
                return Minecraft.getInstance().getResourceManager().getResource(res)
                        .flatMap(GTTextureMetadata::getForResourceUnsafe);
            } catch (Exception e) {
                // the real exception that's caught should always be an IOException,
                // but @SneakyThrows hides that from us so we catch all exceptions instead.
                GTCEu.LOGGER.error("Error loading metadata for location {}", res, e);

                return Optional.empty();
            }
        });
    }

    public static Optional<GTTextureMetadata> getMetadata(TextureAtlasSprite sprite) {
        return getMetadata(spriteToAbsolute(sprite.contents().name()));
    }

    public static Optional<GTTextureMetadata> getMetadataFromRelativeLocation(Identifier relativeLocation) {
        return getMetadata(spriteToAbsolute(relativeLocation));
    }

    public static Identifier spriteToAbsolute(Identifier sprite) {
        if (!sprite.getPath().startsWith("textures/")) {
            sprite = sprite.withPrefix("textures/");
        }
        if (!sprite.getPath().endsWith(".png")) {
            sprite = sprite.withSuffix(".png");
        }
        return sprite;
    }

    static void invalidateCaches() {
        metadataCache.clear();
    }
}
