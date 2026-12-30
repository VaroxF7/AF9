package com.ashfall.terrain.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.config.AshfallConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The ground part of Noviux SeedGen's {@code AshfallTerrain} as it was on main before {@link AshfallColumns} (its own hand-kept copy of the generator's rules), kept only
 * so the parity test can measure how far that copy was from the real chunks. Nothing else uses it.
 */
final class LegacySeedGenGround {
    private LegacySeedGenGround() {}

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState[] CANYON_BANDS = {
            Blocks.DYED_TERRACOTTA.white().defaultBlockState(), Blocks.DYED_TERRACOTTA.orange().defaultBlockState(),
            Blocks.DYED_TERRACOTTA.lightGray().defaultBlockState(), Blocks.DYED_TERRACOTTA.red().defaultBlockState(),
            Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.DYED_TERRACOTTA.lightGray().defaultBlockState()
    };

    private static int rawHeight(AshfallBiomeSource biomes, int sea, int wx, int wz) {
        return AshfallTerrain.computeHeight(biomes.getTerrainNoise(), biomes.getContinents(), wx, wz, sea,
                biomes.flatness(wx, wz), biomes.getClimateTemp(wx, wz), biomes.getClimateRain(wx, wz));
    }

    private static boolean isNearVolcano(ContinentalNoise continents, int wx, int wz) {
        if (continents == null) return false;
        long packed = continents.getVolcanoCoordinates(wx + AshfallConfig.landmassOffsetX, wz + AshfallConfig.landmassOffsetZ);
        if (packed == Long.MIN_VALUE) return false;
        float vx = ContinentalNoise.unpackVolcanoX(packed);
        float vz = ContinentalNoise.unpackVolcanoY(packed);
        double dx = (wx + AshfallConfig.landmassOffsetX) - vx;
        double dz = (wz + AshfallConfig.landmassOffsetZ) - vz;
        return dx * dx + dz * dz < ContinentalNoise.VOLCANO_RADIUS * ContinentalNoise.VOLCANO_RADIUS;
    }

