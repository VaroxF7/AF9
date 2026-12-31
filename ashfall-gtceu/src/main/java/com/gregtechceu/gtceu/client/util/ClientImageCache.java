package com.gregtechceu.gtceu.client.util;

import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import com.google.common.primitives.Bytes;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.misc.ImageCache;
import com.gregtechceu.gtceu.common.network.packets.CPacketImageRequest;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@OnlyIn(Dist.CLIENT)
public class ClientImageCache {

    private static final Map<String, byte[][]> imageParts = new HashMap<>();

    private static boolean downloading = false;
    // TODO make some kind of loading icon for this
    private static final Object LOADING = new Object();
    private static final Object LOADED = new Object();
    private static final LoadingCache<String, Object> CACHE = CacheBuilder.newBuilder()
            .refreshAfterWrite(ImageCache.REFRESH_SECS, TimeUnit.SECONDS)
            .expireAfterAccess(ImageCache.EXPIRE_SECS, TimeUnit.SECONDS)
            .build(CacheLoader.from(url -> {
                if (!downloading) {
                    downloading = true;
                    GTCEu.LOGGER.debug("Requesting image {}", url);
                    ClientPacketDistributor.sendToServer(new CPacketImageRequest(url));
                }
                return LOADING;
            }));

    private static @NotNull Identifier getUrlTextureId(String url) {
        return GTCEu.id("textures/central_monitor/image_" + url.hashCode());
    }

    public static @Nullable Identifier getOrLoadTexture(String url) {
        Object state = null;

        try {
            state = CACHE.get(url);
        } catch (ExecutionException e) {
            Throwable t = e;
            if (t.getCause() != null) {
                t = t.getCause();
            }
            GTCEu.LOGGER.error("Could not load image {}", url, t);
        }
        if (state != LOADED) {
            return null;
        }

        return getUrlTextureId(url);
    }

    @ApiStatus.Internal
    public static void receiveImagePart(String url, byte[] imagePart, int index,
                                        final int totalParts) throws IOException {
        byte[][] parts = imageParts.computeIfAbsent(url, $ -> new byte[totalParts][]);
        parts[index] = imagePart;

        if (index == totalParts - 1) {
            byte[] imageBytes = Bytes.concat(parts);

            saveTexture(url, imageBytes);
            imageParts.remove(url);
            downloading = false;
        }
    }

    private static void saveTexture(String url, byte[] imageBytes) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocateDirect(imageBytes.length);
        buffer.put(imageBytes).flip();
        Identifier id = getUrlTextureId(url);

        var textureManager = Minecraft.getInstance().getTextureManager();
        textureManager.release(id);
        textureManager.registerProvider(id, new ExternalTextureProvider(
                TextureResources.from2dImage(id::toString, NativeImage.read(buffer))));

        CACHE.put(url, LOADED);
    }
}
