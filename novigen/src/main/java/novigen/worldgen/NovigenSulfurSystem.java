package novigen.worldgen;

import net.minecraft.util.Mth;
import novigen.util.NoiseGenerator;

/**
 * One big sulfur cavern: two or three joined rooms whose floor falls in terraces of rimstone pools to a basin with a geyser, a few pillars from floor to roof, and passages that
 * lead away until they meet other caves. Modelled on the hot spring terraces of Dallol and Pamukkale and on sulfur caves such as Cueva de Villa Luz.
 *
 * <p>The whole cavern is drawn once into a map of its columns ({@link #layOut}): floor, roof and water of each. A room is what lies between one floor and one roof height, so
 * nothing in it can float, and a column holds water only when its four neighbours belong to the same pool, so every pool has a rim. All of it is a pure function of the seed and
 * the place, so neighbouring chunks agree. Where the caverns lie is decided by {@link NovigenSulfurCaverns}.
 */
final class NovigenSulfurSystem {
    /** What the layout asks about the land. */
    interface Land {
        int ground(int x, int z);

        /** 0..1: how hot the rock under a column is, see {@link NovigenBiomeSource#sulfurHeat} */
        float heat(int x, int z);
    }

    /** the highest roof: the rivers under the mountains lie above it */
    static final int HIGHEST_ROOF = 44;
    static final int LOWEST_FLOOR = -38;
    /** no part of a cavern reaches further from its middle, so it stays inside the nine cells around a column */
    static final int REACH = 104;
    /** solid blocks that are put back under the floor where another cave ran there */
    static final int BED = 6;
    /** depth of the great basin */
    static final int BASIN_DEPTH = 3;
    private static final int SIZE = 2 * REACH + 1;
    /** size of the cells that hold one pool each */
    private static final float POOL = 8f;
    private static final int NO_POOL = 0, GREAT_BASIN = -1;

    /** a room: middle, radii, direction and height; the floor of a side room lies higher */
    private record Room(float x, float z, float rx, float rz, float cos, float sin, float height) {
        /** 0 in the middle, 1 at the wall */
        float at(float wx, float wz) {
            float dx = wx - x, dz = wz - z, a = (dx * cos + dz * sin) / rx, b = (dz * cos - dx * sin) / rz;
            return (float) Math.sqrt(a * a + b * b);
        }
    }

    private record Pillar(float x, float z, float radius) {}

    final long hash;
    /** the middle of the great basin, and the height of its water */
    final int cx, cz, base;
    /** highest roof and lowest hollow block */
    final int top, bottom;
    private final Room[] rooms;
    private final Pillar[] pillars;
    /** per column: the lowest open block and the first block of the roof (floor >= roof: solid), the depth of its water and what it is */
    private final byte[] floor = new byte[SIZE * SIZE], roof = new byte[SIZE * SIZE], water = new byte[SIZE * SIZE], kind = new byte[SIZE * SIZE];
    /** {@link #kind}: the top of a pool's rim, a vent under the water, a vent over magma */
    static final byte PLAIN = 0, RIM = 1, VENT = 2, HOT_VENT = 3, PASSAGE = 4;
    /** the columns that hold something: offsets from the middle */
    private int minDx = REACH, maxDx = -REACH, minDz = REACH, maxDz = -REACH;

    private NovigenSulfurSystem(long hash, int cx, int cz, int base, Room[] rooms, Pillar[] pillars) {
        this.hash = hash;
        this.cx = cx;
        this.cz = cz;
        this.base = base;
        this.rooms = rooms;
        this.pillars = pillars;
        int top = base;
        for (Room r : rooms) top = Math.max(top, Math.round(base + r.height + 3));
        this.top = top;
        this.bottom = base - BASIN_DEPTH - BED;
    }

    private static float unit(long hash, int salt) {
        return NovigenIceSystem.unit(hash, salt);
    }

