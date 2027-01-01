package com.ashfall.upscale.dlss;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Finds NVIDIA's signed Streamline + DLSS DLLs, either bundled in the mod jar (only when it was built with
 * {@code -PstreamlineSdk=...}) or placed by hand in one of the native search folders.
 *
 * <p>The DLLs are under NVIDIA's own licence and must not be committed to the repository.
 */
public final class StreamlineNatives {

    public static final String INTERPOSER = "sl.interposer.dll";

    /** All four have to sit in the same folder: Streamline looks for its plugins next to the interposer. */
    public static final List<String> REQUIRED_FILES =
            List.of(INTERPOSER, "sl.common.dll", "sl.dlss.dll", "nvngx_dlss.dll");

    static final String BUNDLE_ROOT = "/natives/streamline/windows-x64/";

    private StreamlineNatives() {
    }

    /** Result of a lookup: either the interposer path, or a player-readable reason. */
    public record Lookup(Path interposer, String problem) {
    }

    public static boolean isSupportedPlatform(String osName, String osArch) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        String arch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        return os.startsWith("windows") && (arch.equals("amd64") || arch.equals("x86_64"));
    }

    public static Lookup locate(List<Path> searchDirs) {
        if (!isSupportedPlatform(System.getProperty("os.name"), System.getProperty("os.arch"))) {
            return new Lookup(null, "NVIDIA only ships DLSS for Streamline on 64-bit Windows");
        }
        Lookup placed = locateIn(searchDirs);
        if (placed.interposer() != null || searchDirs == null || searchDirs.isEmpty()) {
            return placed;
        }
        if (StreamlineNatives.class.getResource(BUNDLE_ROOT + INTERPOSER) == null) {
            return placed;
        }
        Path target = searchDirs.get(0).resolve("streamline");
        try {
            extractBundle(target);
        } catch (IOException e) {
            return new Lookup(null, "could not unpack the bundled NVIDIA files to " + target + ": " + e.getMessage());
        }
        return locateIn(List.of(target));
    }

    static Lookup locateIn(List<Path> searchDirs) {
        String problem = "NVIDIA's DLSS files are not installed (" + String.join(", ", REQUIRED_FILES) + ")";
        if (searchDirs == null) {
            return new Lookup(null, problem);
        }
        for (Path dir : searchDirs) {
            if (dir == null || !Files.isRegularFile(dir.resolve(INTERPOSER))) {
                continue;
            }
            List<String> missing = new ArrayList<>();
            for (String file : REQUIRED_FILES) {
                if (!Files.isRegularFile(dir.resolve(file))) {
                    missing.add(file);
                }
            }
            if (missing.isEmpty()) {
                return new Lookup(dir.resolve(INTERPOSER).toAbsolutePath(), "");
            }
            problem = "missing next to " + INTERPOSER + " in " + dir + ": " + String.join(", ", missing);
        }
        return new Lookup(null, problem);
    }

    private static void extractBundle(Path target) throws IOException {
        Files.createDirectories(target);
        for (String file : REQUIRED_FILES) {
            try (InputStream in = StreamlineNatives.class.getResourceAsStream(BUNDLE_ROOT + file)) {
                if (in == null) {
                    throw new IOException(file + " is not in the mod jar");
                }
                byte[] bytes = in.readAllBytes();
                Path out = target.resolve(file);
                if (Files.isRegularFile(out) && Arrays.equals(Files.readAllBytes(out), bytes)) {
                    continue; // unchanged; it may also be locked by a second running game
                }
                Path temp = Files.write(target.resolve(file + ".tmp"), bytes);
                Files.move(temp, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
