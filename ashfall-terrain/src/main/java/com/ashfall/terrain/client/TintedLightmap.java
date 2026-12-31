package com.ashfall.terrain.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.neoforged.neoforge.client.event.FrameGraphSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

/**
 * The lightmap (16 by 16 colours, block light across and daylight down) with the light of the caves and the seas. The game works it out on the graphics card and has no
 * place to change single entries, so where one of these lights is on, the same sums are done here once a tick and written over the finished picture before anything of the
 * level is drawn. Everywhere else the game's own lightmap stays untouched.
 */
final class TintedLightmap {

    private static final int SIZE = 16;

    private TintedLightmap() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(TintedLightmap::onFrame);
    }

    private static void onFrame(FrameGraphSetupEvent event) {
        var renderer = Minecraft.getInstance().gameRenderer;
        LightmapRenderState state = renderer.gameRenderState().lightmapRenderState;
        if (!state.needsUpdate || !CaveAtmosphere.lightOn() && !OceanAtmosphere.lightOn()) return;
        ByteBuffer pixels = MemoryUtil.memAlloc(SIZE * SIZE * 4);
        try {
            Vector3f colour = new Vector3f();
            for (int sky = 0; sky < SIZE; sky++) {
                for (int block = 0; block < SIZE; block++) {
                    entry(state, block, sky, colour);
                    pixels.put(channel(colour.x)).put(channel(colour.y)).put(channel(colour.z)).put((byte) 255);
                }
            }
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(renderer.levelLightmap().texture(), pixels.flip(), 0, 0, 0, 0, SIZE, SIZE);
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static byte channel(float value) {
        return (byte) Math.round(value * 255f);
    }

    /** One entry: the sums of the game's {@code core/lightmap.fsh}, and in the middle of them, before night vision, the light of the place. */
    static void entry(LightmapRenderState state, int block, int sky, Vector3f out) {
        float skyLight = brightness(sky) * state.skyFactor, blockLight = brightness(block) * state.blockFactor;
        float pale = 0.9f * (2f * block / 15f - 1f) * (2f * block / 15f - 1f);
        Vector3fc tint = state.blockLightTint, ambient = state.ambientColor, day = state.skyLightColor;
        float r = day.x() * skyLight + (tint.x() + (1f - tint.x()) * pale) * blockLight;
        float g = day.y() * skyLight + (tint.y() + (1f - tint.y()) * pale) * blockLight;
        float b = day.z() * skyLight + (tint.z() + (1f - tint.z()) * pale) * blockLight;
        float night = state.nightVisionEffectIntensity;
        float nightR = state.nightVisionColor.x() * night, nightG = state.nightVisionColor.y() * night, nightB = state.nightVisionColor.z() * night;
        float dark = state.bossOverlayWorldDarkening;
        out.set((ambient.x() + r) * (1f - 0.3f * dark), (ambient.y() + g) * (1f - 0.4f * dark), (ambient.z() + b) * (1f - 0.4f * dark));
        float oldR = out.x, oldG = out.y, oldB = out.z;
        CaveAtmosphere.adjustLightmap(1f, block, sky, out);
        OceanAtmosphere.adjustLightmap(1f, block, sky, out);
        if (out.x == oldR && out.y == oldG && out.z == oldB) {
            out.set((Math.max(ambient.x(), nightR) + r) * (1f - 0.3f * dark), (Math.max(ambient.y(), nightG) + g) * (1f - 0.4f * dark),
                    (Math.max(ambient.z(), nightB) + b) * (1f - 0.4f * dark));
        } else {
            out.set(Math.max(out.x, nightR), Math.max(out.y, nightG), Math.max(out.z, nightB));
        }
        out.sub(state.darknessEffectScale, state.darknessEffectScale, state.darknessEffectScale);
        out.set(Math.clamp(out.x, 0f, 1f), Math.clamp(out.y, 0f, 1f), Math.clamp(out.z, 0f, 1f));
        float most = Math.max(out.x, Math.max(out.y, out.z));
        if (most > 0f) out.mul(1f + (lifted(most) / most - 1f) * state.brightness);
        out.set(Math.min(out.x, 1f), Math.min(out.y, 1f), Math.min(out.z, 1f));
    }

    private static float brightness(int level) {
        float v = level / 15f;
        return v / (4f - 3f * v);
    }

    private static float lifted(float value) {
        float dark = 1f - value;
        return 1f - dark * dark * dark * dark;
    }

    /** Turns the colour one wants to see into the one that the game's brightness curve (at its default setting) makes it of. */
    static void beforeCurve(float[] shown) {
        float most = Math.max(shown[0], Math.max(shown[1], shown[2])), wanted = Math.min(most, 1f), low = 0f, high = 1f;
        if (most <= 0f) return;
        for (int i = 0; i < 24; i++) {
            float x = (low + high) * 0.5f;
            if ((x + lifted(x)) * 0.5f < wanted) low = x;
            else high = x;
        }
        for (int c = 0; c < 3; c++) shown[c] = Math.min(shown[c], 1f) * (low + high) * 0.5f / wanted;
    }
}