    /** Lays a cavern out around a point, or returns null when the rock under the land is not hot enough or the land too low. */
    static NovigenSulfurSystem layOut(Land land, NoiseGenerator noise, long hash, int cx, int cz) {
        if (land.heat(cx, cz) < 0.5f) return null;
        float heading = unit(hash, 1) * 6.2831855f;
        float radius = 21f + 6f * unit(hash, 2), height = 19f + 7f * unit(hash, 3);
        int more = unit(hash, 4) < 0.55f ? 2 : 1;
        Room[] rooms = new Room[1 + more];
        rooms[0] = new Room(cx, cz, radius * 1.1f, radius * 0.92f, (float) Math.cos(heading), (float) Math.sin(heading), height);
        for (int i = 1; i <= more; i++) {
            float a = heading + (i == 1 ? 0f : 2.2f + 1.6f * unit(hash, 5)), r = 15f + 5f * unit(hash, 6 + i), far = (radius + r) * 0.78f;
            rooms[i] = new Room(cx + (float) Math.cos(a) * far, cz + (float) Math.sin(a) * far, r * 1.1f, r * 0.95f, (float) Math.cos(a), (float) Math.sin(a), 15f + 6f * unit(hash, 9 + i));
        }
        int lowest = Integer.MAX_VALUE;
        for (Room r : rooms) {
            for (int i = 0; i < 9; i++) { // the middle and eight points round the wall
                float a = i * 0.7853982f, far = i == 0 ? 0f : r.rx + 3f;
                lowest = Math.min(lowest, land.ground(Math.round(r.x + (float) Math.cos(a) * far), Math.round(r.z + (float) Math.sin(a) * far)));
            }
        }
        int highest = Math.min(HIGHEST_ROOF, lowest - NovigenIceSystem.ROOF_MARGIN) - Math.round(height) - 4;
        int room = highest - LOWEST_FLOOR - BASIN_DEPTH - BED;
        if (room < 0) return null;
        int base = highest - Math.round(Math.min(room, 34) * unit(hash, 12)); // as high as the land lets it, or up to 34 blocks deeper
        // pillars in the outer part of the rooms, away from the basin
        Pillar[] pillars = new Pillar[2 + more];
        for (int i = 0; i < pillars.length; i++) {
            Room r = rooms[Math.min(i, more)];
            float a = 6.2831855f * unit(hash, 20 + i), far = r.rx * (i == 0 || i > more ? 0.62f : 0.35f);
            pillars[i] = new Pillar(r.x + (float) Math.cos(a) * far, r.z + (float) Math.sin(a) * far, 1.5f + 1.3f * unit(hash, 30 + i));
        }
        NovigenSulfurSystem s = new NovigenSulfurSystem(hash, cx, cz, base, rooms, pillars);
        s.draw(land, noise);
        return s;
    }

    // ------------------------------------------------------------------ the map

    private static int at(int dx, int dz) {
        return (dx + REACH) * SIZE + dz + REACH;
    }

