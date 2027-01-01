package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.NoiseGenerator;

/**
 * One glacier cave system under icy land: a moulin (a shaft melted by a stream that falls into the ice), the round tunnel the stream left when it ran on
 * under the glacier, and one or two rooms on its way: a rock hall with ice pouring from its ledges, and a contact room, the low gap between the ice and
 * the gravel it lies on. Shapes and materials follow real glacier caves (Mendenhall, Vatnajökull, Eisriesenwelt), see docs/ashfall_terrain-ice-caverns.md.
 *
 * <p>The vibrant caverns under other land ({@link TerraVibrantCaverns}) are the same shapes in stone, without the open shaft; there "coldness" is how well the land suits them.
 *
 * <p>The system is laid out once ({@link #layOut}) and then answers for every column what each of its blocks is ({@link #column}). Everything is a pure
 * function of the seed and the position, so neighbouring chunks and the far terrain agree. The hollow of each shape is a distance to a tube, an ellipsoid or a shaft
 * with a gentle noise added; the noise changes slower than the distance does, so no loose rock is left standing in the air. Every piece of ice starts
 * inside the rock or on the floor.
 */
final class TerraIceSystem {

    /** what the system makes of a block; ROCK and RIMED stay the natural rock until the decoration, which leaves ores alone */
    static final byte NONE = 0, AIR = 1, GLACIER = 2, DEEP = 3, SCALLOPED = 4, ASH = 5, LAKE = 6, RIME = 7, TILL = 8, GLOW = 9, ROCK = 10, RIMED = 11;
    /** added to a cell that has to be there even where another cave had hollowed the rock: the ice in the rooms and the first blocks under a floor */
    private static final int FIXED = 16;
    /** flag of a cell that belongs to a body in the hall: its flows, its arch or its curtains */
    private static final int BODY = 32;

    /** rock between the roofs and the ground: everything but the open moulins lies below the zone the far terrain shows */
    static final int ROOF_MARGIN = TerraCaveField.ENTRANCE_DEPTH + 8;
    /** the lowest floor (the world is at least 64 deep) */
    static final int LOWEST_FLOOR = -40;
    /** lowest ground a system starts under: none starts under a beach */
    static final int MIN_GROUND = TerraBiomeSource.CAVE_SEA_LEVEL + 1;
    /** a stream or a lake may lie over the rest of the system, the sea may not */
    private static final int LOWEST_BED = TerraBiomeSource.CAVE_SEA_LEVEL - 8;
    /** the deepest shaft that may open at the surface */
    static final int MAX_OPEN_DEPTH = 92;
    /** distance between two points of the stream's way */
    private static final float STEP = 12f;
    /** how far around a hollow the system decides the material */
    private static final float SHELL = 7f;
    /** height of a tunnel's middle above its ledges, in radii */
    private static final float AXIS = 0.55f;
    private static final int SLOT_DEPTH = 3;

    /** What the layout asks about the land. */
    interface Land {
        int ground(int x, int z);

        /** 0..1: how well the land suits the system, see {@link TerraBiomeSource#iceColdness} and {@link TerraBiomeSource#vibrantLand} */
        float coldness(int x, int z);
    }

    // ---- the stream's way: points 12 blocks apart
    final float[] px, pz, floor, radius;
    // ---- the shaft at its start
    final float shaftRadius;
    final int shaftTop;
    final boolean open;
    /** ground height at the shaft */
    final int shaftGround;
    // ---- the rooms (null when there is none)
    final Room hall, contact;
    /** the ice flows and the arch of the hall */
    private final Chain[] bodies;
    private final float[] curtain; // x0, z0, x1, z1
    final long hash;
    final int minX, maxX, minZ, maxZ, minY, maxY;

    /** An ellipsoid room around a point of the way. */
    static final class Room {
        final float x, z, floor, height, rx, rz, cos, sin;

        Room(float x, float z, float floor, float height, float rx, float rz, float angle) {
            this.x = x;
            this.z = z;
            this.floor = floor;
            this.height = height;
            this.rx = rx;
            this.rz = rz;
            this.cos = (float) Math.cos(angle);
            this.sin = (float) Math.sin(angle);
        }

        /** the point at ({@code a}, {@code b}) radii from the middle, a along the way and b across it */
        float atX(float a, float b) {
            return x + a * rx * cos - b * rz * sin;
        }

        float atZ(float a, float b) {
            return z + a * rx * sin + b * rz * cos;
        }

        /** how far (blocks, roughly) a point lies outside the ellipsoid whose middle is {@code middle} above the floor and which reaches the roof */
        float distance(float wx, float y, float wz, float middle) {
            float dx = wx - x, dz = wz - z;
            float a = dx * cos + dz * sin, b = -dx * sin + dz * cos, c = y - floor - middle;
            float rc = height - middle;
            float k0 = (float) Math.sqrt(a * a / (rx * rx) + b * b / (rz * rz) + c * c / (rc * rc));
            float k1 = (float) Math.sqrt(a * a / (rx * rx * rx * rx) + b * b / (rz * rz * rz * rz) + c * c / (rc * rc * rc * rc));
            return k1 < 1e-6f ? -rc : k0 * (k0 - 1f) / k1;
        }

