package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.stream.IntStream;

/** Manual (set MAP_DUMP=1): dumps heights+biomes of a square to /tmp/mapdump (env MAP_HALF, MAP_STEP, MAP_SEED). */
class MapDumpTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "MAP_DUMP", matches = ".+")
    void dump() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource src = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        long seed = Long.parseLong(System.getenv().getOrDefault("MAP_SEED", "5807981371709050635"));
        int half = Integer.parseInt(System.getenv().getOrDefault("MAP_HALF", "5000"));
        int step = Integer.parseInt(System.getenv().getOrDefault("MAP_STEP", "1"));
        int cx = Integer.parseInt(System.getenv().getOrDefault("MAP_CX", "0"));
        int cz = Integer.parseInt(System.getenv().getOrDefault("MAP_CZ", "0"));
        src.initForSeed(seed);
        int n = 2 * half / step;
        File dir = new File("/tmp/mapdump"); dir.mkdirs();
        short[] hs = new short[n * n];
        byte[] bs = new byte[n * n];
        Map<String, Integer> ids = Collections.synchronizedMap(new LinkedHashMap<>());
        long t0 = System.currentTimeMillis();
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                int x = cx - half + i * step, z = cz - half + j * step;
                hs[j * n + i] = (short) src.heightAt(x, z, 63);
                String name = src.getBiomeAtBlock(x, z).unwrapKey().map(k -> k.location().toString()).orElse("?");
                Integer id;
                synchronized (ids) { id = ids.computeIfAbsent(name, k -> ids.size()); }
                bs[j * n + i] = (byte) (int) id;
            }
        });
        System.out.println("MAPDUMP ms=" + (System.currentTimeMillis() - t0) + " n=" + n + " biomes=" + ids.size());
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(dir, "h.bin"))))) {
            ByteBuffer bb = ByteBuffer.allocate(hs.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            bb.asShortBuffer().put(hs); o.write(bb.array());
        }
        try (FileOutputStream o = new FileOutputStream(new File(dir, "b.bin"))) { o.write(bs); }
        try (PrintWriter w = new PrintWriter(new File(dir, "names.txt"))) {
            ids.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e -> w.println(e.getKey()));
            w.println("#n=" + n + " seed=" + seed + " half=" + half + " step=" + step + " cx=" + cx + " cz=" + cz);
        }
    }
}