    private static boolean isBadlandsBiome(Holder<Biome> biome) {
        return biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS);
    }

    private static BlockState canyonBand(NoiseGenerator noise, int y) {
        float n = 3.0f + noise.noise1(y / 5.0f) * 8.0f;
        n = n < 0.0f ? 0.0f : n > 5.9f ? 5.9f : n;
        return CANYON_BANDS[(int) n];
    }

    static int build(AshfallBiomeSource biomes, int wx, int wz, int minY, int height, int sea, BlockState[] states) {
        ContinentalNoise continents = biomes.getContinents();
        NoiseGenerator noise = biomes.getTerrainNoise();
        int maxYInclusive = minY + height - 1;
        Holder<Biome> biome = biomes.getBiomeAtBlock(wx, wz);
        String biomeId = biome.unwrapKey().map(k -> k.identifier().toString()).orElse("");

        int surfaceY = Math.max(minY + 5, Math.min(maxYInclusive - 4, rawHeight(biomes, sea, wx, wz)));
        for (int i = 0; i < height; i++) states[i] = AIR;

        // bedrock floor, stone, water (novigen fillFromNoise)
        for (int y = minY; y < minY + 5; y++) {
            boolean bedrock = y == minY || ((wx * 31 + wz * 17 + y * 13) & 3) == 0;
            states[y - minY] = bedrock ? BEDROCK : DEEPSLATE;
        }
        for (int y = minY + 5; y <= surfaceY; y++) states[y - minY] = y < 0 ? DEEPSLATE : STONE;
        for (int y = surfaceY + 1; y <= sea; y++) states[y - minY] = WATER;

        // surface (novigen buildSurface): topY is the first free y above the world surface
        int topY = Math.max(surfaceY, sea) + 1;
        int selfH = topY - 1;
        int hL = (wx & 15) > 0 ? Math.max(rawHeight(biomes, sea, wx - 1, wz), sea) : rawHeight(biomes, sea, wx - 1, wz);
        int hR = (wx & 15) < 15 ? Math.max(rawHeight(biomes, sea, wx + 1, wz), sea) : rawHeight(biomes, sea, wx + 1, wz);
        int hD = (wz & 15) > 0 ? Math.max(rawHeight(biomes, sea, wx, wz - 1), sea) : rawHeight(biomes, sea, wx, wz - 1);
        int hU = (wz & 15) < 15 ? Math.max(rawHeight(biomes, sea, wx, wz + 1), sea) : rawHeight(biomes, sea, wx, wz + 1);
        int maxDiff = Math.max(Math.max(Math.abs(selfH - hL), Math.abs(selfH - hR)), Math.max(Math.abs(selfH - hD), Math.abs(selfH - hU)));
        float detailNoise = noise.noise2(wx * 0.16f, wz * 0.16f);
        boolean isVolcano = isNearVolcano(continents, wx, wz) || biomeId.equals("biomesoplenty:volcano");

        float canyonVal = AshfallTerrain.canyonMask(noise, wx, wz);
        if (!isVolcano && topY >= sea - 1 && ((canyonVal + detailNoise * 0.16f > 0.48f) || (isBadlandsBiome(biome) && canyonVal > 0.28f))) {
            paintCanyon(states, noise, wx, wz, topY, maxDiff, sea, minY);
        } else {
            BlockState topBlock = GRASS;
            BlockState fillerBlock = DIRT;
            if (isVolcano && topY > sea + 18) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (biomeId.equals("biomesoplenty:volcanic_plains")) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (biomeId.startsWith("terralith:")) {
                String p = biomeId.substring("terralith:".length());
                if (p.equals("gravel_desert") || p.equals("gravel_beach")) {
                    topBlock = GRAVEL;
                    fillerBlock = GRAVEL;
                } else if (p.contains("desert") || p.contains("sands") || p.contains("oasis") || p.equals("sandstone_valley")) {
                    topBlock = SAND;
                    fillerBlock = SANDSTONE;
                } else if (p.contains("mesa") || p.contains("bryce") || p.contains("badlands")) {
                    topBlock = p.startsWith("white") ? SAND : RED_SAND;
                    fillerBlock = TERRACOTTA;
                } else if (p.equals("yellowstone") || p.contains("volcanic") || p.equals("basalt_cliffs")) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (p.contains("glacial") || p.contains("frozen") || p.equals("snowy_shield") || p.equals("ice_marsh")) {
                    topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                    fillerBlock = DIRT;
                } else if (p.contains("cliffs") || p.contains("spires") || p.contains("peaks")) {
                    topBlock = maxDiff >= 2 ? STONE : GRAVEL;
                    fillerBlock = STONE;
                } else if (p.contains("ashen") || p.equals("fractured_savanna")) {
                    topBlock = COARSE_DIRT;
                    fillerBlock = DIRT;
                }
            } else if (biome.is(Biomes.DESERT) || biome.is(Biomes.BEACH) || biomeId.equals("biomesoplenty:dune_beach") || biomeId.equals("biomesoplenty:lush_desert")) {
                topBlock = SAND;
                fillerBlock = SANDSTONE;
            } else if (biome.is(Biomes.SNOWY_BEACH) || biomeId.equals("biomesoplenty:cold_desert")) {
                topBlock = topY > sea + 4 && maxDiff < 2 ? SNOW_BLOCK : SAND;
                fillerBlock = SAND;
            } else if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS)) {
                topBlock = RED_SAND;
                fillerBlock = TERRACOTTA;
            } else if (biome.is(Biomes.STONY_SHORE) || biome.is(Biomes.STONY_PEAKS) || biomeId.equals("biomesoplenty:gravel_beach") || biomeId.equals("biomesoplenty:crag")) {
                topBlock = maxDiff >= 2 || topY > sea + 12 ? STONE : GRAVEL;
                fillerBlock = STONE;
            } else if (biomeId.equals("biomesoplenty:wasteland") || biomeId.equals("biomesoplenty:wasteland_steppe")) {
                topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
                fillerBlock = DIRT;
            } else if (biome.is(Biomes.JAGGED_PEAKS) || biome.is(Biomes.ICE_SPIKES)) {
                topBlock = topY > 110 || maxDiff < 2 ? SNOW_BLOCK : STONE;
                fillerBlock = STONE;
            } else if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_TAIGA) || biomeId.startsWith("biomesoplenty:snowy_") || biomeId.equals("biomesoplenty:wintry_origin_valley")) {
                topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                fillerBlock = DIRT;
            } else if (topY < sea - 1) {
                topBlock = detailNoise > 0.15f ? GRAVEL : SAND;
                fillerBlock = DIRT;
            } else if (topY > sea + 85 + detailNoise * 10.0f && maxDiff <= 2) {
                topBlock = SNOW_BLOCK;
                fillerBlock = STONE;
            } else if (maxDiff >= 3 || (topY > 92 + detailNoise * 7.0f && maxDiff >= 2) || topY > 136 + detailNoise * 10.0f) {
                float strata = noise.noise2(wx * 0.055f, wz * 0.055f + topY * 0.14f);
                if (maxDiff == 2 && topY < 130 && detailNoise < -0.15f) {
                    topBlock = GRAVEL;
                } else if (strata > 0.30f) {
                    topBlock = Blocks.ANDESITE.defaultBlockState();
                } else if (strata < -0.35f) {
                    topBlock = topY > 140 ? DEEPSLATE : Blocks.TUFF.defaultBlockState();
                } else {
                    topBlock = STONE;
                }
                fillerBlock = STONE;
            } else if (!biomeId.startsWith("minecraft:") && !biomeId.startsWith("terralith:") && !biomeId.startsWith("biomesoplenty:")) {
                String path = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
                float baseTemp = biome.value().getBaseTemperature();
                if (biome.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa") || path.contains("canyon")) {
                    topBlock = RED_SAND;
                    fillerBlock = TERRACOTTA;
                } else if (biome.is(BiomeTags.IS_BEACH) || path.contains("desert") || path.contains("dunes")
                        || path.contains("sands") || path.contains("oasis")
                        || (baseTemp >= 1.5f && !biome.is(BiomeTags.IS_SAVANNA) && !biome.is(BiomeTags.IS_JUNGLE))) {
                    topBlock = SAND;
                    fillerBlock = SANDSTONE;
                } else if (path.contains("volcan") || path.contains("basalt") || path.contains("caldera")) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (path.contains("ashen") || path.contains("wasteland")) {
                    topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
                    fillerBlock = DIRT;
                } else if (baseTemp < 0.15f || path.contains("snow") || path.contains("frozen") || path.contains("glacial")
                        || path.contains("ice") || path.contains("tundra") || path.contains("wintry")) {
                    topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                    fillerBlock = DIRT;
                } else if ((biome.is(BiomeTags.IS_MOUNTAIN) || path.contains("crag") || path.contains("cliffs")
                        || path.contains("peaks") || path.contains("spires")) && maxDiff >= 2) {
                    topBlock = STONE;
                    fillerBlock = STONE;
                }
            }

            int depth = 0;
            for (int y = topY; y >= Math.max(minY + 1, topY - 4); y--) {
                int idx = y - minY;
                if (idx < 0 || idx >= height) continue;
                BlockState cur = states[idx];
                if (cur == STONE || cur == DEEPSLATE) {
                    states[idx] = depth == 0 ? topBlock : fillerBlock;
                    depth++;
                }
            }
        }
        return surfaceY;
    }

    private static void paintCanyon(BlockState[] states, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int sea, int minY) {
        boolean cliff = maxDiff >= 2;
        boolean patch = ((wx * 73856093) ^ (wz * 19349663)) % 5 == 0;
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, Math.max(sea - 2, topY - 48)); y--) {
            int idx = y - minY;
            if (idx < 0 || idx >= states.length) continue;
            BlockState cur = states[idx];
            if (!(cur == STONE || cur == DEEPSLATE)) continue;
            BlockState out;
            if (cliff || depth > 4) out = canyonBand(noise, y);
            else if (topY < sea + 1) out = depth == 0 ? SAND : DIRT;
            else if (depth == 0) out = patch ? COARSE_DIRT : GRASS;
            else out = DIRT;
            states[idx] = out;
            depth++;
        }
    }
}