        float reach() {
            return Math.max(rx, rz);
        }
    }

    /** A chain of balls (x, y, z, radius): a body of ice. */
    private static final class Chain {
        final float[] p;
        float minX = 1e9f, maxX = -1e9f, minZ = 1e9f, maxZ = -1e9f;

        Chain(float... p) {
            this.p = p;
            for (int i = 0; i < p.length; i += 4) {
                minX = Math.min(minX, p[i] - p[i + 3] - 3);
                maxX = Math.max(maxX, p[i] + p[i + 3] + 3);
                minZ = Math.min(minZ, p[i + 2] - p[i + 3] - 3);
                maxZ = Math.max(maxZ, p[i + 2] + p[i + 3] + 3);
            }
        }

        boolean near(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        float distance(float x, float y, float z) {
            float best = 1e9f;
            for (int i = 0; i + 7 < p.length; i += 4) {
                float ax = p[i], ay = p[i + 1], az = p[i + 2], bx = p[i + 4] - ax, by = p[i + 5] - ay, bz = p[i + 6] - az;
                float t = clamp(((x - ax) * bx + (y - ay) * by + (z - az) * bz) / (bx * bx + by * by + bz * bz));
                float dx = x - ax - t * bx, dy = y - ay - t * by, dz = z - az - t * bz;
                best = Math.min(best, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - (p[i + 3] + t * (p[i + 7] - p[i + 3])));
            }
            return best;
        }
    }

