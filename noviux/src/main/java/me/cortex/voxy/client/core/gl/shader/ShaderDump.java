package me.cortex.voxy.client.core.gl.shader;

import me.cortex.voxy.common.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Debug only (Noviux, local port): with -Dnoviux.dumpShaders=&lt;folder&gt; every program Voxy compiles (its own shaders and the shader pack patched LOD shaders) is written
 * out exactly as the driver receives it, one folder per program with one file per stage. Used to validate all shaders offline with a second, strict GLSL compiler
 * (Mesa), i.e. what a different vendor's driver would get. Off (no cost) unless the property is set.
 */
public final class ShaderDump {
    private ShaderDump() {}

    private static final String DIR = System.getProperty("noviux.dumpShaders", "");
    private static final Set<Integer> SEEN = new HashSet<>();
    private static int seq;

    public static synchronized void dump(Map<ShaderType, String> sources) {
        if (DIR.isEmpty()) return;
        try {
            int hash = sources.hashCode();
            if (!SEEN.add(hash)) return;
            Path dir = Path.of(DIR, String.format("%04d_%08x", seq++, hash));
            Files.createDirectories(dir);
            for (var e : sources.entrySet()) {
                String ext = switch (e.getKey()) {
                    case VERTEX -> "vert";
                    case FRAGMENT -> "frag";
                    case COMPUTE -> "comp";
                    case MESH -> "mesh";
                    case TASK -> "task";
                };
                Files.writeString(dir.resolve("shader." + ext), e.getValue(), StandardCharsets.UTF_8);
            }
        } catch (Throwable t) {
            Logger.warn("noviux: shader dump failed: " + t);
        }
    }
}
