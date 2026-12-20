package me.cortex.voxy.seedgen;

import me.cortex.voxy.seedgen.terrain.ColumnSpans;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
import me.cortex.voxy.seedgen.terrain.SeedTerrain;
import me.cortex.voxy.seedgen.terrain.TerrainSettings;
import me.cortex.voxy.seedgen.terrain.TileGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@code /voxy seedgen verify}: measures how far the far LODs are from the real world. It builds the ground SeedGen would put into the LODs for columns of the
 * chunks the client has loaded around the player and compares it with the loaded chunks themselves (height, surface block, water level and biome), so it
 * works the same in single player and on a server. Trees and other features are skipped on both sides; only the ground is compared.
 *
 * <p>Runs on the client thread over a few thousand columns, reads only the client's own loaded chunks, and never talks to a server.
 */
public final class SeedGenVerify {
    private SeedGenVerify() {}

    private static final int MAX_COLUMNS = 6000;

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static String id(Holder<Biome> biome) {
        return biome.unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    private static <K> void count(Map<K, Integer> map, K key) {
        map.merge(key, 1, Integer::sum);
    }

    private static List<String> top(Map<String, Integer> map, int n) {
        List<String> out = new ArrayList<>();
        map.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(n)
                .forEach(e -> out.add("    " + e.getValue() + "  " + e.getKey()));
        return out;
    }

    public static List<String> run(int radiusChunks) {
        List<String> lines = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            lines.add("Not in a world.");
            return lines;
        }
        TileGenerator generator;
        try {
            generator = SeedSource.terrainFor(level.dimension());
        } catch (Throwable t) {
            lines.add("Could not build the SeedGen terrain: " + t);
            return lines;
        }
        if (!(generator instanceof NovigenSeedTerrain terrain)) {
            lines.add("SeedGen does not use the novigen terrain in this dimension (it uses " + (generator == null ? "nothing: " + SeedSource.lastError : generator.getClass().getSimpleName()) + "), nothing to compare.");
            return lines;
        }

        int minY = terrain.minY();
        int height = terrain.maxY() - minY;
        BlockState[] seed = new BlockState[height];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        ChunkPos center = mc.player.chunkPosition();

        int chunks = 0;
        int columns = 0;
        int skippedModded = 0;
        int heightExact = 0;
        int structureColumns = 0;
        int structureHeightExact = 0;
        int structureBlockEqual = 0;
        int heightWithin1 = 0;
        long heightAbs = 0;
        int blockEqual = 0;
        int waterEqual = 0;
        int biomeEqual = 0;
        int noGround = 0;
        TreeMap<String, Integer> heightBuckets = new TreeMap<>();
        TreeMap<String, Integer> blockPairs = new TreeMap<>();
        TreeMap<String, Integer> biomePairs = new TreeMap<>();
        TreeMap<String, Integer> waterPairs = new TreeMap<>();
        List<String> examples = new ArrayList<>();

        outer:
        for (int ring = 0; ring <= radiusChunks; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int cx = center.x + dx;
                    int cz = center.z + dz;
                    LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    chunks++;
                    for (int lx = 1; lx < 16; lx += 4) {
                        for (int lz = 1; lz < 16; lz += 4) {
                            if (columns >= MAX_COLUMNS) break outer;
                            int x = (cx << 4) + lx;
                            int z = (cz << 4) + lz;

                            // the real ground: the first block from the top that is solid, not foliage, not fluid; the first fluid on the way is the water level
                            int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
                            int waterY = Integer.MIN_VALUE;
                            int groundY = Integer.MIN_VALUE;
                            BlockState ground = null;
                            boolean modded = false;
                            for (int y = Math.min(top, level.getMaxBuildHeight() - 1); y >= level.getMinBuildHeight(); y--) {
                                pos.set(x, y, z);
                                BlockState state = chunk.getBlockState(pos);
                                if (state.isAir()) continue;
                                if (!state.getFluidState().isEmpty()) {
                                    if (waterY == Integer.MIN_VALUE) waterY = y;
                                    continue;
                                }
                                if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) continue;
                                if (!"minecraft".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) {
                                    modded = true;
                                    continue;
                                }
                                if (state.getCollisionShape(level, pos).isEmpty()) continue;
                                ground = state;
                                groundY = y;
                                break;
                            }
                            if (ground == null) {
                                noGround++;
                                continue;
                            }
                            if (modded) {
                                skippedModded++;
                                continue;
                            }
                            columns++;

                            // SeedGen's ground
                            int seedSurface = terrain.ground(x, z, seed);
                            int seedGroundY = Integer.MIN_VALUE;
                            BlockState seedGround = null;
                            int seedWaterY = Integer.MIN_VALUE;
                            for (int i = height - 1; i >= 0; i--) {
                                BlockState state = seed[i];
                                if (state.isAir()) continue;
                                if (state.is(Blocks.WATER)) {
                                    if (seedWaterY == Integer.MIN_VALUE) seedWaterY = minY + i;
                                    continue;
                                }
                                seedGroundY = minY + i;
                                seedGround = state;
                                break;
                            }

                            int diff = seedGroundY - groundY;
                            boolean inStructure = false;
                            for (net.minecraft.world.level.levelgen.structure.StructureStart start : chunk.getAllStarts().values()) {
                                if (start.isValid() && start.getBoundingBox().isInside(x, start.getBoundingBox().minY(), z)) {
                                    inStructure = true;
                                    break;
                                }
                            }
                            if (inStructure) {
                                structureColumns++;
                                if (diff == 0) structureHeightExact++;
                                if (seedGround != null && seedGround.getBlock() == ground.getBlock()) structureBlockEqual++;
                            }
                            heightAbs += Math.abs(diff);
                            if (diff == 0) heightExact++;
                            if (Math.abs(diff) <= 1) heightWithin1++;
                            int abs = Math.abs(diff);
                            count(heightBuckets, abs == 0 ? "0 exact" : abs == 1 ? "1" : abs <= 3 ? "2-3" : abs <= 8 ? "4-8" : abs <= 32 ? "9-32" : ">32");

                            boolean sameBlock = seedGround != null && seedGround.getBlock() == ground.getBlock();
                            if (sameBlock) {
                                blockEqual++;
                            } else {
                                count(blockPairs, id(ground) + "  (real)  ->  " + (seedGround == null ? "none" : id(seedGround)) + "  (SeedGen)");
                            }

                            boolean sameWater = waterY == seedWaterY;
                            if (sameWater) {
                                waterEqual++;
                            } else {
                                count(waterPairs, "real water top " + (waterY == Integer.MIN_VALUE ? "none" : waterY) + "  vs  SeedGen " + (seedWaterY == Integer.MIN_VALUE ? "none" : seedWaterY));
                            }

                            int by = Math.max(groundY, waterY == Integer.MIN_VALUE ? groundY : waterY);
                            Holder<Biome> realBiome = chunk.getNoiseBiome(x >> 2, by >> 2, z >> 2);
                            Holder<Biome> seedBiome = terrain.biome((x >> 2) << 2, by, (z >> 2) << 2);
                            boolean sameBiome = id(realBiome).equals(id(seedBiome));
                            if (sameBiome) {
                                biomeEqual++;
                            } else {
                                count(biomePairs, id(realBiome) + "  (real)  ->  " + id(seedBiome) + "  (SeedGen)");
                            }

                            if ((diff != 0 || !sameBlock || !sameBiome || !sameWater) && examples.size() < 25) {
                                examples.add("x " + x + " z " + z + ": real y " + groundY + " " + id(ground) + " water " + (waterY == Integer.MIN_VALUE ? "-" : waterY) + " " + id(realBiome)
                                        + "  |  SeedGen y " + seedGroundY + " " + (seedGround == null ? "none" : id(seedGround)) + " water " + (seedWaterY == Integer.MIN_VALUE ? "-" : seedWaterY) + " " + id(seedBiome));
                            }
                        }
                    }
                }
            }
        }

        if (columns == 0) {
            lines.add("No loaded chunk columns to compare within " + radiusChunks + " chunks (" + chunks + " chunks loaded, " + skippedModded + " columns with modded blocks on top skipped).");
            return lines;
        }
        lines.add(String.format("Noviux SeedGen verify: %d columns in %d loaded chunks (radius %d), ground only, trees and features ignored (%d columns skipped for modded blocks on top, %d without ground)",
                columns, chunks, radiusChunks, skippedModded, noGround));
        lines.add(String.format("  height:  %.1f%% exact, %.1f%% within 1 block, mean |dy| %.2f   buckets %s", 100.0 * heightExact / columns, 100.0 * heightWithin1 / columns, (double) heightAbs / columns, heightBuckets));
        lines.add(String.format("  surface block: %.1f%% same", 100.0 * blockEqual / columns));
        if (structureColumns > 0) {
            lines.add(String.format("  inside structures: %d columns, height %.1f%% exact, top block %.1f%% same (SeedGen builds the real structure pieces and ground)", structureColumns,
                    100.0 * structureHeightExact / structureColumns, 100.0 * structureBlockEqual / structureColumns));
        } else {
            lines.add("  inside structures: no structure in the compared area");
        }
        lines.add(String.format("  water level:   %.1f%% same", 100.0 * waterEqual / columns));
        lines.add(String.format("  biome:         %.1f%% same", 100.0 * biomeEqual / columns));
        lines.add("  SeedGen biome source: " + terrain.biomeDescription());
        try {
            lines.addAll(trees(level, terrain, center, radiusChunks));
        } catch (Throwable t) {
            lines.add("  trees: could not compare (" + t + ")");
        }
        if (Boolean.getBoolean("noviux.seedgenverify")) {
            lines.addAll(serverBiomeSource(level));
        }
        if (!blockPairs.isEmpty()) {
            lines.add("  surface block differences (columns):");
            lines.addAll(top(blockPairs, 12));
        }
        if (!biomePairs.isEmpty()) {
            lines.add("  biome differences (columns):");
            lines.addAll(top(biomePairs, 12));
        }
        if (!waterPairs.isEmpty()) {
            lines.add("  water level differences (columns):");
            lines.addAll(top(waterPairs, 8));
        }
        if (!examples.isEmpty()) {
            lines.add("  first differing columns:");
            examples.forEach(e -> lines.add("    " + e));
        }
        return lines;
    }

    private static final int TREE_CHUNKS = 40;

    /**
     * Trees: for the nearest loaded chunks, builds SeedGen's columns with trees on and compares, column by column, where the real chunk has leaves or logs
     * above the ground with where SeedGen puts them (any mod's leaves and logs count). Reports how many columns have a tree on each side, how many on both,
     * and how close the tops are. Reads only the client's loaded chunks.
     */
    private static List<String> trees(ClientLevel level, NovigenSeedTerrain terrain, ChunkPos center, int radiusChunks) {
        List<String> out = new ArrayList<>();
        int minY = terrain.minY();
        TerrainSettings settings = new TerrainSettings(false, true, false, true);
        int[] seedTop = new int[256];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int chunks = 0, columns = 0, realTree = 0, seedTree = 0, both = 0, topExact = 0, topWithin2 = 0;
        long topAbs = 0;
        outer:
        for (int ring = 0; ring <= radiusChunks; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    if (chunks >= TREE_CHUNKS) break outer;
                    int cx = center.x + dx;
                    int cz = center.z + dz;
                    LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    chunks++;
                    Arrays.fill(seedTop, Integer.MIN_VALUE);
                    terrain.buildTile(cx << 4, cz << 4, 16, 1, settings, new SeedTerrain.ColumnSink() {
                        @Override public boolean wantsChunk(int chunkX, int chunkZ) { return true; }
                        @Override public void column(int x, int z, int stride, ColumnSpans spans) {
                            int top = Integer.MIN_VALUE;
                            for (int i = 0; i < spans.count(); i++) {
                                BlockState state = spans.state(i);
                                if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) top = Math.max(top, minY + spans.top(i) - 1);
                            }
                            seedTop[((x & 15) << 4) | (z & 15)] = top;
                        }
                        @Override public void chunkFinished(int chunkX, int chunkZ) {}
                    });
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int x = (cx << 4) + lx;
                            int z = (cz << 4) + lz;
                            int realTop = Integer.MIN_VALUE;
                            int top = Math.min(chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz), level.getMaxBuildHeight() - 1);
                            for (int y = top; y >= level.getMinBuildHeight(); y--) {
                                pos.set(x, y, z);
                                BlockState state = chunk.getBlockState(pos);
                                if (state.isAir()) continue;
                                if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) {
                                    if (realTop == Integer.MIN_VALUE) realTop = y;
                                    continue;
                                }
                                if (!state.getFluidState().isEmpty()) continue;
                                if (state.getCollisionShape(level, pos).isEmpty()) continue;
                                break; // the ground
                            }
                            int seed = seedTop[(lx << 4) | lz];
                            columns++;
                            boolean r = realTop != Integer.MIN_VALUE;
                            boolean s = seed != Integer.MIN_VALUE;
                            if (r) realTree++;
                            if (s) seedTree++;
                            if (r && s) {
                                both++;
                                int d = Math.abs(realTop - seed);
                                topAbs += d;
                                if (d == 0) topExact++;
                                if (d <= 2) topWithin2++;
                            }
                        }
                    }
                }
            }
        }
        if (columns == 0) {
            out.add("  trees: no loaded chunks to compare");
            return out;
        }
        int onlyReal = realTree - both;
        int onlySeed = seedTree - both;
        int agree = columns - onlyReal - onlySeed;
        out.add(String.format("  trees (%d columns in %d chunks, leaves and logs of any mod): real %.1f%% of columns, SeedGen %.1f%%", columns, chunks, 100.0 * realTree / columns, 100.0 * seedTree / columns));
        out.add(String.format("    tree / no tree agrees in %.1f%% of columns; only real %.1f%%, only SeedGen %.1f%%, both %.1f%%", 100.0 * agree / columns, 100.0 * onlyReal / columns, 100.0 * onlySeed / columns, 100.0 * both / columns));
        if (both > 0) {
            out.add(String.format("    where both have a tree: top exact %.1f%%, within 2 blocks %.1f%%, mean |dy| %.2f", 100.0 * topExact / both, 100.0 * topWithin2 / both, (double) topAbs / both));
        }
        return out;
    }

    /** with -Dnoviux.seedgenverify and a single player world only: the biome source the real generator uses, to compare its digest with SeedGen's (reads the generator, changes and ticks nothing) */
    private static List<String> serverBiomeSource(ClientLevel level) {
        List<String> out = new ArrayList<>();
        try {
            var server = Minecraft.getInstance().getSingleplayerServer();
            if (server == null) {
                out.add("  real biome source: no integrated server (multiplayer)");
                return out;
            }
            var serverLevel = server.getLevel(level.dimension());
            if (serverLevel != null && serverLevel.getChunkSource().getGenerator() instanceof novigen.worldgen.NovigenChunkGenerator novigen) {
                out.add("  real biome source:    " + novigen.getNovigenBiomeSource().describe());
            } else {
                out.add("  real biome source: the dimension's generator is not novigen");
            }
        } catch (Throwable t) {
            out.add("  real biome source: could not read (" + t + ")");
        }
        return out;
    }

    /** runs the comparison, logs it and writes it to noviux-seedgen-verify.txt in the game folder */
    public static List<String> runAndRecord(int radiusChunks) {
        List<String> lines = run(radiusChunks);
        lines.forEach(l -> VoxySeedGen.LOGGER.info("{}", l));
        try {
            Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("noviux-seedgen-verify.txt");
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            VoxySeedGen.LOGGER.warn("Could not write the verify report: {}", e.toString());
        }
        return lines;
    }
}