    static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    static float smooth(float e0, float e1, float v) {
        float t = clamp((v - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }

    static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    static long hash(long seed, int a, int b, int c) {
        return mix(seed * 0x9E3779B97F4A7C15L + a * 0x632BE59BD9B4E019L + b * 0x85157AF5L + c * 0x27D4EB2F165667C5L);
    }

    /** a value 0..1 for one decision ({@code salt}) of a hash */
    static float unit(long hash, int salt) {
        return (mix(hash + salt * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1L << 24);
    }

    // ------------------------------------------------------------------ layout

    /** Lays a system out around a point, or returns null when the land over it is not icy enough, too low or too uneven. */
    static TerraIceSystem layOut(Land land, long hash, int cx, int cz, boolean mayOpen) {
        if (land.coldness(cx, cz) < 0.85f) return null;
        float length = 80f + 120f * unit(hash, 1);
        int n = Math.round(length / STEP) + 1;
        float[] px = new float[n], pz = new float[n];
        float heading = unit(hash, 2) * 6.2831855f, turn = (unit(hash, 3) - 0.5f) * 0.12f, bend = 0.22f + 0.2f * unit(hash, 4), phase = unit(hash, 5) * 6.2831855f;
        float loX = 0, hiX = 0, loZ = 0, hiZ = 0;
        for (int i = 1; i < n; i++) {
            float a = heading + turn * i + bend * (float) Math.sin(i * 1.05f + phase) * 1.6f;
            px[i] = px[i - 1] + (float) Math.cos(a) * STEP;
            pz[i] = pz[i - 1] + (float) Math.sin(a) * STEP;
            loX = Math.min(loX, px[i]);
            hiX = Math.max(hiX, px[i]);
            loZ = Math.min(loZ, pz[i]);
            hiZ = Math.max(hiZ, pz[i]);
        }
        for (int i = 0; i < n; i++) {
            px[i] += cx - (loX + hiX) / 2;
            pz[i] += cz - (loZ + hiZ) / 2;
            if (land.coldness(Math.round(px[i]), Math.round(pz[i])) < 0.6f) return null;
        }
        // the rooms: the hall on the way or at the end, the contact room at the end
        boolean both = length >= 115f;
        int hallAt = both ? Math.round(n * (0.42f + 0.16f * unit(hash, 6))) : unit(hash, 7) < 0.6f ? n - 1 : -1;
        int contactAt = both || hallAt < 0 ? n - 1 : -1;
        float slope = 0.04f + 0.05f * unit(hash, 8);
        float[] drop = new float[n], radius = new float[n];
        float down = 0;
        for (int i = 0; i < n; i++) {
            // level inside the hall, so its floor is one plane
            if (i > 0 && !(hallAt >= 0 && Math.abs(i - 0.5f - hallAt) < 2f)) down += slope * STEP;
            drop[i] = down;
            radius[i] = 7.2f + 1.6f * unit(hash, 9) + 0.7f * (float) Math.sin(i * 1.7f + phase);
        }
        float hallHeight = 18f + 10f * unit(hash, 10), hallLong = 18f + 7f * unit(hash, 11), hallWide = 17.5f + 6f * unit(hash, 12);
        float contactHeight = 6.5f + 5f * unit(hash, 13), contactLong = 13f + 7f * unit(hash, 14), contactWide = 12.5f + 5f * unit(hash, 15);

        // as high as the ground over every part allows
        float top = 1e9f;
        int groundHere = land.ground(Math.round(px[0]), Math.round(pz[0]));
        for (int i = 0; i < n; i++) {
            int g = i == 0 ? groundHere : land.ground(Math.round(px[i]), Math.round(pz[i]));
            if (g < (i == 0 ? MIN_GROUND : LOWEST_BED)) return null;
            float need = (AXIS + 1f) * radius[i] + 3f;
            if (i == hallAt) {
                g = Math.min(g, lowestAround(land, px[i], pz[i], hallLong));
                need = hallHeight + 4f;
            } else if (i == contactAt) {
                g = Math.min(g, lowestAround(land, px[i], pz[i], contactLong));
            }
            if (g < LOWEST_BED) return null;
            top = Math.min(top, g - ROOF_MARGIN - need + drop[i]);
        }
        float shaftRadius = 4.8f + 1.4f * unit(hash, 16);
        boolean open = mayOpen && groundHere >= MIN_GROUND + 9 && groundHere - top <= MAX_OPEN_DEPTH
                && land.coldness(Math.round(px[0]), Math.round(pz[0])) > 0.95f && even(land, px[0], pz[0], groundHere);
        int closedTop = lowestAround(land, px[0], pz[0], 8f) - ROOF_MARGIN - 2;
        float shaftHeight = 30f + 28f * unit(hash, 17);
        if (!open) top = Math.min(top, closedTop - 30f);
        int base = (int) Math.floor(top);
        if (base - down - SLOT_DEPTH - 3 < LOWEST_FLOOR) return null;
        float[] floor = new float[n];
        for (int i = 0; i < n; i++) floor[i] = base - drop[i];
        int shaftTop = open ? groundHere + 6 : Math.min(closedTop, Math.round(base + shaftHeight));
        Room hall = hallAt < 0 ? null : new Room(px[hallAt], pz[hallAt], Math.round(floor[hallAt]), hallHeight, hallLong, hallWide, way(px, pz, hallAt));
        Room contact = contactAt < 0 ? null : new Room(px[contactAt], pz[contactAt], Math.round(floor[contactAt]), contactHeight, contactLong, contactWide,
                way(px, pz, contactAt));
        return new TerraIceSystem(hash, px, pz, floor, radius, shaftRadius, shaftTop, open, groundHere, hall, contact);
    }

    /** the direction of the way at a point */
    private static float way(float[] px, float[] pz, int i) {
        int a = Math.max(0, i - 1), b = Math.min(px.length - 1, i + 1);
        return (float) Math.atan2(pz[b] - pz[a], px[b] - px[a]);
    }

    private static int lowestAround(Land land, float x, float z, float r) {
        int low = land.ground(Math.round(x), Math.round(z));
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            low = Math.min(low, land.ground(Math.round(x + (float) Math.cos(a) * r), Math.round(z + (float) Math.sin(a) * r)));
        }
        return low;
    }

    /** a shaft opens only on even ground, away from water and banks */
    private static boolean even(Land land, float x, float z, int ground) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            for (int r = 7; r <= 14; r += 7) {
                int g = land.ground(Math.round(x + (float) Math.cos(a) * r), Math.round(z + (float) Math.sin(a) * r));
                if (Math.abs(g - ground) > (r == 7 ? 3 : 5)) return false;
            }
        }
        return true;
    }

    private TerraIceSystem(long hash, float[] px, float[] pz, float[] floor, float[] radius, float shaftRadius, int shaftTop, boolean open, int shaftGround,
            Room hall, Room contact) {
        this.hash = hash;
        this.px = px;
        this.pz = pz;
        this.floor = floor;
        this.radius = radius;
        this.shaftRadius = shaftRadius;
        this.shaftTop = shaftTop;
        this.open = open;
        this.shaftGround = shaftGround;
        this.hall = hall;
        this.contact = contact;
        float loX = 1e9f, hiX = -1e9f, loZ = 1e9f, hiZ = -1e9f, hiY = shaftTop;
        for (int i = 0; i < px.length; i++) {
            float r = radius[i] + 2;
            loX = Math.min(loX, px[i] - r);
            hiX = Math.max(hiX, px[i] + r);
            loZ = Math.min(loZ, pz[i] - r);
            hiZ = Math.max(hiZ, pz[i] + r);
            hiY = Math.max(hiY, floor[i] + (1 + AXIS) * radius[i] + 2);
        }
        for (Room room : new Room[] {hall, contact}) {
            if (room == null) continue;
            float r = room.reach() + 4;
            loX = Math.min(loX, room.x - r);
            hiX = Math.max(hiX, room.x + r);
            loZ = Math.min(loZ, room.z - r);
            hiZ = Math.max(hiZ, room.z + r);
            hiY = Math.max(hiY, room.floor + room.height + 4);
        }
        this.minX = (int) Math.floor(loX - SHELL);
        this.maxX = (int) Math.ceil(hiX + SHELL);
        this.minZ = (int) Math.floor(loZ - SHELL);
        this.maxZ = (int) Math.ceil(hiZ + SHELL);
        this.minY = (int) Math.floor(floor[floor.length - 1]) - SLOT_DEPTH - 5;
        this.maxY = (int) Math.ceil(hiY + SHELL);
        this.bodies = hall == null ? new Chain[0] : iceOf(hall, hash);
        this.curtain = hall == null ? null : new float[] {hall.atX(-0.35f, 0.75f), hall.atZ(-0.35f, 0.75f), hall.atX(0.55f, 0.15f), hall.atZ(0.55f, 0.15f)};
    }

