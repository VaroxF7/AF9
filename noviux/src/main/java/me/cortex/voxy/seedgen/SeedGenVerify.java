package me.cortex.voxy.seedgen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.core.SeedChunk;
import me.cortex.voxy.seedgen.core.SeedCore;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * {@code /voxy seedgen verify}: builds the chunks the client has loaded around the player from the seed once more and compares them with the loaded ones, block for
 * block from eight blocks under the ground up: trees, plants, structures and rivers included. It works the same in single player and on a server, whose chunks are only
 * read from the client's memory. What players or time changed since a chunk was generated counts as a difference.
 */
public final class SeedGenVerify {
    private static final int BELOW_GROUND = 8;
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private SeedGenVerify() {}

    /** the blocks of a loaded chunk from {@code from} up, one column after the other */
    private record Loaded(ChunkPos pos, int from, int height, BlockState[] states) {}

    /** Starts the comparison. {@code say} gets the lines for the chat, on the client's thread. */
    public static void start(int radius, Consumer<String> say) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            say.accept("Join a world first.");
            return;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            say.accept("SeedGen is still comparing.");
            return;
        }
        boolean started = false;
        try {
            if (!(SeedSource.terrainFor(level.dimension()) instanceof NovigenSeedTerrain terrain)) {
                say.accept("There is nothing to compare: this dimension is not made by Novigen, or its seed is not known.");
                return;
            }
            SeedCore core = terrain.core(level.dimension(), level.dimensionTypeId(), VoxySeedGenConfig.get().structures && SeedSource.generatesStructures(), 192L << 20);
            List<Loaded> chunks = new ArrayList<>();
            ChunkPos middle = client.player.chunkPosition();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(middle.x + dx, middle.z + dz, ChunkStatus.FULL, false);
                    if (chunk != null) chunks.add(read(chunk));
                }
            }
            if (chunks.isEmpty()) {
                say.accept("No chunks are loaded here yet.");
                return;
            }
            say.accept("SeedGen is building the " + chunks.size() + " chunks around you from the seed and compares them.");
            Thread worker = new Thread(() -> {
                try {
                    List<String> lines = compare(core, chunks);
                    record(lines);
                    client.execute(() -> lines.stream().limit(6L).forEach(say));
                } catch (Throwable e) {
                    VoxySeedGen.LOGGER.error("Voxy SeedGen could not compare the loaded chunks", e);
                    client.execute(() -> say.accept("The comparison failed: " + e + ". Details are in the log."));
                } finally {
                    core.clear();
                    RUNNING.set(false);
                }
            }, "VoxySeedGen verify");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
            started = true;
        } catch (LinkageError | RuntimeException e) {
            VoxySeedGen.LOGGER.error("Voxy SeedGen could not compare the loaded chunks", e);
            say.accept("The comparison failed: " + e + ". Details are in the log.");
        } finally {
            if (!started) RUNNING.set(false);
        }
    }

    private static Loaded read(LevelChunk chunk) {
        int lowest = Integer.MAX_VALUE;
        for (int i = 0; i < 256; i++) lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i & 15, i >> 4));
        int from = Math.max(chunk.getMinBuildHeight(), lowest - BELOW_GROUND - 32);
        int height = Math.max(0, Math.min(chunk.getMaxBuildHeight(), chunk.getHighestSectionPosition() + 16) - from);
        BlockState[] states = new BlockState[256 * height];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            for (int y = 0; y < height; y++) states[i * height + y] = chunk.getBlockState(pos.set(i & 15, from + y, i >> 4));
        }
        return new Loaded(chunk.getPos(), from, height, states);
    }

    private static List<String> compare(SeedCore core, List<Loaded> chunks) {
        long columns = 0L, sameHeight = 0L, sameTop = 0L, sameColumn = 0L, blocks = 0L, sameBlocks = 0L;
        Map<String, Integer> pairs = new HashMap<>();
        Map<String, String> places = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Loaded real : chunks) {
            SeedChunk built = core.chunk(real.pos.x, real.pos.z);
            int height = real.height;
            for (int i = 0; i < 256; i++) {
                int realTop = height - 1;
                while (realTop > 0 && real.states[i * height + realTop].isAir()) realTop--;
                int top = built.getHighestBlock(i & 15, i >> 4) - real.from;
                int ground = Math.min(realTop, built.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i & 15, i >> 4) - real.from);
                columns++;
                if (top == realTop) sameHeight++;
                boolean same = true;
                for (int y = Math.max(top, realTop); y >= Math.max(0, ground - BELOW_GROUND); y--) {
                    BlockState was = y < height ? real.states[i * height + y] : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                    BlockState is = built.getBlockState(pos.set(i & 15, real.from + y, i >> 4));
                    if (y <= ground && !visible(built, pos)) continue;
                    blocks++;
                    if (was == is || was.isAir() && is.isAir()) {
                        sameBlocks++;
                        if (y == realTop && y == top) sameTop++;
                        continue;
                    }
                    same = false;
                    String pair = name(was) + " in the world, " + name(is) + " from the seed";
                    pairs.merge(pair, 1, Integer::sum);
                    places.putIfAbsent(pair, (real.pos.getMinBlockX() + (i & 15)) + " " + (real.from + y) + " " + (real.pos.getMinBlockZ() + (i >> 4)));
                }
                if (same) sameColumn++;
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "SeedGen compared %,d chunks: %.2f%% of the visible blocks are the same.", chunks.size(), percent(sameBlocks, blocks)));
        lines.add(String.format(Locale.ROOT, "Same height in %.2f%% of the columns, same block on top in %.2f%%, the whole column in %.2f%%.", percent(sameHeight, columns), percent(sameTop, columns), percent(sameColumn, columns)));
        if (!pairs.isEmpty()) lines.add("Lakes and trees at the edge of two chunks depend on which chunk was made first, so marshes and mountain forests never reach 100%.");
        if (!pairs.isEmpty()) lines.add("Most common differences (all of them are in noviux-seedgen-verify.txt in the game folder):");
        pairs.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(200L)
                .forEach(entry -> lines.add("  " + entry.getValue() + "x " + entry.getKey() + ", for example at " + places.get(entry.getKey())));
        return lines;
    }

    /** whether far terrain shows this block at all: rock and ore behind other blocks are left as they come, on purpose */
    private static boolean visible(SeedChunk built, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (next.getX() >> 4 != 0 || next.getZ() >> 4 != 0) continue; // the neighbouring chunk, its own comparison sees that edge
            if (!built.getBlockState(next).canOcclude()) return true;
        }
        return false;
    }

    private static double percent(long part, long all) {
        return all == 0L ? 100.0D : 100.0D * part / all;
    }

    private static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static void record(List<String> lines) {
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("noviux-seedgen-verify.txt");
        try {
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            VoxySeedGen.LOGGER.warn("Could not write {}", file, e);
        }
        lines.stream().limit(20L).forEach(VoxySeedGen.LOGGER::info);
    }
}
