package me.cortex.voxy.client.core.rendering.section.backend;

import me.cortex.voxy.client.core.rendering.section.backend.mesh.MeshShaderBackend;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BackendSelectorTest {

    @Test
    void parseModeHandlesDefaultsAndOverrides() {
        assertEquals(BackendSelector.BackendMode.AUTO, BackendSelector.parseMode(null));
        assertEquals(BackendSelector.BackendMode.AUTO, BackendSelector.parseMode(""));
        assertEquals(BackendSelector.BackendMode.AUTO, BackendSelector.parseMode("unknown"));
        assertEquals(BackendSelector.BackendMode.MESH, BackendSelector.parseMode("MESH"));
        assertEquals(BackendSelector.BackendMode.MESH_AMD, BackendSelector.parseMode(" meshamd "));
        assertEquals(BackendSelector.BackendMode.VISBUF, BackendSelector.parseMode(" visbuf "));
        assertEquals(BackendSelector.BackendMode.SUPERMDIC, BackendSelector.parseMode("supermdic"));
        assertEquals(BackendSelector.BackendMode.LEGACY, BackendSelector.parseMode("legacy"));
    }

    @Test
    void selectAutoModeRoutesByVendorAndShaderPack() {
        // NVIDIA RTX: uses MeshShaderBackend for BOTH no-shader and Iris/Neovis shader packs
        assertEquals(BackendSelector.BackendMode.MESH, BackendSelector.selectAutoMode(true, false, true, false, false));
        assertEquals(BackendSelector.BackendMode.MESH, BackendSelector.selectAutoMode(true, false, true, false, true));
        // Older NVIDIA without NV_mesh_shader -> CleanMDICBackend
        assertEquals(BackendSelector.BackendMode.LEGACY, BackendSelector.selectAutoMode(true, false, false, false, false));

        // AMD RX 9000 (RDNA 4): uses MeshAmdBackend without shader packs, CleanMDICBackend with shader packs
        assertEquals(BackendSelector.BackendMode.MESH_AMD, BackendSelector.selectAutoMode(false, true, true, true, false));
        assertEquals(BackendSelector.BackendMode.LEGACY, BackendSelector.selectAutoMode(false, true, true, true, true));
        assertEquals(BackendSelector.BackendMode.LEGACY, BackendSelector.selectAutoMode(false, true, false, false, false));

        // Intel / other: CleanMDICBackend
        assertEquals(BackendSelector.BackendMode.LEGACY, BackendSelector.selectAutoMode(false, false, false, false, false));
    }

    @Test
    void parseMeshletQuadsOnlyAllows16Or32() {
        assertEquals(32, MeshShaderBackend.parseMeshletQuads(null));
        assertEquals(32, MeshShaderBackend.parseMeshletQuads("32"));
        assertEquals(16, MeshShaderBackend.parseMeshletQuads(" 16 "));
        assertEquals(32, MeshShaderBackend.parseMeshletQuads("64"));
        assertEquals(32, MeshShaderBackend.parseMeshletQuads("abc"));
    }

    @Test
    void computeFarSplitDistanceSqCoversVanillaSphereAndFallbacksCleanly() {
        assertEquals(1.0e30f, MeshShaderBackend.computeFarSplitDistanceSq(192.0f, false, false));
        assertEquals(-1.0f, MeshShaderBackend.computeFarSplitDistanceSq(192.0f, true, true));

        float vanillaRd = 16.0f * 12.0f; // 192 blocks
        double expected = Math.hypot(vanillaRd + 17.0 * Math.sqrt(2.0), vanillaRd + 17.0) + 32.0;
        float actualSq = MeshShaderBackend.computeFarSplitDistanceSq(vanillaRd, true, false);
        assertEquals((float) (expected * expected), actualSq, 1.0f);
        assertTrue(actualSq > vanillaRd * vanillaRd);
    }
}
