package novigen.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The glacier caves and the vibrant caverns (NovigenIceCaverns, NovigenVibrantCaverns, NovigenIceSystem): where they lie, that nothing floats in them and that one can walk through. */
class NovigenIceCavernsTest {
    private static NovigenBiomeSource source;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
    }

    @BeforeEach
    void on() {
        novigen.config.NovigenConfig.generateCaves = true;
        novigen.config.NovigenConfig.generateCaveBiomes = true;
        novigen.config.NovigenConfig.generateIceCaverns = true;
        novigen.config.NovigenConfig.generateVibrantCaverns = true;
    }

    private static String id(Holder<Biome> h) {
        return h == null ? "-" : h.unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    /** Every system of some land, with its limits: rock over it, not too deep, about one in four open at the surface, and its hollows in the ice cave biome. */
    @Test
    void systemsKeepTheirLimits() {
        int systems = 0, open = 0, halls = 0, cells = 0, tooLow = 0, roofTooThin = 0, noBiome = 0, biomeChecks = 0, spill = 0;
        for (long seed : new long[] {12345L, -42L, 5807981371709050635L}) {
            source.initForSeed(seed);
            for (int gx = -40; gx < 40; gx++) {
                for (int gz = -40; gz < 40; gz++) {
                    cells++;
                    NovigenIceSystem s = NovigenIceCaverns.systemOf(source, gx, gz);
                    if (s == null) continue;
                    systems++;
                    if (s.open) open++;
                    if (s.hall != null) halls++;
                    // a system must lie in its own cell and the eight around it, where the lookup finds it
                    if (s.minX < (gx - 1) * NovigenIceCaverns.CELL || s.maxX >= (gx + 2) * NovigenIceCaverns.CELL || s.minZ < (gz - 1) * NovigenIceCaverns.CELL
                            || s.maxZ >= (gz + 2) * NovigenIceCaverns.CELL) spill++;
                    if (systems % 6 != 0) continue;
                    for (int x = s.minX; x <= s.maxX; x += 5) {
                        for (int z = s.minZ; z <= s.maxZ; z += 5) {
                            NovigenIceSystem.Column c = s.column(source.getTerrainNoise(), x, z);
                            if (c == null) continue;
                            int ground = source.groundAt(x, z), floor = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
                            for (int y = c.minY; y <= c.maxY(); y++) {
                                if (c.at(y) != NovigenIceSystem.AIR) continue;
                                floor = Math.min(floor, y);
                                top = y;
                            }
                            if (floor > top) continue;
                            if (floor < NovigenIceSystem.LOWEST_FLOOR - 6) tooLow++;
                            if (!c.openShaft && top > ground - NovigenCaveField.ENTRANCE_DEPTH - 2) roofTooThin++;
                            int y = (floor + top) / 2;
                            if (top - floor >= 6 && c.at(y) == NovigenIceSystem.AIR && y < s.shaftGround - 20) {
                                biomeChecks++;
                                if (!id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null)).equals("novigen:ice_caves")) noBiome++;
                            }
                        }
                    }
                }
            }
        }
        System.out.printf("ice cave systems: %d in %d cells, %d open, %d with a hall; too low %d, roof too thin %d, outside the cells around %d, wrong biome %d of %d%n", systems,
                cells, open, halls, tooLow, roofTooThin, spill, noBiome, biomeChecks);
        assertTrue(systems > 60, "systems over 3 seeds: " + systems);
        assertTrue(open * 100 > systems * 15 && open * 100 < systems * 40, "about a quarter opens at the surface: " + open + " of " + systems);
        assertTrue(halls * 2 > systems, "most have a hall: " + halls);
        assertEquals(0, spill, "systems the lookup would cut off");
        assertEquals(0, tooLow, "hollows under the lowest floor");
        assertEquals(0, roofTooThin, "a closed cave reaches the zone the far terrain shows");
        assertTrue(biomeChecks > 200);
        assertTrue(noBiome * 100 <= biomeChecks, "hollows outside the ice cave biome: " + noBiome + " of " + biomeChecks);
    }

    /** Whole systems, block by block: nothing floats, and one can walk from the shaft to the last room. */
    @Test
    void nothingFloatsAndTheWayIsOpen() {
        source.initForSeed(12345L);
        int looked = 0;
        for (int gx = -40; gx < 40 && looked < 16; gx++) {
            for (int gz = -40; gz < 40 && looked < 16; gz++) {
                NovigenIceSystem s = NovigenIceCaverns.systemOf(source, gx, gz);
                if (s == null) continue;
                looked++;
                Voxels v = new Voxels(s);
                assertEquals(0, v.floating(), "loose blocks in the system of cell " + gx + " " + gz);
                assertTrue(v.reachesTheEnd(s), "the way through the system of cell " + gx + " " + gz + " is blocked");
            }
        }
        assertTrue(looked >= 12, "systems looked at: " + looked);
    }

    /** The same limits for the vibrant caverns, which are all closed and keep out of the way of the glacier caves. */
    @Test
    void vibrantCavernsKeepTheirLimits() {
        int vibrantCaverns = 0, cells = 0, columns = 0, roofTooThin = 0, tooLow = 0, spill = 0, touching = 0, biomeChecks = 0, noBiome = 0, stray = 0;
        for (long seed : new long[] {12345L, -42L, 5807981371709050635L}) {
            source.initForSeed(seed);
            for (int gx = -20; gx < 20; gx++) {
                for (int gz = -20; gz < 20; gz++) {
                    cells++;
                    NovigenIceSystem s = NovigenVibrantCaverns.systemOf(source, gx, gz);
                    if (s == null) continue;
                    vibrantCaverns++;
                    assertTrue(!s.open, "a vibrant cavern never opens at the surface");
                    if (s.minX < (gx - 1) * NovigenCaveGrid.CELL || s.maxX >= (gx + 2) * NovigenCaveGrid.CELL || s.minZ < (gz - 1) * NovigenCaveGrid.CELL
                            || s.maxZ >= (gz + 2) * NovigenCaveGrid.CELL) spill++;
                    if (vibrantCaverns % 6 != 0) continue;
                    for (int x = s.minX; x <= s.maxX; x += 5) {
                        for (int z = s.minZ; z <= s.maxZ; z += 5) {
                            NovigenIceSystem.Column c = s.column(source.getTerrainNoise(), x, z);
                            if (c == null) continue;
                            columns++;
                            int ground = source.groundAt(x, z);
                            boolean hollow = false;
                            for (int y = c.minY; y <= c.maxY(); y++) {
                                if (c.bodyAt(y) && c.at(y) == NovigenIceSystem.AIR) stray++;
                                if (c.at(y) != NovigenIceSystem.AIR) continue;
                                hollow = true;
                                if (y < NovigenIceSystem.LOWEST_FLOOR - 6) tooLow++;
                                if (y > ground - NovigenCaveField.ENTRANCE_DEPTH - 2) roofTooThin++;
                                if (y % 5 == 0 && c.at(y - 3) == NovigenIceSystem.AIR && c.at(y + 3) == NovigenIceSystem.AIR) {
                                    biomeChecks++;
                                    if (!id(source.getNoiseBiome(x >> 2, y >> 2, z >> 2, null)).equals("novigen:vibrant_caverns")) noBiome++;
                                }
                            }
                            if (hollow && NovigenIceCaverns.columnAt(source, x, z) != null) touching++;
                        }
                    }
                }
            }
        }
        System.out.printf("vibrant caverns: %d in %d cells, %d columns; too low %d, roof too thin %d, outside the cells around %d, touching glacier caves %d, wrong biome %d of %d%n",
                vibrantCaverns, cells, columns, tooLow, roofTooThin, spill, touching, noBiome, biomeChecks);
        assertTrue(vibrantCaverns > 60, "vibrant caverns over 3 seeds: " + vibrantCaverns);
        assertEquals(0, spill, "vibrant caverns the lookup would cut off");
        assertEquals(0, tooLow, "hollows under the lowest floor");
        assertEquals(0, roofTooThin, "a vibrant cavern reaches the zone the far terrain shows");
        assertEquals(0, stray, "air marked as part of a body");
        assertTrue(touching * 200 <= columns, "vibrant caverns in the same place as glacier caves: " + touching + " of " + columns);
        assertTrue(biomeChecks > 200);
        assertTrue(noBiome * 50 <= biomeChecks, "hollows outside the vibrant cavern biome (the deep dark may take some): " + noBiome + " of " + biomeChecks);
    }

    /** All cells of one system. */
    private static final class Voxels {
        final int x0, y0, z0, nx, ny, nz;
        final byte[] cells;

        Voxels(NovigenIceSystem s) {
            this.x0 = s.minX;
            this.y0 = s.minY - 6;
            this.z0 = s.minZ;
            this.nx = s.maxX - s.minX + 1;
            this.ny = s.maxY - this.y0 + 1;
            this.nz = s.maxZ - s.minZ + 1;
            this.cells = new byte[this.nx * this.ny * this.nz];
            for (int x = 0; x < this.nx; x++) {
                for (int z = 0; z < this.nz; z++) {
                    NovigenIceSystem.Column c = s.column(source.getTerrainNoise(), x + this.x0, z + this.z0);
                    if (c == null) continue;
                    for (int y = 0; y < this.ny; y++) this.cells[at(x, y, z)] = c.at(y + this.y0);
                }
            }
        }

        int at(int x, int y, int z) {
            return (x * this.nz + z) * this.ny + y;
        }

        boolean air(int i) {
            return this.cells[i] == NovigenIceSystem.AIR;
        }

        /** Blocks that no chain of blocks joins to the edge of the box. */
        int floating() {
            boolean[] held = new boolean[this.cells.length];
            java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
            for (int x = 0; x < this.nx; x++) {
                for (int z = 0; z < this.nz; z++) {
                    for (int y = 0; y < this.ny; y++) {
                        boolean edge = x == 0 || z == 0 || y == 0 || x == this.nx - 1 || z == this.nz - 1 || y == this.ny - 1;
                        if (edge && !air(at(x, y, z))) {
                            held[at(x, y, z)] = true;
                            open.add(new int[] {x, y, z});
                        }
                    }
                }
            }
            while (!open.isEmpty()) {
                int[] p = open.poll();
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                    int x = p[0] + d.getStepX(), y = p[1] + d.getStepY(), z = p[2] + d.getStepZ();
                    if (x < 0 || y < 0 || z < 0 || x >= this.nx || y >= this.ny || z >= this.nz || held[at(x, y, z)] || air(at(x, y, z))) continue;
                    held[at(x, y, z)] = true;
                    open.add(new int[] {x, y, z});
                }
            }
            int loose = 0;
            for (int i = 0; i < held.length; i++) {
                if (!held[i] && !air(i)) loose++;
            }
            return loose;
        }

        /** Walks from the foot of the shaft with steps one block up and falls of three; no jumps over gaps. */
        boolean reachesTheEnd(NovigenIceSystem s) {
            int last = s.px.length - 1, x = Math.round(s.px[0]) - this.x0, z = Math.round(s.pz[0]) - this.z0, y = Math.round(s.floor[0]) - this.y0 + 3;
            while (y > 0 && air(at(x, y - 1, z))) y--;
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
            open.add(new int[] {x, y, z});
            while (!open.isEmpty()) {
                int[] p = open.poll();
                if (Math.hypot(p[0] + this.x0 - s.px[last], p[2] + this.z0 - s.pz[last]) < 6) return true;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    int ax = p[0] + d.getStepX(), az = p[2] + d.getStepZ();
                    if (ax < 0 || az < 0 || ax >= this.nx || az >= this.nz) continue;
                    for (int ay = Math.min(p[1] + 1, this.ny - 2); ay >= Math.max(1, p[1] - 3); ay--) {
                        if (!air(at(ax, ay, az)) || !air(at(ax, ay + 1, az)) || air(at(ax, ay - 1, az))) continue;
                        if (seen.add(at(ax, ay, az))) open.add(new int[] {ax, ay, az});
                    }
                }
            }
            return false;
        }
    }

    @Test
    void noLushCavesUnderColdLand() {
        long cold = 0, lush = 0;
        for (long seed : new long[] {12345L, -42L}) {
            source.initForSeed(seed);
            for (int x = -12000; x < 12000; x += 211) {
                for (int z = -12000; z < 12000; z += 223) {
                    int land = source.landKind(source.getBiomeAtBlock(x, z));
                    if (land != NovigenBiomeSource.LAND_SNOWY) continue;
                    for (int y = -40; y <= 40; y += 8) {
                        String b = id(source.caveBiomeAt(x, y, z));
                        cold++;
                        if (b.equals("minecraft:lush_caves")) lush++;
                    }
                }
            }
        }
        System.out.println("cold cave samples " + cold + ", lush " + lush);
        assertTrue(cold > 300);
        assertEquals(0, lush, "lush caves under snowy land");
    }
}
