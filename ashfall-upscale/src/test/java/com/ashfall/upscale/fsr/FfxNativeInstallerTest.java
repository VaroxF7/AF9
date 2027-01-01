package com.ashfall.upscale.fsr;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.*;

class FfxNativeInstallerTest {

    private static final String LOADER = "amd_fidelityfx_loader_vk.dll";
    private static final String UPSCALER = "amd_fidelityfx_upscaler_vk.dll";

    @Test
    void unpacksVerifiesAndRepairsTheBundledFiles(@TempDir Path dir) throws Exception {
        Path natives = dir.resolve("ashfall_upscale/natives");
        assertTrue(FfxNativeInstaller.install(natives));
        assertTrue(Files.size(natives.resolve(LOADER)) > 0);
        assertTrue(Files.size(natives.resolve(UPSCALER)) > 0);
        assertTrue(Files.isRegularFile(natives.resolve("AMD-FidelityFX-SDK-LICENSE.md")));

        // An intact file is left alone, a damaged one is replaced
        FileTime old = FileTime.fromMillis(1_000_000L);
        Files.setLastModifiedTime(natives.resolve(UPSCALER), old);
        Files.writeString(natives.resolve(LOADER), "damaged");
        assertTrue(FfxNativeInstaller.install(natives));
        assertEquals(old, Files.getLastModifiedTime(natives.resolve(UPSCALER)));
        assertTrue(Files.size(natives.resolve(LOADER)) > 1000);

        try (var files = Files.list(natives)) {
            assertEquals(3, files.count(), "no temporary files may stay behind");
        }
    }
}