    /** The ice of a hall: one or two flows that pour from a ledge in the wall down to the floor, and an arch over the stream. */
    private static Chain[] iceOf(Room h, long hash) {
        java.util.List<Chain> out = new java.util.ArrayList<>();
        int flows = unit(hash, 20) < 0.65f ? 2 : 1;
        float first = unit(hash, 21) < 0.5f ? 1f : -1f;
        for (int i = 0; i < flows; i++) {
            float side = i == 0 ? first : -first, along = (i == 0 ? 0.28f : -0.30f) + 0.2f * (unit(hash, 22 + i) - 0.5f), size = i == 0 ? 1f : 0.85f;
            float f = h.floor, t = h.height;
            float[] b = {1.18f, 0.90f, 0.76f, 0.64f, 0.54f, 0.42f, 0.26f}, up = {0.66f, 0.62f, 0.48f, 0.32f, 0.18f, 0.07f, 0.01f},
                    r = {3.8f, 3.6f, 2.8f, 2.4f, 2.9f, 4.4f, 3.4f};
            float[] p = new float[b.length * 4];
            for (int k = 0; k < b.length; k++) {
                float a = along * (1f - 0.35f * k / b.length);
                p[k * 4] = h.atX(a, side * b[k]);
                p[k * 4 + 1] = f + up[k] * t + (k > 2 && k < 6 ? 2f : 0f);
                p[k * 4 + 2] = h.atZ(a, side * b[k]);
                p[k * 4 + 3] = r[k] * size;
            }
            out.add(new Chain(p));
        }
        if (h.height >= 20f && unit(hash, 26) < 0.75f) {
            float a = 0.42f, f = h.floor, t = h.height;
            float[] b = {-0.95f, -0.62f, -0.30f, 0.05f, 0.40f, 0.66f, 0.95f}, up = {0.30f, 0.46f, 0.60f, 0.64f, 0.58f, 0.42f, 0.20f}, r = {3.2f, 2.5f, 2f, 1.8f, 2f, 2.6f, 3.4f};
            float[] p = new float[b.length * 4];
            for (int k = 0; k < b.length; k++) {
                float aa = -a + 0.1f * b[k];
                p[k * 4] = h.atX(aa, b[k]);
                p[k * 4 + 1] = f + up[k] * t;
                p[k * 4 + 2] = h.atZ(aa, b[k]);
                p[k * 4 + 3] = r[k];
            }
            out.add(new Chain(p));
        }
        return out.toArray(new Chain[0]);
    }

    // ------------------------------------------------------------------ columns

    /** What the system makes of one column: {@code cells[y - minY]}. */
    static final class Column {
        final int minY;
        final byte[] cells;
        /** the column belongs to a shaft that opens at the surface */
        final boolean openShaft;

        Column(int minY, byte[] cells, boolean openShaft) {
            this.minY = minY;
            this.cells = cells;
            this.openShaft = openShaft;
        }

        byte at(int y) {
            int i = y - this.minY;
            return i < 0 || i >= this.cells.length ? NONE : (byte) (this.cells[i] & (FIXED - 1));
        }

        /** the cell fills a hole of another cave, see {@link #FIXED} */
        boolean fixedAt(int y) {
            int i = y - this.minY;
            return i >= 0 && i < this.cells.length && (this.cells[i] & FIXED) != 0;
        }

        /** the cell belongs to a body in the hall, see {@link #BODY} */
        boolean bodyAt(int y) {
            int i = y - this.minY;
            return i >= 0 && i < this.cells.length && (this.cells[i] & BODY) != 0;
        }

        int maxY() {
            return this.minY + this.cells.length - 1;
        }
    }

    boolean covers(int x, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
    }

    /** the nearest point of the stream's way: 0 distance across, 1 floor, 2 tunnel radius, 3 length along the way */
    private void nearestWay(float x, float z, float[] out) {
        float best = 1e9f;
        for (int i = 0; i + 1 < this.px.length; i++) {
            float bx = this.px[i + 1] - this.px[i], bz = this.pz[i + 1] - this.pz[i];
            float t = clamp(((x - this.px[i]) * bx + (z - this.pz[i]) * bz) / (bx * bx + bz * bz));
            float dx = x - this.px[i] - t * bx, dz = z - this.pz[i] - t * bz, d = dx * dx + dz * dz;
            if (d < best) {
                best = d;
                out[1] = this.floor[i] + t * (this.floor[i + 1] - this.floor[i]);
                out[2] = this.radius[i] + t * (this.radius[i + 1] - this.radius[i]);
                out[3] = (i + t) * STEP;
            }
        }
        out[0] = (float) Math.sqrt(best);
    }

