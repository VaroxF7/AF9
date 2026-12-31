package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.io.*;
import java.util.stream.IntStream;

class DuneDumpTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "DUNE_DUMP", matches = ".+")
    void dump() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource src = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        src.initForSeed(5807981371709050635L);
        int bx = 0, bz = 0, best = -1;
        if (System.getenv("DUNE_X") != null) { bx = Integer.parseInt(System.getenv("DUNE_X")); bz = Integer.parseInt(System.getenv("DUNE_Z")); }
        else {
            for (int x = -6000; x <= 6000; x += 100) for (int z = -6000; z <= 6000; z += 100) {
                int c = 0;
                for (int dx = -300; dx <= 300; dx += 100) for (int dz = -300; dz <= 300; dz += 100) {
                    String id = src.getBiomeAtBlock(x + dx, z + dz).unwrapKey().map(k -> k.location().getPath()).orElse("");
                    if (id.equals("desert")) c++;
                }
                if (c > best) { best = c; bx = x; bz = z; }
            }
        }
        System.out.println("DUNE center " + bx + " " + bz + " desert samples " + best);
        java.util.Map<String,Integer> hist = new java.util.TreeMap<>();
        for (int dx = -256; dx < 256; dx += 16) for (int dz = -256; dz < 256; dz += 16)
            hist.merge(src.getBiomeAtBlock(bx + dx, bz + dz).unwrapKey().map(k -> k.location().toString()).orElse("?"), 1, Integer::sum);
        System.out.println("DUNE biomes " + hist);
        int n = 512, minY = -96, h = 608;
        int[] top = new int[n * n];
        final int fx = bx - n / 2, fz = bz - n / 2;
        IntStream.range(0, n).parallel().forEach(j -> {
            BlockState[] st = new BlockState[h];
            for (int i = 0; i < n; i++) {
                int wx = fx + i, wz = fz + j;
                Holder<Biome> b = src.getBiomeAtBlock(wx, wz);
                int s = TerraColumns.buildColumn(src, b, wx, wz, minY, h, 63, st, new int[1]);
                int y = s, eighths = 0;
                for (int k = Math.min(h - 1, s - minY + 6); k >= 0; k--) {
                    BlockState bs = st[k];
                    if (bs.isAir()) continue;
                    y = k + minY;
                    String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bs.getBlock()).getPath();
                    if (bs.hasProperty(net.minecraft.world.level.block.SnowLayerBlock.LAYERS)) eighths = bs.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS);
                    else if (name.contains("layer")) { try { eighths = bs.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS); } catch (Exception e) { eighths = 1; } }
                    break;
                }
                top[j * n + i] = (y * 8 + eighths);
            }
        });
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(System.getenv("DUNE_OUT"))))) {
            for (int v : top) o.writeInt(v);
        }
    }
}
