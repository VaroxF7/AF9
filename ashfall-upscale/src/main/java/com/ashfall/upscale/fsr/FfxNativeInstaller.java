package com.ashfall.upscale.fsr;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Properties;

/**
 * Unpacks AMD's signed FSR SDK DLLs from the mod jar into {@code <game dir>/ashfall_upscale/natives}.
 *
 * <p>The loader DLL finds {@code amd_fidelityfx_upscaler_vk.dll} next to itself, so both files have to sit
 * in the same real directory. They are written byte for byte, which keeps AMD's signature valid.
 */
public final class FfxNativeInstaller {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");
    static final String RESOURCE_ROOT = "/ashfall_upscale/natives/";
    static final String MANIFEST = "ffx-natives.properties";
    private static final String LICENSE = "AMD-FidelityFX-SDK-LICENSE.md";

    private FfxNativeInstaller() {
    }

    public static boolean isSupportedPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        return os.startsWith("windows") && (arch.equals("amd64") || arch.equals("x86_64"));
    }

    /**
     * Makes sure every bundled DLL exists in {@code targetDir} with the expected content.
     *
     * @return true if all files are present and verified
     */
    public static boolean install(Path targetDir) {
        try {
            Properties manifest = new Properties();
            try (InputStream in = open(MANIFEST)) {
                manifest.load(in);
            }
            Files.createDirectories(targetDir);
            for (String name : manifest.getProperty("files").split(",")) {
                installFile(targetDir.resolve(name), name, manifest.getProperty("sha256." + name));
            }
            try (InputStream in = open(LICENSE)) {
                Files.copy(in, targetDir.resolve(LICENSE), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("Could not unpack the AMD FSR files to {}; FSR is unavailable", targetDir, e);
            return false;
        }
    }

    private static void installFile(Path target, String name, String expectedSha256) throws IOException {
        if (Files.isRegularFile(target) && sha256(target).equals(expectedSha256)) {
            return;
        }
        Path part = Files.createTempFile(target.getParent(), name, ".part");
        try {
            try (InputStream in = open(name)) {
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
            }
            String actual = sha256(part);
            if (!actual.equals(expectedSha256)) {
                throw new IOException("Bundled " + name + " is damaged: SHA-256 " + actual);
            }
            try {
                Files.move(part, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            }
            LOGGER.info("Unpacked {} to {}", name, target);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static InputStream open(String name) throws IOException {
        InputStream in = FfxNativeInstaller.class.getResourceAsStream(RESOURCE_ROOT + name);
        if (in == null) {
            throw new IOException("Missing from the mod jar: " + RESOURCE_ROOT + name);
        }
        return in;
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = in.read(buffer)) > 0; ) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