    /** True within a few blocks of a hollow of the system (no noise: a smooth volume, for the biome). */
    boolean contains(int x, int y, int z) {
        if (!covers(x, z) || y < this.minY || y > this.maxY) return false;
        float[] w = new float[4];
        nearestWay(x, z, w);
        float dy = y - (w[1] + AXIS * w[2]);
        if (w[0] < w[2] + 4 && w[0] * w[0] + dy * dy < (w[2] + 4) * (w[2] + 4)) return true;
        if (y >= this.floor[0] - 2 && y <= this.shaftTop + 2 && Math.hypot(x - this.px[0], z - this.pz[0]) < this.shaftRadius + 5) return true;
        if (this.hall != null && y > this.hall.floor - 5 && this.hall.distance(x, y, z, this.hall.height * 0.4f) < 5) return true;
        return this.contact != null && y > this.contact.floor - 5 && this.contact.distance(x, y, z, 1f) < 4;
    }

    /** The blocks of one column, or null when the system does not reach it. */
    Column column(NoiseGenerator n, int x, int z) {
        Column c = shaped(n, x, z);
        if (c == null) return null;
        // where two hollows or a ledge and a wall meet, a crumb one block wide can be left in the air: it goes
        Column[] beside = null;
        for (int y = c.minY + 1; y < c.maxY(); y++) {
            if (c.at(y) == AIR || c.at(y - 1) != AIR) continue;
            int top = c.at(y + 1) == AIR ? y : y + 1;
            if (c.at(top + 1) != AIR) continue;
            if (beside == null) beside = new Column[] {shaped(n, x + 1, z), shaped(n, x - 1, z), shaped(n, x, z + 1), shaped(n, x, z - 1)};
            boolean held = false;
            for (Column b : beside) held |= b == null || b.at(y) != AIR || b.at(top) != AIR;
            if (!held) {
                for (int k = y; k <= top; k++) c.cells[k - c.minY] = AIR;
            }
        }
        return c;
    }

