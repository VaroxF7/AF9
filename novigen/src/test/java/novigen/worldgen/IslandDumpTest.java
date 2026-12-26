package novigen.worldgen;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Manual (ISLAND_DUMP=list, or the numbers of islands from that list): writes the blocks of real islands of a seed to /tmp/island-dump for tools/islands/voxel.c.
 * ISLAND_SEED, ISLAND_HALF (how far round the origin the list goes).
 */
class IslandDumpTest {

    private static final int LOW = 40, HIGH = 200;

    @Test
    @EnabledIfEnvironmentVariable(named = "ISLAND_DUMP", matches = ".+")
    void dump() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenBiomeSource source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        source.initForSeed(Long.parseLong(System.getenv().getOrDefault("ISLAND_SEED", "5807981371709050635")));
        String what = System.getenv("ISLAND_DUMP");
        List<NovigenIslands.Site> all = source.seaIslands().within(0, 0, Integer.parseInt(System.getenv().getOrDefault("ISLAND_HALF", "14000")));
        new File("/tmp/island-dump").mkdirs();
        if (what.equals("list")) {
            for (int i = 0; i < all.size(); i++) {
                NovigenIslands.Site s = all.get(i);
                double[] climate = source.climateAt(s.x, s.z);
                System.out.printf("DUMP %d %s %s r%d at %d %d temp %.2f rain %.2f%n", i, s.outline, java.util.Arrays.toString(s.reliefs), Math.round(s.radius), s.x, s.z, climate[0], climate[1]);
            }
            return;
        }
        for (String one : what.split(",")) {
            NovigenIslands.Site s = all.get(Integer.parseInt(one));
            int half = Math.min(1000, (int) (s.radius * 1.42f) + 30), n = 2 * half, minY = -64, height = 384;
            byte[] blocks = new byte[n * n * (HIGH - LOW)];
            byte[] biome = new byte[n * n];
            Map<String, Integer> names = Collections.synchronizedMap(new LinkedHashMap<>()), biomes = Collections.synchronizedMap(new LinkedHashMap<>());
            names.put("minecraft:air", 0);
            IntStream.range(0, n).parallel().forEach(j -> {
                BlockState[] states = new BlockState[height];
                for (int i = 0; i < n; i++) {
                    int x = s.x - half + i, z = s.z - half + j;
                    var b = source.getBiomeAtBlock(x, z);
                    NovigenColumns.buildColumn(source, b, x, z, minY, height, 63, states, null);
                    biome[j * n + i] = (byte) id(biomes, NovigenColumns.biomeId(b));
                    for (int y = LOW; y < HIGH; y++) {
                        BlockState state = states[y - minY];
                        if (state == null || state.isAir()) continue;
                        blocks[(j * n + i) * (HIGH - LOW) + y - LOW] = (byte) id(names, name(state));
                    }
                }
            });
            File out = new File("/tmp/island-dump/" + one);
            try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(out + ".vox")))) {
                o.write(blocks);
                o.write(biome);
            }
            try (PrintWriter w = new PrintWriter(out + ".txt")) {
                w.println(n + " " + (HIGH - LOW) + " " + LOW);
                w.println(new ArrayList<>(names.keySet()).size() + " " + biomes.size());
                names.keySet().forEach(w::println);
                biomes.keySet().forEach(w::println);
            }
            System.out.println("DUMP wrote " + out + " " + s.outline + java.util.Arrays.toString(s.reliefs) + " " + biomes.keySet());
        }
    }

    private static int id(Map<String, Integer> ids, String name) {
        synchronized (ids) {
            return ids.computeIfAbsent(name, k -> ids.size());
        }
    }

    private static String name(BlockState state) {
        Block block = state.getBlock();
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        return block instanceof SnowLayerBlock ? id + "_" + state.getValue(SnowLayerBlock.LAYERS) : id;
    }
}
