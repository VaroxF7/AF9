package com.ashfall.terrain.worldgen;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.config.TerraConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sulfur caves (TerraSulfurCaverns, TerraSulfurSystem): where they lie, that the big caverns hold their water and that one can walk through them. */
class TerraSulfurCavernsTest {
    private static final long[] SEEDS = {12345L, -42L, 5807981371709050635L};
    private static TerraBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new TerraBiomeSource(ColumnParityTest.moddedBiomes(), true);
    }

    @BeforeEach
    void on() {
        TerraConfig.generateCaves = true;
        TerraConfig.generateCaveBiomes = true;
        TerraConfig.generateIceCaverns = true;
        TerraConfig.generateVibrantCaverns = true;
        TerraConfig.generateSulfurCaves = true;
        TerraConfig.rockCavePools = true;
    }

    private static String biome(int x, int y, int z) {
        Holder<Biome> h = source.getNoiseBiome(x >> 2, y >> 2, z >> 2);
        return h.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
    }

    @Test
    void sulfurCavesTakeAModestShareAndStayInTheirHeights() {
        int all = 0, sulfur = 0, lush = 0, outside = 0, icy = 0;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int x = -12000; x < 12000; x += 617) {
                for (int z = -12000; z < 12000; z += 613) {
                    int surf = source.groundAt(x, z);
                    for (int y = -88; y <= 50; y += 6) {
                        if (y > surf - 24) break;
                        String b = biome(x, y, z);
                        boolean here = b.equals("ashfall_terrain:sulfur_caves");
                        if (y >= -8 && y <= 34) {
                            all++;
                            if (here) sulfur++;
                            if (b.equals("minecraft:lush_caves")) lush++;
                        }
                        if (here && (y < TerraSulfurSystem.LOWEST_FLOOR - 16 || y > TerraBiomeSource.SULFUR_TOP + 8)) outside++;
                        int bx = x >> 2 << 2, bz = z >> 2 << 2; // the biome is that of this corner, and the edge of the cold may run between the two
                        if (here && source.iceColdness(bx, bz) > 0.5f && !TerraSulfurCaverns.contains(source, x, y, z)) icy++;
                    }
                }
            }
        }
        double share = 100.0 * sulfur / all;
        System.out.printf("sulfur caves: %.1f %% of the rock from y=-8 to y=34 (lush caves %.1f %%), outside their heights %d, under icy land %d%n", share, 100.0 * lush / all, outside, icy);
        assertTrue(share > 3 && share < 10, "share of the sulfur caves: " + share);
        assertEquals(0, outside, "sulfur caves outside their heights");
        assertEquals(0, icy, "sulfur caves under icy land");
    }

    /** Every cavern of some land: rock over it, inside the cells the lookup asks, nothing in the way of the green halls, and its hollows in the biome. */
    @Test
    void cavernsKeepTheirLimits() {
        int cells = 0, caverns = 0, columns = 0, thin = 0, low = 0, high = 0, spill = 0, vibrant = 0, checks = 0, noBiome = 0;
        for (long seed : SEEDS) {
            source.initForSeed(seed);
            for (int gx = -12; gx < 12; gx++) {
                for (int gz = -12; gz < 12; gz++) {
                    cells++;
                    TerraSulfurCaverns.Site site = TerraSulfurCaverns.siteOf(source, gx, gz);
                    TerraSulfurSystem s = site.cavern();
                    if (s == null) continue;
                    caverns++;
                    int r = TerraSulfurSystem.REACH, cell = TerraSulfurCaverns.CELL;
                    if (s.cx - r < (gx - 1) * cell || s.cx + r >= (gx + 2) * cell || s.cz - r < (gz - 1) * cell || s.cz + r >= (gz + 2) * cell) spill++;
                    if (caverns % 3 != 0) continue;
                    for (int x = s.cx - r; x <= s.cx + r; x += 3) {
                        for (int z = s.cz - r; z <= s.cz + r; z += 3) {
                            TerraSulfurSystem.Column c = s.column(x, z);
                            if (c == null || !c.open()) continue;
                            columns++;
                            if (c.roof - 1 > source.groundAt(x, z) - TerraCaveField.ENTRANCE_DEPTH - 1) thin++;
                            if (c.roof > TerraSulfurSystem.HIGHEST_ROOF + 1) high++;
                            if (c.floor - 1 - c.water < TerraSulfurSystem.LOWEST_FLOOR) low++;
                            if (TerraVibrantCaverns.near(source, x, z)) vibrant++;
                            for (int y = c.floor; y < c.roof; y += 3) {
                                checks++;
                                if (!biome(x, y, z).equals("ashfall_terrain:sulfur_caves")) noBiome++;
                            }
                        }
                    }
                }
            }
        }
        System.out.printf("sulfur caverns: %d in %d cells (one in %d x %d blocks), %d columns; roof too thin %d, too high %d, too low %d, outside the cells around %d,"
                + " in a vibrant cavern %d, wrong biome %d of %d%n", caverns, cells, Math.round(Math.sqrt((double) cells / caverns) * TerraSulfurCaverns.CELL),
                Math.round(Math.sqrt((double) cells / caverns) * TerraSulfurCaverns.CELL), columns, thin, high, low, spill, vibrant, noBiome, checks);
        assertTrue(caverns * 14 > cells && caverns * 3 < cells, "caverns: " + caverns + " in " + cells + " cells");
        assertEquals(0, spill, "caverns the lookup would cut off");
        assertEquals(0, thin, "a cavern reaches the zone the far terrain shows");
        assertEquals(0, high + low, "caverns outside their heights");
        assertEquals(0, vibrant, "sulfur caverns inside vibrant caverns");
        assertTrue(noBiome * 50 <= checks, "hollows outside the biome: " + noBiome + " of " + checks);
    }

    /** Whole caverns: every block of water has rock or water on its four sides and below, the pillars and roofs hang together, and one can walk from room to room and out. */
    @Test
    void poolsAreHeldAndTheRoomsConnect() {
        int looked = 0, water = 0, vents = 0, geysers = 0, passages = 0, all = 0, reached = 0;
        source.initForSeed(12345L);
        for (int gx = -18; gx < 18 && looked < 14; gx++) {
            for (int gz = -18; gz < 18 && looked < 14; gz++) {
                TerraSulfurSystem s = TerraSulfurCaverns.siteOf(source, gx, gz).cavern();
                if (s == null) continue;
                looked++;
                int r = TerraSulfurSystem.REACH, open = 0, walked = 0;
                for (int x = s.cx - r + 1; x < s.cx + r; x++) {
                    for (int z = s.cz - r + 1; z < s.cz + r; z++) {
                        TerraSulfurSystem.Column c = s.column(x, z);
                        if (c == null || !c.open()) continue;
                        if (c.hollow(c.floor) && c.hollow(c.floor + 1)) open++;
                        if (c.kind == TerraSulfurSystem.HOT_VENT) geysers++;
                        if (c.kind == TerraSulfurSystem.VENT) vents++;
                        for (int y = c.floor - 1; y >= c.floor - c.water; y--) {
                            water++;
                            for (Direction d : Direction.Plane.HORIZONTAL) {
                                TerraSulfurSystem.Column n = s.column(x + d.getStepX(), z + d.getStepZ());
                                assertTrue(n != null && y >= n.bed && (n.open() ? y < n.floor : y < n.solid), "water at " + x + " " + y + " " + z + " runs out to the " + d);
                            }
                        }
                        assertTrue(c.hollow(c.floor) || c.low >= c.floor, "a hollow starts on its floor");
                    }
                }
                Set<Long> seen = new HashSet<>();
                ArrayDeque<int[]> way = new ArrayDeque<>();
                way.add(new int[] {s.cx, s.cz});
                seen.add(BlockPos.asLong(s.cx, 0, s.cz));
                boolean out = false;
                while (!way.isEmpty()) {
                    int[] p = way.poll();
                    walked++;
                    TerraSulfurSystem.Column c = s.column(p[0], p[1]);
                    if (c.kind == TerraSulfurSystem.PASSAGE && Math.hypot(p[0] - s.cx, p[1] - s.cz) > 50) out = true;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        int x = p[0] + d.getStepX(), z = p[1] + d.getStepZ();
                        TerraSulfurSystem.Column n = s.column(x, z);
                        if (n == null || !n.open() || !n.hollow(n.floor) || !n.hollow(n.floor + 1) || n.floor > c.floor + 1) continue; // a step up is one block
                        if (seen.add(BlockPos.asLong(x, 0, z))) way.add(new int[] {x, z});
                    }
                }
                if (out) passages++;
                all += open;
                reached += walked;
                assertTrue(walked * 10 > open * 6, "most of the cavern of cell " + gx + " " + gz + " can be walked: " + walked + " of " + open);
            }
        }
        System.out.printf("sulfur caverns looked at: %d, water %d, vents %d, geysers %d, with a passage one can take %d, %d %% of the floors can be walked%n", looked, water, vents, geysers, passages, 100 * reached / all);
        assertTrue(reached * 100L > all * 78L, "floors one can walk: " + reached + " of " + all);
        assertTrue(looked >= 12 && water > 3000 && vents >= looked, "caverns " + looked + ", water " + water + ", vents " + vents);
        assertTrue(geysers >= looked, "every great basin has a geyser: " + geysers);
        assertTrue(passages >= looked - 2, "caverns with a passage one can take: " + passages + " of " + looked);
    }

    // ------------------------------------------------------------------ carving and decoration

    private static final int MIN_Y = -96;

    private static WorldGenLevel level(Map<Long, TerraColumns.ArrayColumn> world) {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getBlockState", "m_8055_" -> {
                BlockPos p = (BlockPos) args[0];
                yield world.get(BlockPos.asLong(p.getX(), 0, p.getZ())).get(p.getY());
            }
            case "setBlock", "m_7731_" -> {
                BlockPos p = (BlockPos) args[0];
                world.get(BlockPos.asLong(p.getX(), 0, p.getZ())).set(p.getY(), (BlockState) args[1]);
                yield true;
            }
            case "hashCode" -> System.identityHashCode(proxy);
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    /** Carved into rock that is full of holes already, and filled chunk by chunk in two orders: the pools stay where they are and both orders give the same blocks. */
    @Test
    void theOrderOfTheChunksDoesNotMatter() {
        source.initForSeed(12345L);
        TerraSulfurSystem s = null;
        for (int gx = 0; gx < 18 && s == null; gx++) for (int gz = 0; gz < 18 && s == null; gz++) s = TerraSulfurCaverns.siteOf(source, gx, gz).cavern();
        int cx = s.cx >> 4, cz = s.cz >> 4, r = 2;
        Map<Long, BlockState[]> first = null;
        for (int order = 0; order < 2; order++) {
            Map<Long, TerraColumns.ArrayColumn> world = new HashMap<>();
            Map<Long, BlockState[]> arrays = new HashMap<>();
            for (int x = (cx - r - 1) * 16; x < (cx + r + 2) * 16; x++) {
                for (int z = (cz - r - 1) * 16; z < (cz + r + 2) * 16; z++) {
                    BlockState[] states = new BlockState[160];
                    for (int i = 0; i < states.length; i++) states[i] = Math.floorMod(x + z + i * 3, 11) < 4 ? Blocks.CAVE_AIR.defaultBlockState() : Blocks.STONE.defaultBlockState();
                    TerraColumns.ArrayColumn col = new TerraColumns.ArrayColumn(states, MIN_Y);
                    TerraSulfurCaverns.carve(col, source, x, z, MIN_Y, 200);
                    world.put(BlockPos.asLong(x, 0, z), col);
                    arrays.put(BlockPos.asLong(x, 0, z), states);
                }
            }
            WorldGenLevel level = level(world);
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) TerraSulfurCaverns.skin(level, new ChunkPos(cx + (order == 0 ? i : -i), cz + (order == 0 ? j : -j)), source);
            int water = 0, vents = 0;
            for (int x = (cx - r) * 16; x < (cx + r + 1) * 16; x++) {
                for (int z = (cz - r) * 16; z < (cz + r + 1) * 16; z++) {
                    for (int y = -60; y < 60; y++) {
                        BlockState b = world.get(BlockPos.asLong(x, 0, z)).get(y);
                        if (b.is(TerraSulfurCaverns.potent().getBlock())) vents++;
                        if (!b.is(Blocks.WATER)) continue;
                        water++;
                        for (Direction d : Direction.values()) {
                            if (d == Direction.UP) continue;
                            BlockState n = world.get(BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ())).get(y + d.getStepY());
                            assertTrue(!n.isAir(), "water at " + x + " " + y + " " + z + " runs out to the " + d);
                        }
                    }
                }
            }
            assertTrue(water > 300 && vents > 1, "water " + water + ", vents " + vents);
            if (first == null) first = arrays;
            else for (Map.Entry<Long, BlockState[]> e : first.entrySet()) assertTrue(java.util.Arrays.equals(e.getValue(), arrays.get(e.getKey())), "the chunk order shows in a column");
        }
    }

    /** Two thirds of the rock or less is sulfur and cinnabar, in beds that are thick and not mixed block by block. */
    @Test
    void bedsAreThickAndLeaveNaturalRock() {
        source.initForSeed(777L);
        int blocks = 0, sulfur = 0, cinnabar = 0, changes = 0;
        for (int x = 0; x < 900; x += 9) {
            for (int z = 0; z < 900; z += 9) {
                BlockState below = null;
                for (int y = -20; y < 40; y++) {
                    BlockState b = TerraSulfurCaverns.bed(source.getTerrainNoise(), x, y, z);
                    blocks++;
                    if (b == TerraSulfurCaverns.sulfur()) sulfur++;
                    else if (b != null) cinnabar++;
                    if (y > -20 && b != below) changes++;
                    below = b;
                }
            }
        }
        double thick = (double) blocks / changes;
        System.out.printf("sulfur %.0f %%, cinnabar %.0f %%, %.1f blocks from one bed to the next%n", 100.0 * sulfur / blocks, 100.0 * cinnabar / blocks, thick);
        assertTrue(sulfur * 100L > blocks * 30L && sulfur * 100L < blocks * 45L && cinnabar * 100L > blocks * 18L && cinnabar * 100L < blocks * 34L, "sulfur " + sulfur + ", cinnabar " + cinnabar);
        assertTrue(thick > 4, "thickness of the beds: " + thick);
    }
}