    private void draw(Land land, NoiseGenerator noise) {
        java.util.Arrays.fill(this.floor, (byte) 1); // roof 0: solid
        int[] pool = new int[SIZE * SIZE];
        // the way in and out: a dry ramp up one side of the basin
        float ramp = 6.2831855f * unit(this.hash, 13), rampCos = (float) Math.cos(ramp), rampSin = (float) Math.sin(ramp);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int x = this.cx + dx, z = this.cz + dz, i = at(dx, dz);
                float uneven = noise.noise2(x / 13f + 900f, z / 13f - 900f) * 0.16f + noise.noise2(x / 5f - 300f, z / 5f + 300f) * 0.05f;
                float high = 0f;
                for (Room r : this.rooms) {
                    float d = r.at(x, z) + uneven;
                    if (d >= 1f) continue;
                    float d2 = d * d;
                    high = Math.max(high, r.height * (float) Math.sqrt(1f - d2 * d2)); // steep walls, a flat vault
                }
                if (high <= 0f) continue;
                float far = (float) Math.sqrt(dx * dx + dz * dz);
                float rise = rise(noise, x, z, far);
                int ground = Math.round(rise);
                float along = dx * rampCos + dz * rampSin, across = Math.abs(dz * rampCos - dx * rampSin);
                boolean dry = along > 0f && across < 2.6f + 0.05f * along;
                float shaft = 1e9f;
                for (Pillar p : this.pillars) shaft = Math.min(shaft, dist(p.x - x, p.z - z) - p.radius);
                if (far < 8.5f + noise.noise2(x / 6f, z / 6f) * 1.6f) {
                    if (shaft > 4f) pool[i] = GREAT_BASIN;
                    ground = 0;
                } else if (!dry && shaft > 4f) {
                    long cell = cellOf(x, z);
                    int px = middleX(cell), pz = middleZ(cell);
                    ground = Math.max(1, Math.round(rise(noise, px, pz, dist(px - this.cx, pz - this.cz))));
                    if (unit(cell, 3) < 0.72f) pool[i] = (int) cell | 1; // the others are dry terraces
                }
                float drip = noise.noise2(x / 7f + 40f, z / 7f - 40f) * 1.6f + noise.noise2(x / 3f, z / 3f) * 0.8f;
                int roof = Math.round(this.base + high + drip);
                if (roof - (this.base + ground + 1) < 3) {
                    pool[i] = NO_POOL; // too low to stand in: the wall begins here
                    continue;
                }
                set(dx, dz, this.base + ground + 1, roof);
            }
        }
        for (int dx = -REACH + 3; dx <= REACH - 3; dx++) {
            for (int dz = -REACH + 3; dz <= REACH - 3; dz++) {
                int i = at(dx, dz);
                if (this.floor[i] >= this.roof[i] || pool[i] == NO_POOL) continue;
                int rings = 0;
                while (rings < BASIN_DEPTH && ring(pool, dx, dz, rings + 1)) rings++;
                if (rings == 0) {
                    this.kind[i] = RIM;
                    continue;
                }
                this.water[i] = (byte) rings;
                if (pool[i] == GREAT_BASIN) {
                    if (dx == 0 && dz == 0) this.kind[i] = HOT_VENT;
                    continue;
                }
                long cell = cellOf(this.cx + dx, this.cz + dz);
                if (middleX(cell) == this.cx + dx && middleZ(cell) == this.cz + dz) {
                    float what = unit(cell, 4);
                    if (what < 0.5f) this.kind[i] = what < 0.12f ? HOT_VENT : VENT;
                }
            }
        }
        passages(land, noise);
    }

    /** the height of the ground above the water of the basin, before it is cut into terraces */
    private static float rise(NoiseGenerator noise, float x, float z, float far) {
        return Math.min(10f, Math.max(0f, far - 7f) * 0.26f) * (1f + 0.35f * noise.noise2(x / 24f + 70f, z / 24f + 70f)) + 0.6f;
    }

    /** True when the columns {@code n} blocks away on the four sides belong to the same pool and stand open. */
    private boolean ring(int[] pool, int dx, int dz, int n) {
        int own = pool[at(dx, dz)];
        for (int side = 0; side < 4; side++) {
            int i = at(dx + (side == 0 ? n : side == 1 ? -n : 0), dz + (side == 2 ? n : side == 3 ? -n : 0));
            if (pool[i] != own || this.floor[i] >= this.roof[i]) return false;
        }
        return true;
    }

    /** the pool cell of a column: the nearest of the points that lie scattered on a grid */
    private long cellOf(int x, int z) {
        int gx = Mth.floor(x / POOL), gz = Mth.floor(z / POOL);
        long best = 0;
        float near = 1e9f;
        for (int i = gx - 1; i <= gx + 1; i++) {
            for (int j = gz - 1; j <= gz + 1; j++) {
                long cell = cell(i, j);
                float d = dist(middleX(cell) - x, middleZ(cell) - z);
                if (d < near) {
                    near = d;
                    best = cell;
                }
            }
        }
        return best;
    }

    /** a cell keeps its grid place in the upper half and its own hash in the lower */
    private long cell(int gx, int gz) {
        return (long) (gx & 0xFFFF) << 48 | (long) (gz & 0xFFFF) << 32 | NovigenIceSystem.hash(this.hash, gx, gz, 31) & 0xFFFFFFFFL;
    }

    /** the grid place is kept to 16 bits; the cavern is far smaller, so its middle tells which of the possible places is meant */
    private static int place(int bits, int middle) {
        int g = Mth.floor(middle / POOL);
        return g + (short) (bits - g);
    }

    private int middleX(long cell) {
        return Math.round((place((int) (cell >>> 48) & 0xFFFF, this.cx) + 0.2f + 0.6f * unit(cell, 1)) * POOL);
    }

    private int middleZ(long cell) {
        return Math.round((place((int) (cell >>> 32) & 0xFFFF, this.cz) + 0.2f + 0.6f * unit(cell, 2)) * POOL);
    }

    private static float dist(float dx, float dz) {
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private void set(int dx, int dz, int floor, int roof) {
        int i = at(dx, dz);
        this.floor[i] = (byte) floor;
        this.roof[i] = (byte) roof;
        this.minDx = Math.min(this.minDx, dx);
        this.maxDx = Math.max(this.maxDx, dx);
        this.minDz = Math.min(this.minDz, dz);
        this.maxDz = Math.max(this.maxDz, dz);
    }

    /** Passages that wind out of the rooms, three to four blocks wide and about as high, until they are some 45 blocks away from the wall. */
    private void passages(Land land, NoiseGenerator noise) {
        int count = 3 + (unit(this.hash, 14) < 0.5f ? 1 : 0);
        for (int n = 0; n < count; n++) {
            float way = 6.2831855f * (n + 0.7f * unit(this.hash, 50 + n)) / count, x = this.cx, z = this.cz;
            float slope = (unit(this.hash, 60 + n) - 0.6f) * 0.5f, y = 0f;
            int outside = 0;
            for (int step = 0; step < 100 && outside < 45; step++) {
                x += Math.cos(way);
                z += Math.sin(way);
                int dx = Math.round(x) - this.cx, dz = Math.round(z) - this.cz;
                if (Math.max(Math.abs(dx), Math.abs(dz)) > REACH - 6) break;
                int i = at(dx, dz);
                boolean room = this.floor[i] < this.roof[i] && this.kind[i] != PASSAGE;
                if (room && outside < 6) {
                    y = this.floor[i]; // still inside: the passage starts on the floor of the last column of the room
                    outside = 0;
                    continue;
                }
                outside++;
                way += noise.noise2(step / 11f + n * 50f, this.hash % 1000 / 7f) * 0.13f;
                y += slope;
                if (y > HIGHEST_ROOF - 6 || y < LOWEST_FLOOR || outside % 3 == 1 && land.ground(this.cx + dx, this.cz + dz) - NovigenIceSystem.ROOF_MARGIN < y + 9) break;
                float wide = 2.6f - 0.7f * outside / 45f + 0.4f * noise.noise2(step / 6f, n * 9f);
                for (int ox = -3; ox <= 3; ox++) {
                    for (int oz = -3; oz <= 3; oz++) {
                        float d = dist(dx + ox + this.cx - x, dz + oz + this.cz - z) / wide;
                        if (d >= 1f) continue;
                        int j = at(dx + ox, dz + oz), low = Math.round(y), high = low + Math.round(4.2f * (float) Math.sqrt(1f - d * d) + 0.4f);
                        if (this.floor[j] >= this.roof[j]) {
                            if (besideWater(dx + ox, dz + oz, low)) continue;
                            set(dx + ox, dz + oz, low, high);
                            this.kind[j] = PASSAGE;
                        } else if (this.kind[j] == PASSAGE) { // where it bends over itself: one hollow
                            this.floor[j] = (byte) Math.min(this.floor[j], low);
                            this.roof[j] = (byte) Math.max(this.roof[j], high);
                        }
                    }
                }
            }
        }
    }

    /** True when a hollow from {@code low} up would let the water of a pool beside it out. */
    private boolean besideWater(int dx, int dz, int low) {
        for (int side = 0; side < 4; side++) {
            int i = at(dx + (side == 0 ? 1 : side == 1 ? -1 : 0), dz + (side == 2 ? 1 : side == 3 ? -1 : 0));
            if (this.water[i] > 0 && low < this.floor[i]) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ questions

    /** False for columns that this cavern has nothing to do with. */
    boolean covers(int x, int z) {
        int dx = x - this.cx, dz = z - this.cz;
        return dx >= this.minDx - 1 && dx <= this.maxDx + 1 && dz >= this.minDz - 1 && dz <= this.maxDz + 1;
    }

    /** True in and close around the hollows, for the biome. */
    boolean contains(int x, int y, int z) {
        if (y < this.bottom || y > this.top + 6) return false;
        int dx = x - this.cx, dz = z - this.cz;
        if (Math.max(Math.abs(dx), Math.abs(dz)) > REACH - 5) return false;
        for (int side = 0; side < 5; side++) {
            int i = at(dx + (side == 1 ? 5 : side == 2 ? -5 : 0), dz + (side == 3 ? 5 : side == 4 ? -5 : 0));
            if (this.floor[i] < this.roof[i] && y >= this.floor[i] - BED && y <= this.roof[i] + 6) return true;
        }
        return false;
    }

    /** What the cavern makes of one column. */
    final class Column {
        /** lowest open block and first block of the roof; {@code floor >= roof} when the column is solid */
        final int floor, roof;
        /** blocks of water under {@link #floor} */
        final int water;
        final byte kind;
        /** solid rock has to lie from {@link #bed} up to under the floor (or up to the highest pool beside a wall) */
        final int bed, solid;
        /** a pillar runs through it: rock up to {@code low} and from {@code high} on */
        final int low, high;

        private Column(int dx, int dz) {
            int i = at(dx, dz);
            this.floor = NovigenSulfurSystem.this.floor[i];
            this.roof = NovigenSulfurSystem.this.roof[i];
            this.water = NovigenSulfurSystem.this.water[i];
            this.kind = NovigenSulfurSystem.this.kind[i];
            int solid = open() ? this.floor : Integer.MIN_VALUE, bed = solid;
            for (int side = 0; side < 4; side++) {
                int j = at(dx + (side == 0 ? 1 : side == 1 ? -1 : 0), dz + (side == 2 ? 1 : side == 3 ? -1 : 0));
                int other = NovigenSulfurSystem.this.floor[j];
                if (other >= NovigenSulfurSystem.this.roof[j]) continue;
                bed = bed == Integer.MIN_VALUE ? other : Math.min(bed, other);
                if (!open()) solid = Math.max(solid, other);
            }
            this.solid = solid;
            this.bed = bed == Integer.MIN_VALUE ? Integer.MAX_VALUE : bed - this.water - BED;
            int low = Integer.MIN_VALUE, high = Integer.MAX_VALUE;
            if (open() && this.kind != PASSAGE) {
                float half = (this.roof - this.floor) / 2f;
                for (Pillar p : NovigenSulfurSystem.this.pillars) {
                    float over = dist(p.x - cx - dx, p.z - cz - dz) - p.radius;
                    if (over >= 4f) continue;
                    // the foot and the head of a pillar are wider than its middle
                    float t = over <= 0f ? 0f : (float) Math.cbrt(over / 4f);
                    low = Math.max(low, over <= 0f ? this.roof : Math.round(this.floor + half * (1f - t)) - 1);
                    high = Math.min(high, over <= 0f ? this.roof : Math.round(this.roof - half * (1f - t)));
                }
            }
            this.low = low;
            this.high = high;
        }

        boolean open() {
            return this.floor < this.roof;
        }

        boolean hollow(int y) {
            return y >= this.floor && y < this.roof && y > this.low && y < this.high;
        }
    }

    /** The column, or null where the cavern changes nothing. */
    Column column(int x, int z) {
        if (!covers(x, z)) return null;
        Column c = new Column(x - this.cx, z - this.cz);
        return c.bed == Integer.MAX_VALUE ? null : c;
    }
}
