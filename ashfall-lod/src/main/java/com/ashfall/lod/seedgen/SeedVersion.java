package com.ashfall.lod.seedgen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import net.minecraft.SharedConstants;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A number that changes when the land a seed gives may have changed: another seed, another game version, another build of a mod that takes part in world
 * generation, other settings of it, or other data packs in the world. SeedGen's stored chunks of an older number are built again.
 *
 * <p>Mods that only bring items, screens or sounds do not count, so updating them does not cost a rebuild.
 */
final class SeedVersion {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen");

    /** Raise it when SeedGen itself builds something visibly different. */
    private static final int SEEDGEN = 1;

    /** Files that only mods with a hand in world generation have. {@code trees/} is where Dynamic Trees and its add-ons keep theirs. */
    private static final Pattern WORLD_DATA = Pattern.compile(
            "(data/[^/]+/(worldgen|dimension|dimension_type|structure|neoforge/biome_modifier|neoforge/structure_modifier)/|trees/[^/]+/).+");
    private static final Pattern NO_MATTER = Pattern.compile("(assets/|META-INF/|data/[^/]+/(recipe|advancement|loot_table)/).*|.*/");

    /** The mods cannot change while the game runs. */
    private static String mods;

    private SeedVersion() {
    }

    /** Reads files, so not on the client thread. Never 0. */
    static long of(ServerLevel level) {
        long start = System.nanoTime();
        StringBuilder all = new StringBuilder();
        all.append(SEEDGEN).append(' ').append(SharedConstants.getCurrentVersion().id()).append(' ').append(level.getSeed())
                .append(' ').append(level.getServer().getWorldGenSettings().options().generateStructures()).append('\n');
        synchronized (SeedVersion.class) {
            if (mods == null) {
                mods = mods(level.getChunkSource().getGenerator());
            }
            all.append(mods);
        }
        level.getServer().getPackRepository().getSelectedIds().stream().filter(id -> !id.startsWith("mod/") && !id.startsWith("mod:"))
                .forEach(id -> all.append(id).append('\n'));
        all.append(files(level.getServer().getWorldPath(LevelResource.DATAPACK_DIR)));
        long hash = com.google.common.hash.Hashing.sha256().hashString(all, StandardCharsets.UTF_8).asLong();
        LOGGER.debug("SeedGen version {} after {} ms from\n{}", hash, (System.nanoTime() - start) / 1_000_000, all);
        return hash == 0 ? 1 : hash;
    }

    private static String mods(ChunkGenerator generator) {
        List<String> lines = new ArrayList<>();
        for (IModFileInfo info : ModList.get().getModFiles()) {
            String id = info.getMods().isEmpty() ? info.getFile().getFileName() : info.getMods().getFirst().getModId();
            if (id.equals("minecraft") || id.equals("ashfall_lod")) {
                continue;
            }
            if (id.equals("neoforge")) {
                lines.add(id + ' ' + info.versionString());
                continue;
            }
            String content = content(info);
            if (content != null) {
                lines.add(id + ' ' + info.versionString() + ' ' + content + ' ' + settings(id));
            }
        }
        lines.sort(null);
        return String.join("\n", lines) + '\n' + generator.getClass().getName() + '\n';
    }

    /** A checksum of a mod's code and data, or null if it has nothing to do with world generation. */
    private static String content(IModFileInfo info) {
        Path path = info.getFile().getFilePath();
        try {
            if (!Files.isRegularFile(path)) {
                // A folder in a development environment.
                return files(path);
            }
            if (path.getFileSystem() != java.nio.file.FileSystems.getDefault()) {
                return info.getFile().getContents().getChecksum().orElse("");
            }
            try (ZipFile zip = new ZipFile(path.toFile())) {
                // The checksums are in the list of contents, so nothing has to be unpacked.
                List<ZipEntry> entries = zip.stream().map(e -> (ZipEntry) e).toList();
                if (entries.stream().noneMatch(e -> WORLD_DATA.matcher(e.getName()).matches())) {
                    return null;
                }
                CRC32 sum = new CRC32();
                entries.stream().filter(e -> !NO_MATTER.matcher(e.getName()).matches()).map(e -> e.getName() + e.getCrc()).sorted()
                        .forEach(e -> sum.update(e.getBytes(StandardCharsets.UTF_8)));
                return Long.toHexString(sum.getValue());
            }
        } catch (IOException e) {
            LOGGER.warn("Cannot read {} to see whether it changed", path, e);
            return "";
        }
    }

    private static String settings(String modId) {
        Path config = FMLPaths.CONFIGDIR.get();
        try (Stream<Path> files = Files.list(config)) {
            StringBuilder all = new StringBuilder();
            files.filter(file -> {
                String name = file.getFileName().toString();
                return name.equals(modId) || name.startsWith(modId + "-") || name.startsWith(modId + ".");
            }).filter(file -> !file.getFileName().toString().contains("client") && !file.getFileName().toString().endsWith(".bak"))
                    .sorted().forEach(file -> all.append(files(file)));
            return all.toString();
        } catch (IOException e) {
            return "";
        }
    }

    /** A checksum of all files in a folder, or of one file. Empty if there are none. */
    private static String files(Path root) {
        if (!Files.exists(root)) {
            return "";
        }
        try (Stream<Path> files = Files.walk(root)) {
            CRC32 sum = new CRC32();
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                sum.update(root.relativize(file).toString().replace('\\', '/').getBytes(StandardCharsets.UTF_8));
                sum.update(Files.readAllBytes(file));
            }
            return sum.getValue() == 0 ? "" : Long.toHexString(sum.getValue());
        } catch (IOException e) {
            LOGGER.warn("Cannot read {} to see whether it changed", root, e);
            return "";
        }
    }
}
