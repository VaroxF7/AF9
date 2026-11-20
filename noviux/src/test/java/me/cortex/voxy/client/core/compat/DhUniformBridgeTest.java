package me.cortex.voxy.client.core.compat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DhUniformBridgeTest {

    @Test
    void photonPackWithVoxyJsonNeverEnablesDhBridge(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("world0"));
        Files.createDirectories(root.resolve("include/misc"));
        Files.writeString(root.resolve("world0/voxy.json"), "{\"version\":1}");
        Files.writeString(root.resolve("include/misc/lod_mod_support.glsl"), "#if defined DISTANT_HORIZONS\n#elif defined VOXY\n#endif\n");

        assertFalse(DhUniformBridge.inspectShaderPackRoot(root));
    }

    @Test
    void complementaryStylePackEnablesDhBridge(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("program"));
        Files.writeString(root.resolve("program/deferred1.glsl"), "#ifdef DISTANT_HORIZONS\nfloat z0DH = texelFetch(dhDepthTex, texelCoord, 0).r;\n#endif\n");

        assertTrue(DhUniformBridge.inspectShaderPackRoot(root));
    }

    @Test
    void makeupStylePackWithDhDepthTexEnablesDhBridge(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("common"));
        Files.writeString(root.resolve("common/solid_blocks_fragment.glsl"), "uniform sampler2D dhDepthTex0;\n");

        assertTrue(DhUniformBridge.inspectShaderPackRoot(root));
    }

    @Test
    void legacyPackWithoutDhOrVoxyDisablesDhBridge(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("program"));
        Files.writeString(root.resolve("program/final.fsh"), "void main() { gl_FragColor = vec4(1.0); }\n");

        assertFalse(DhUniformBridge.inspectShaderPackRoot(root));
    }
}