    private Column shaped(NoiseGenerator n, int x, int z) {
        if (!covers(x, z)) return null;
        float[] w = new float[4];
        nearestWay(x, z, w);
        float across = w[0], way = w[3], radiusHere = w[2];
        int ledge = Math.round(w[1]);
        float shaftX = x - this.px[0], shaftZ = z - this.pz[0], fromShaft = (float) Math.sqrt(shaftX * shaftX + shaftZ * shaftZ);
        boolean nearShaft = fromShaft < this.shaftRadius + 8f + SHELL;
        boolean nearTube = across < radiusHere + 2f + SHELL;
        boolean nearHall = this.hall != null && Math.hypot(x - this.hall.x, z - this.hall.z) < this.hall.reach() + 5f + SHELL;
        boolean nearContact = this.contact != null && Math.hypot(x - this.contact.x, z - this.contact.z) < this.contact.reach() + 3f + SHELL;
        if (!nearShaft && !nearTube && !nearHall && !nearContact) return null;

        float broad = n.noise2(x / 15f + 71.3f, z / 15f - 208.4f), fine = n.noise2(x / 6f - 33.1f, z / 6f + 912.7f);
        // the stream: a slot in the tunnel floor that gets shallow towards the shaft, the hall and the end, so one can always walk out of it
        float meander = 1.5f * n.noise2(way / 19f + this.px[0], 3.7f);
        float slotHalf = 2.3f + 0.5f * broad;
        float shore = Math.min(way - this.shaftRadius - 3f, (this.px.length - 1) * STEP - way - (this.contact != null ? this.contact.rx : 4f));
        if (this.hall != null) shore = Math.min(shore, (float) Math.hypot(x - this.hall.x, z - this.hall.z) - this.hall.reach());
        int slotDepth = Math.max(1, Math.min(SLOT_DEPTH, 1 + (int) Math.floor(shore / 5f)));
        boolean slot = Math.abs(across - meander * smooth(3f, 12f, shore)) < slotHalf;
        int tubeFloor = slot ? ledge - slotDepth : ledge;
        // the hall's floor: terraces up from the stream, two blocks high, or single steps where the noise lays a way up
        int hallFloor = 0;
        if (nearHall) {
            float rise = Math.min(9f, Math.max(0f, (across - 5.5f) / 4.2f + 1.1f * broad + 0.5f * fine));
            hallFloor = Math.round(this.hall.floor) + (n.noise2(x / 21f - 640.2f, z / 21f + 55.9f) > 0.12f ? (int) Math.floor(rise * 2f) : 2 * (int) Math.floor(rise))
                    - (slot ? 1 : 0);
        }
        int contactFloor = nearContact ? Math.round(this.contact.floor + 0.8f + 1.4f * broad + 0.5f * fine) : 0;
        int boulder = nearContact ? boulderTop(x, z, contactFloor) : Integer.MIN_VALUE;

        int lo = nearHall ? Math.round(this.hall.floor) - 6 : Integer.MAX_VALUE, hi = nearHall ? Math.round(this.hall.floor + this.hall.height) + 10 : Integer.MIN_VALUE;
        if (nearTube) {
            lo = Math.min(lo, ledge - SLOT_DEPTH - 4);
            hi = Math.max(hi, ledge + Math.round((1 + AXIS) * radiusHere + 1f + SHELL));
        }
        if (nearShaft) {
            lo = Math.min(lo, Math.round(this.floor[0]) - 5);
            hi = Math.max(hi, this.shaftTop + (this.open ? 0 : 6));
        }
        if (nearContact) {
            lo = Math.min(lo, Math.round(this.contact.floor) - 5);
            hi = Math.max(hi, Math.round(this.contact.floor + this.contact.height) + 8);
        }
        byte[] cells = new byte[hi - lo + 1];
        boolean[] fixed = new boolean[cells.length], inBody = new boolean[cells.length];
        float[] iceNear = new float[cells.length]; // distance to the hall's ice (or to the glacier ice around the tunnel)
        java.util.Arrays.fill(iceNear, 99f);
        float centre = ledge + AXIS * radiusHere;
        boolean any = false;
        int hallRoof = Integer.MIN_VALUE;
        for (int y = lo; y <= hi; y++) {
            float dTube = nearTube ? tube(across, y - centre, radiusHere) : 99f;
            float dShaft = 99f;
            boolean onLedge = false;
            if (nearShaft) {
                float dx = shaftX - sway(n, y, true), dz = shaftZ - sway(n, y, false);
                double angle = Math.atan2(dz, dx);
                dShaft = shaft(dx, dz, angle, y);
                if (ledge(dShaft, angle, y)) {
                    // it holds on to the wall: the next block outwards is part of it too, or of the wall
                    if (Math.abs(dx) > Math.abs(dz)) dx += Math.signum(dx);
                    else dz += Math.signum(dz);
                    double next = Math.atan2(dz, dx);
                    float inside = shaft(dx, dz, next, y);
                    onLedge = inside >= 0f || ledge(inside, next, y);
                }
            }
            float dHall = nearHall && y > this.hall.floor - 7 ? this.hall.distance(x, y, z, this.hall.height * 0.4f) : 99f;
            float dContact = nearContact ? this.contact.distance(x, y, z, 1f) : 99f;
            float nearest = Math.min(Math.min(dTube, dShaft), Math.min(dHall, dContact));
            if (nearest > SHELL + 3f) continue;
            float n9 = n.noise3(x / 13f + 19.7f, y / 13f - 5.1f, z / 13f + 440.3f), n5 = n.noise3(x / 6.5f - 77.7f, y / 6.5f + 31.9f, z / 6.5f + 8.8f);
            dTube += 0.8f * n9 + 0.25f * n5;
            dHall += 3.4f * n9 + 1.1f * n5;
            dContact += 1.2f * n9 + 0.5f * n5;
            boolean inHall = dHall < 0 && y >= hallFloor, inTube = dTube < 0 && y >= tubeFloor, inShaft = dShaft < 0 && y >= this.floor[0] - 1,
                    inContact = dContact < 0 && y >= contactFloor;
            boolean air = !onLedge && (inHall || inTube || inShaft || inContact);
            byte cell = NONE;
            float body = 99f;
            if (nearHall && dHall < 4f) {
                for (Chain c : this.bodies) if (c.near(x, z)) body = Math.min(body, c.distance(x, y, z));
                // the tunnel cuts through the hall's ice, so the way stays open
                body += 0.8f * n5 + 0.4f * n9;
                if (across < 4.5f && y < this.hall.floor + 8) body = 99f;
            }
            if (body < 0f) {
                cell = body < -1.7f ? DEEP : GLACIER;
                fixed[y - lo] = inBody[y - lo] = true;
            } else if (onLedge) {
                cell = RIME; // snow lies on the way down
                fixed[y - lo] = true;
            } else if (air) {
                cell = inContact && !inTube && !inHall && !inShaft && y < boulder ? (n5 > 0.1f ? DEEP : GLACIER) : AIR;
                fixed[y - lo] = cell != AIR;
                if (inHall && cell == AIR) hallRoof = y;
            } else {
                float ice = Math.min(dTube, dShaft);
                // the lower half of the contact room is rock, its roof the underside of the glacier
                boolean underIce = nearContact && y >= this.contact.floor + 0.42f * this.contact.height;
                float rock = underIce ? dHall : Math.min(dHall, dContact), roofIce = underIce ? dContact : 99f;
                if (Math.min(ice, roofIce) < rock + 1.5f * n5 && Math.min(ice, roofIce) < 4.8f + 1.4f * n9) {
                    cell = roofIce < ice ? (roofIce < 1.6f ? SCALLOPED : GLACIER) : dShaft < dTube && y > this.floor[0] + 8 ? shaftIce(y, n9) : tubeIce(y - centre + 1.5f * n9);
                    cell = glowing(x, y, z, Math.min(ice, roofIce), cell);
                } else if (rock < 3.2f) {
                    cell = ROCK;
                }
                iceNear[y - lo] = Math.min(ice - 4.8f, body);
            }
            cells[y - lo] = cell;
            any |= cell != NONE;
        }
        if (!any) return null;
        if (nearHall && hallRoof > Integer.MIN_VALUE) curtains(cells, fixed, inBody, lo, hallRoof, x, z, hallFloor);
        finish(cells, lo, iceNear, x, z, broad, fine, slot, ledge, hallFloor, nearHall, nearContact);
        for (int i = 0; i + 1 < cells.length; i++) {
            if (cells[i] == AIR || cells[i + 1] != AIR) continue;
            for (int k = i; k > i - 3 && k >= 0 && cells[k] != AIR; k--) {
                fixed[k] = true;
                if (cells[k] == NONE) cells[k] = ROCK;
            }
        }
        for (int i = 0; i < cells.length; i++) {
            if (fixed[i]) cells[i] |= FIXED;
            if (inBody[i]) cells[i] |= BODY;
        }
        return new Column(lo, cells, this.open && fromShaft < this.shaftRadius + 6f);
    }

