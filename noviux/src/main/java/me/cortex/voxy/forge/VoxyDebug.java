package me.cortex.voxy.forge;

import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;

/** Debug helper (local port only): dumps a GL colour texture to a PNG so we can see what Voxy rendered. */
public final class VoxyDebug {
    private VoxyDebug() {}

    public static volatile boolean dump;
    public static final File DIR = new File(System.getProperty("noviux.debugdir", "C:/Users/Arnik/curseforge/minecraft/bench/debug"));

    public static void dumpTexture(int tex, String name) {
        try {
            DIR.mkdirs();
            int w = GL45C.glGetTextureLevelParameteri(tex, 0, GL11C.GL_TEXTURE_WIDTH);
            int h = GL45C.glGetTextureLevelParameteri(tex, 0, GL11C.GL_TEXTURE_HEIGHT);
            var buf = MemoryUtil.memAlloc(w * h * 4);
            GL45C.glGetTextureImage(tex, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, buf);
            var img = new NativeImage(w, h, false);
            long nonZeroAlpha = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = (y * w + x) * 4;
                    int r = buf.get(i) & 0xFF, g = buf.get(i + 1) & 0xFF, b = buf.get(i + 2) & 0xFF, a = buf.get(i + 3) & 0xFF;
                    if (a != 0) nonZeroAlpha++;
                    //flip vertically (GL origin bottom left) and force opaque so the colour is visible
                    img.setPixelRGBA(x, h - 1 - y, 0xFF000000 | (b << 16) | (g << 8) | r);
                }
            }
            MemoryUtil.memFree(buf);
            img.writeToFile(new File(DIR, name));
            img.close();
            Logger.info("voxy debug: dumped " + name + " " + w + "x" + h + " pixelsWithAlpha=" + nonZeroAlpha);
        } catch (Throwable t) {
            Logger.error("voxy debug dump failed", t);
        }
    }

    public static void dumpDepth(int tex, String name) {
        try {
            int w = GL45C.glGetTextureLevelParameteri(tex, 0, GL11C.GL_TEXTURE_WIDTH);
            int h = GL45C.glGetTextureLevelParameteri(tex, 0, GL11C.GL_TEXTURE_HEIGHT);
            var buf = MemoryUtil.memAllocFloat(w * h);
            GL45C.glGetTextureImage(tex, 0, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, buf);
            var img = new NativeImage(w, h, false);
            float mn = 2, mx = -1; long far = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    float d = buf.get(y * w + x);
                    mn = Math.min(mn, d); mx = Math.max(mx, d);
                    if (d >= 0.99999f) far++;
                    int v = (int) (Math.max(0, Math.min(1, d)) * 255);
                    img.setPixelRGBA(x, h - 1 - y, 0xFF000000 | (v << 16) | (v << 8) | v);
                }
            }
            MemoryUtil.memFree(buf);
            img.writeToFile(new File(DIR, name));
            img.close();
            Logger.info("voxy debug: depth " + name + " " + w + "x" + h + " min=" + mn + " max=" + mx + " farPixels=" + far);
        } catch (Throwable t) {
            Logger.error("voxy depth dump failed", t);
        }
    }
}
