package me.cortex.voxy.client.core.compat;

import com.google.common.collect.ImmutableList;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.client.iris.VoxyDummyTexture;
import me.cortex.voxy.common.Logger;
import net.irisshaders.iris.helpers.StringPair;
import net.minecraftforge.fml.loading.LoadingModList;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL45C;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Bridges Noviux's LOD depth & projection into non-voxy.json shader packs (e.g., Complementary, Bliss, BSL, MakeUp-UltraFast)
 * via Distant Horizons uniform/sampler names without mutating DHCompat or breaking voxy.json packs like Photon.
 */
public final class DhUniformBridge {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("noviux.dhBridge", "true"));

    private static final List<String> VOXY_PATCH_MARKERS = List.of(
            "voxy.json",
            "voxy_opaque.glsl",
            "program/voxy_opaque.glsl",
            "world0/voxy.json",
            "world0/voxy_opaque.glsl",
            "world-1/voxy.json",
            "world1/voxy.json",
            "shaders/voxy.json",
            "shaders/world0/voxy.json"
    );

    private static final long MAX_SCAN_FILE_BYTES = 512L * 1024L;

    private static volatile boolean currentPackUsesDhBridge;
    private static volatile int activeLodDepthTexId;

    private DhUniformBridge() {}

    public static boolean isActive() {
        return ENABLED && IrisUtil.SHADER_SUPPORT && currentPackUsesDhBridge && !isRealDistantHorizonsLoaded();
    }

    public static void publishDepthTex(int texId) {
        activeLodDepthTexId = texId;
    }

    public static int getActiveLodDepthTexId() {
        int id = activeLodDepthTexId;
        return id != 0 ? id : VoxyDummyTexture.farDepthId();
    }

    public static void reset() {
        currentPackUsesDhBridge = false;
        activeLodDepthTexId = 0;
    }

    private static boolean isRealDistantHorizonsLoaded() {
        try {
            var modList = LoadingModList.get();
            return modList != null && modList.getModFileById("distanthorizons") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Inspects a shader pack root directory (either real filesystem or ZipFileSystem).
     * Rule 1: Any native Voxy patch (voxy.json / voxy_opaque.glsl) immediately disables DH bridging so packs like Photon
     * stay on their native VOXY path (#if defined DISTANT_HORIZONS would otherwise precede #elif defined VOXY).
     */
    public static boolean inspectShaderPackRoot(Path shaderRoot) {
        if (shaderRoot == null || !Files.exists(shaderRoot)) {
            return false;
        }
        for (String marker : VOXY_PATCH_MARKERS) {
            if (Files.exists(shaderRoot.resolve(marker))) {
                return false;
            }
        }
        final boolean[] foundVoxy = {false};
        final boolean[] foundDh = {false};
        try (var stream = Files.walk(shaderRoot, 5)) {
            var it = stream.iterator();
            while (it.hasNext()) {
                Path p = it.next();
                if (!Files.isRegularFile(p)) continue;
                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.equals("voxy.json") || name.equals("voxy_opaque.glsl")) {
                    foundVoxy[0] = true;
                    break;
                }
                if (!(name.endsWith(".glsl") || name.endsWith(".fsh") || name.endsWith(".vsh")
                        || name.endsWith(".csh") || name.endsWith(".properties"))) {
                    continue;
                }
                try {
                    if (Files.size(p) > MAX_SCAN_FILE_BYTES) continue;
                    String content = Files.readString(p);
                    if (content.contains("DISTANT_HORIZONS") || content.contains("dhDepthTex")) {
                        foundDh[0] = true;
                    }
                } catch (IOException ignored) {}
            }
        } catch (IOException ignored) {
            return false;
        }
        return !foundVoxy[0] && foundDh[0];
    }

    public static ImmutableList<StringPair> adjustEnvironmentDefines(Path shaderRoot, ImmutableList<StringPair> defines) {
        if (!ENABLED || !IrisUtil.SHADER_SUPPORT || isRealDistantHorizonsLoaded()) {
            currentPackUsesDhBridge = false;
            return defines;
        }
        boolean useDh = inspectShaderPackRoot(shaderRoot);
        currentPackUsesDhBridge = useDh;
        activeLodDepthTexId = 0;
        if (!useDh) {
            return defines;
        }
        for (StringPair pair : defines) {
            if ("DISTANT_HORIZONS".equals(pair.key())) {
                return defines;
            }
        }
        Logger.info("Noviux DhUniformBridge: enabled Distant Horizons uniform/depth bridge for non-voxy.json shader pack");
        var out = ImmutableList.<StringPair>builder();
        out.addAll(defines);
        out.add(new StringPair("DISTANT_HORIZONS", ""));
        return out.build();
    }

    public record BlitFboState(int[] savedDrawBuffers, boolean restoreDepthMask) {}

    /**
     * Rule 3: Restricts an Iris terrain G-buffer FBO to GL_COLOR_ATTACHMENT0 during NormalRenderPipeline.finish()
     * so unwritten colortex1..N MRTs are never corrupted, and disables depth writes under DhUniformBridge so
     * vanilla depthtex0 stays at 1.0 on LOD pixels while still depth-testing LOD against nearer vanilla geometry.
     */
    public static BlitFboState beginFinishBlit(int sourceFrameBuffer) {
        if (sourceFrameBuffer == 0 || !IrisUtil.irisShaderPackEnabled()) {
            return null;
        }
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, sourceFrameBuffer);
        int maxBufs = Math.min(8, Math.max(1, GL11C.glGetInteger(GL20C.GL_MAX_DRAW_BUFFERS)));
        int[] saved = new int[maxBufs];
        for (int i = 0; i < maxBufs; i++) {
            saved[i] = GL11C.glGetInteger(GL20C.GL_DRAW_BUFFER0 + i);
        }
        GL45C.glNamedFramebufferDrawBuffer(sourceFrameBuffer, GL30C.GL_COLOR_ATTACHMENT0);
        boolean dh = isActive();
        if (dh) {
            GL11C.glDepthMask(false);
        }
        return new BlitFboState(saved, dh);
    }

    public static void endFinishBlit(int sourceFrameBuffer, BlitFboState state) {
        if (state == null) {
            return;
        }
        if (state.restoreDepthMask()) {
            GL11C.glDepthMask(true);
        }
        GL45C.glNamedFramebufferDrawBuffers(sourceFrameBuffer, state.savedDrawBuffers());
    }
}