    private static float tube(float across, float up, float r) {
        return (float) Math.sqrt(across * across + up * up) - r;
    }

    /** How far the shaft's middle lies off its foot at a height: it sways a little on its way down, but not near an open top. */
    private float sway(NoiseGenerator n, int y, boolean alongX) {
        float amount = 2.6f * smooth(6f, 22f, y - this.floor[0]) * (this.open ? 1f - smooth(this.shaftGround - 18f, this.shaftGround - 6f, y) : 1f);
        return amount * (alongX ? n.noise2(y / 24f + this.px[0], 11.3f) : n.noise2(y / 24f - this.pz[0], 47.9f));
    }

    /** The shaft: fluted walls, a wider plunge pool at the bottom, a funnel at an open top or a dome at a closed one. (dx, dz) is measured from its middle. */
    private float shaft(float dx, float dz, double angle, int y) {
        if (y > this.shaftTop) return 99f;
        float r = this.shaftRadius + 0.45f * (float) Math.sin(angle * 5 + y * 0.09f) + 0.25f * (float) Math.sin(angle * 9 - y * 0.05f);
        r += 1.3f * (1f - smooth(2f, 11f, y - this.floor[0])); // plunge pool
        if (this.open) r += 2.2f * smooth(this.shaftGround - 5f, this.shaftGround + 1f, y);
        else r *= (float) Math.sqrt(clamp((this.shaftTop + 1.5f - y) / 6f));
        return (float) Math.sqrt(dx * dx + dz * dz) - r;
    }

    /** The ledge in the shaft: one turn every 9 blocks, a block up for every three along the wall, with a piece broken off now and then. */
    private boolean ledge(float inside, double angle, int y) {
        float up = y - this.floor[0];
        if (up < -1f || y >= Math.min(this.shaftTop, this.shaftGround) - 4 || inside < -3f || inside > 0.6f) return false;
        // the height is also the way along the ledge, so a gap is one missing height: a long jump
        int piece = Math.floorDiv(y, 13);
        if (up > 14f && y - piece * 13 == 4 + (int) (6 * unit(this.hash, 31 + piece)) && unit(this.hash, 131 + piece) < 0.5f) return false;
        double turn = angle / (2 * Math.PI) - y / 9.0 + unit(this.hash, 30);
        return turn - Math.floor(turn) < 0.22;
    }

    private static byte shaftIce(int y, float n9) {
        float band = y + 1.6f * n9;
        float f = band - 19f * (float) Math.floor(band / 19f);
        if (f < 1.3f || (f > 6f && f < 6.9f)) return ASH;
        return f > 12f ? DEEP : GLACIER;
    }

    /** The ice around the tunnel by the height over its middle: pale on top, scalloped at eye level, deep blue below; the ash bands follow the tunnel. */
    private static byte tubeIce(float h) {
        if (Math.abs(h - 2.2f) < 0.75f || Math.abs(h - 6.8f) < 0.6f) return ASH;
        return h > 5f ? GLACIER : h < -3.5f ? DEEP : SCALLOPED;
    }

    /** Now and then a glow sits behind a window of clear ice. */
    private byte glowing(int x, int y, int z, float depth, byte cell) {
        int gx = Math.floorDiv(x, 13), gy = Math.floorDiv(y, 11), gz = Math.floorDiv(z, 13);
        long h = hash(this.hash, gx, gy, gz);
        if (unit(h, 1) > 0.28f) return cell;
        float dx = x - (gx * 13 + 3 + 7 * unit(h, 2)), dy = y - (gy * 11 + 3 + 5 * unit(h, 3)), dz = z - (gz * 13 + 3 + 7 * unit(h, 4));
        if (dx * dx + dy * dy + dz * dz > 4.6f) return cell;
        return depth < 1.05f ? LAKE : depth < 2.6f ? GLOW : cell;
    }

    /** Fallen blocks of ice on the gravel of the contact room: the height their top reaches. */
    private int boulderTop(int x, int z, int floorHere) {
        int gx = Math.floorDiv(x, 8), gz = Math.floorDiv(z, 8);
        long h = hash(this.hash, gx, 77, gz);
        if (unit(h, 1) > 0.5f) return Integer.MIN_VALUE;
        float half = 0.6f + 1.3f * unit(h, 2), cx = gx * 8 + 2.5f + 3f * unit(h, 3), cz = gz * 8 + 2.5f + 3f * unit(h, 4), turn = unit(h, 5) * 1.57f;
        float dx = x - cx, dz = z - cz, c = (float) Math.cos(turn), s = (float) Math.sin(turn);
        float side = Math.max(Math.abs(dx * c + dz * s), Math.abs(-dx * s + dz * c));
        return side > half ? Integer.MIN_VALUE : floorHere + Math.max(1, Math.round(half * 1.5f - 0.5f * side));
    }

    /** A row of ice curtains under the hall's roof, each a few blocks wide and longest in its middle. */
    private void curtains(byte[] cells, boolean[] fixed, boolean[] inBody, int lo, int roof, int x, int z, int floorHere) {
        float bx = this.curtain[2] - this.curtain[0], bz = this.curtain[3] - this.curtain[1], len = (float) Math.sqrt(bx * bx + bz * bz);
        float along = ((x - this.curtain[0]) * bx + (z - this.curtain[1]) * bz) / len;
        if (along < 0 || along > len) return;
        float off = ((x - this.curtain[0]) * bz - (z - this.curtain[1]) * bx) / len + 2f * (float) Math.sin(along * 0.33f);
        int group = (int) Math.floor(along / 4.5f);
        long h = hash(this.hash, group, 5, 9);
        if (unit(h, 1) > 0.8f || Math.abs(off) > 0.8f + 0.5f * unit(h, 2)) return;
        float edge = Math.abs(along / 4.5f - group - 0.5f) * 2f;
        int length = Math.round((5f + 9f * unit(h, 3)) * (1f - 0.6f * edge * edge) - Math.abs(off) * 2f);
        length = Math.min(length, roof - floorHere - 6);
        for (int y = roof; y > roof - length && y >= lo; y--) {
            if (cells[y - lo] != AIR) break;
            cells[y - lo] = GLACIER;
            fixed[y - lo] = inBody[y - lo] = true;
        }
    }

    /** The floors, once the hollows of the column are known: frozen stream, gravel, rime; frost in the rock beside the ice. */
    private void finish(byte[] cells, int lo, float[] iceNear, int x, int z, float broad, float fine, boolean slot, int ledge, int hallFloor, boolean nearHall, boolean nearContact) {
        for (int i = 0; i + 1 < cells.length; i++) {
            byte c = cells[i];
            if (c == ROCK && iceNear[i] < 2.4f + 1.5f * fine) cells[i] = RIMED;
            if (c == RIME && cells[i + 1] != AIR) cells[i] = GLACIER;
            if (c == NONE || c == AIR || c == RIME || c == GLOW || c == LAKE || cells[i + 1] != AIR) continue;
            int y = lo + i;
            boolean rock = c == ROCK;
            if (slot && y < ledge) {
                cells[i] = LAKE; // clear ice over deep ice
                if (i > 0 && cells[i - 1] != AIR) cells[i - 1] = DEEP;
            } else if (fromPool(x, y, z)) {
                cells[i] = LAKE;
                if (i > 0) cells[i - 1] = DEEP;
            } else if (rock && nearContact && y <= this.contact.floor + 3 && Math.hypot(x - this.contact.x, z - this.contact.z) < this.contact.reach() + 2) {
                cells[i] = TILL;
                if (i > 0 && cells[i - 1] == ROCK) cells[i - 1] = TILL;
            } else if (rock && nearHall && y < hallFloor) { // the steps in the walls stay rock
                if (iceNear[i] < 3.4f + 2f * fine) cells[i] = RIME;
                else if (y <= this.hall.floor + 1) cells[i] = TILL;
            } else if (!rock && y == ledge - 1 && fine + 0.6f * broad > -0.05f) {
                cells[i] = RIME; // hoar on the ledges beside the stream
            }
        }
    }

    private boolean fromPool(int x, int y, int z) {
        return y <= this.floor[0] && y >= this.floor[0] - 3 && Math.hypot(x - this.px[0], z - this.pz[0]) < this.shaftRadius + 1.4f;
    }
}
