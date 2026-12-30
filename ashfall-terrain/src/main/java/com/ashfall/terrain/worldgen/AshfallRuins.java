package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.core.registries.BuiltInRegistries;
import com.ashfall.terrain.config.AshfallConfig;

/**
 * Weathered ruins scattered over fitting land biomes: broken towers, wall foundations, pillar circles and lone arches.
 *
 * <p>Written fresh for this mod from vanilla blocks (no code taken from Terralith or any other mod). Ruins are pure
 * decoration placed after terrain, trees and rock layers: they never change the heightfield, so SeedGen/LOD parity is
 * unaffected. Every ruin stays inside its own chunk, skips chunks that carry a real structure (villages, mansions,
 * outposts...), and takes its material from the biome (sandstone in deserts, red sandstone in badlands, mossy brick in
 * wet biomes, snowy brick in the cold, deepslate in dark biomes, stone brick elsewhere).
 */
public final class AshfallRuins {

    private AshfallRuins() {}

    private enum Kind { TOWER, FOUNDATION, COLUMNS, ARCH }

    private enum Style { STONE, MOSSY, SAND, RED_SAND, COLD, DEEPSLATE }

    /** Material set of one style. Weighted by repeating entries. */
    private record Palette(BlockState[] walls, BlockState pillar, BlockState slab, BlockState stairs, BlockState[] floor,
            boolean vines, boolean snow, ResourceKey<LootTable> loot) {}

    private static BlockState s(Block b) {
        return b.defaultBlockState();
    }

    private static Palette palette(Style style) {
        return switch (style) {
            case MOSSY -> new Palette(
                    new BlockState[] { s(Blocks.MOSSY_STONE_BRICKS), s(Blocks.MOSSY_STONE_BRICKS), s(Blocks.MOSSY_STONE_BRICKS),
                            s(Blocks.MOSSY_STONE_BRICKS), s(Blocks.MOSSY_COBBLESTONE), s(Blocks.MOSSY_COBBLESTONE),
                            s(Blocks.CRACKED_STONE_BRICKS), s(Blocks.STONE_BRICKS) },
                    s(Blocks.CHISELED_STONE_BRICKS), s(Blocks.MOSSY_STONE_BRICK_SLAB), s(Blocks.MOSSY_STONE_BRICK_STAIRS),
                    new BlockState[] { s(Blocks.MOSSY_COBBLESTONE), s(Blocks.MOSS_BLOCK), s(Blocks.COARSE_DIRT) },
                    true, false, BuiltInLootTables.JUNGLE_TEMPLE);
            case SAND -> new Palette(
                    new BlockState[] { s(Blocks.SANDSTONE), s(Blocks.SANDSTONE), s(Blocks.SANDSTONE), s(Blocks.CUT_SANDSTONE),
                            s(Blocks.CUT_SANDSTONE), s(Blocks.CUT_SANDSTONE), s(Blocks.SMOOTH_SANDSTONE) },
                    s(Blocks.CHISELED_SANDSTONE), s(Blocks.SANDSTONE_SLAB), s(Blocks.SANDSTONE_STAIRS),
                    new BlockState[] { s(Blocks.CUT_SANDSTONE), s(Blocks.SAND), s(Blocks.SAND) },
                    false, false, BuiltInLootTables.DESERT_PYRAMID);
            case RED_SAND -> new Palette(
                    new BlockState[] { s(Blocks.RED_SANDSTONE), s(Blocks.RED_SANDSTONE), s(Blocks.RED_SANDSTONE),
                            s(Blocks.CUT_RED_SANDSTONE), s(Blocks.CUT_RED_SANDSTONE), s(Blocks.TERRACOTTA),
                            s(Blocks.SMOOTH_RED_SANDSTONE) },
                    s(Blocks.CHISELED_RED_SANDSTONE), s(Blocks.RED_SANDSTONE_SLAB), s(Blocks.RED_SANDSTONE_STAIRS),
                    new BlockState[] { s(Blocks.CUT_RED_SANDSTONE), s(Blocks.RED_SAND), s(Blocks.RED_SAND) },
                    false, false, BuiltInLootTables.DESERT_PYRAMID);
            case COLD -> new Palette(
                    new BlockState[] { s(Blocks.STONE_BRICKS), s(Blocks.STONE_BRICKS), s(Blocks.STONE_BRICKS),
                            s(Blocks.CRACKED_STONE_BRICKS), s(Blocks.CRACKED_STONE_BRICKS), s(Blocks.COBBLESTONE),
                            s(Blocks.POLISHED_ANDESITE) },
                    s(Blocks.CHISELED_STONE_BRICKS), s(Blocks.STONE_BRICK_SLAB), s(Blocks.STONE_BRICK_STAIRS),
                    new BlockState[] { s(Blocks.COBBLESTONE), s(Blocks.GRAVEL), s(Blocks.SNOW_BLOCK) },
                    false, true, BuiltInLootTables.SIMPLE_DUNGEON);
            case DEEPSLATE -> new Palette(
                    new BlockState[] { s(Blocks.DEEPSLATE_BRICKS), s(Blocks.DEEPSLATE_BRICKS), s(Blocks.DEEPSLATE_BRICKS),
                            s(Blocks.CRACKED_DEEPSLATE_BRICKS), s(Blocks.CRACKED_DEEPSLATE_BRICKS), s(Blocks.COBBLED_DEEPSLATE),
                            s(Blocks.COBBLED_DEEPSLATE), s(Blocks.DEEPSLATE_TILES) },
                    s(Blocks.CHISELED_DEEPSLATE), s(Blocks.DEEPSLATE_BRICK_SLAB), s(Blocks.DEEPSLATE_BRICK_STAIRS),
                    new BlockState[] { s(Blocks.DEEPSLATE_TILES), s(Blocks.COBBLED_DEEPSLATE), s(Blocks.GRAVEL) },
                    false, false, BuiltInLootTables.SIMPLE_DUNGEON);
            default -> new Palette(
                    new BlockState[] { s(Blocks.STONE_BRICKS), s(Blocks.STONE_BRICKS), s(Blocks.STONE_BRICKS),
                            s(Blocks.STONE_BRICKS), s(Blocks.CRACKED_STONE_BRICKS), s(Blocks.CRACKED_STONE_BRICKS),
                            s(Blocks.CRACKED_STONE_BRICKS), s(Blocks.MOSSY_STONE_BRICKS), s(Blocks.MOSSY_STONE_BRICKS),
                            s(Blocks.COBBLESTONE), s(Blocks.MOSSY_COBBLESTONE) },
                    s(Blocks.CHISELED_STONE_BRICKS), s(Blocks.STONE_BRICK_SLAB), s(Blocks.STONE_BRICK_STAIRS),
                    new BlockState[] { s(Blocks.STONE_BRICKS), s(Blocks.COBBLESTONE), s(Blocks.GRAVEL), s(Blocks.COARSE_DIRT) },
                    false, false, BuiltInLootTables.SIMPLE_DUNGEON);
        };
    }

    private static final String[] EXCLUDED = { "ocean", "river", "beach", "shore", "lake", "volcan", "yellowstone", "peak",
            "mushroom", "spike", "void", "cave", "reef", "deep_", "geyser", "hot_spring", "lava" };

    /** Biome path -> style, or null when ruins should not appear in this biome. */
    private static Style styleFor(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        for (String bad : EXCLUDED) {
            if (path.contains(bad)) return null;
        }
        if (path.contains("badlands") || path.contains("mesa") || path.contains("canyon")) return Style.RED_SAND;
        if (path.contains("desert") || path.contains("dune") || path.contains("oasis") || path.contains("outback")) return Style.SAND;
        if (path.contains("snow") || path.contains("ice") || path.contains("frozen") || path.contains("tundra")
                || path.contains("glacier") || path.contains("cold") || path.contains("arctic") || path.contains("alpine")
                || path.contains("siberian")) {
            return Style.COLD;
        }
        if (path.contains("swamp") || path.contains("marsh") || path.contains("bog") || path.contains("fen")
                || path.contains("mangrove") || path.contains("jungle") || path.contains("rainforest")
                || path.contains("wetland") || path.contains("bayou") || path.contains("tropic") || path.contains("lush")) {
            return Style.MOSSY;
        }
        if (path.contains("dark") || path.contains("dead") || path.contains("burnt") || path.contains("wasteland")
                || path.contains("ashen") || path.contains("mountain") || path.contains("crag")) {
            return Style.DEEPSLATE;
        }
        return Style.STONE;
    }

    private static final int R = 5; // footprint radius; the centre sits 5..10 into the chunk so it stays inside it

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, AshfallBiomeSource biomeSource, int seaLevel,
            StructureManager structureManager, long worldSeed) {
        // own random stream so the ruins never disturb the other features' random sequence
        RandomSource rand = RandomSource.create(worldSeed ^ (chunkPos.x() * 6364136223846793005L + chunkPos.z() * 1442695040888963407L)
                ^ 0x52554E534E4F5649L);
        if (rand.nextInt(Math.max(1, AshfallConfig.ruinRarity)) != 0) return;

        int cx = chunkPos.getMinBlockX() + R + rand.nextInt(6);
        int cz = chunkPos.getMinBlockZ() + R + rand.nextInt(6);
        Style style = styleFor(biomeSource.getBiomeAtBlock(cx, cz));
        if (style == null) return;
        // the whole footprint must be one ruin-friendly biome
        for (int dx = -R; dx <= R; dx += R) {
            for (int dz = -R; dz <= R; dz += R) {
                if (styleFor(biomeSource.getBiomeAtBlock(cx + dx, cz + dz)) == null) return;
            }
        }
        // never overlap a real structure (village, mansion, outpost, ...)
        if (structureManager != null && !structureManager.startsForStructure(chunkPos.x(), chunkPos.z(), st -> true).isEmpty()) return;

        Site site = Site.survey(level, cx, cz, seaLevel);
        if (site == null) return;

        Palette pal = palette(style);
        Kind[] kinds = { Kind.TOWER, Kind.TOWER, Kind.FOUNDATION, Kind.FOUNDATION, Kind.FOUNDATION, Kind.COLUMNS,
                Kind.COLUMNS, Kind.ARCH };
        Kind kind = kinds[rand.nextInt(kinds.length)];
        Builder b = new Builder(level, rand, pal, site);
        switch (kind) {
            case TOWER -> b.tower();
            case FOUNDATION -> b.foundation();
            case COLUMNS -> b.columns();
            case ARCH -> b.arch();
        }
        b.finish();
    }

    /** Ground heights across the footprint. {@code ground} is the y of the topmost solid terrain block. */
    private static final class Site {
        final int cx, cz;
        final int[][] ground = new int[2 * R + 1][2 * R + 1];
        int maxGround;

        private Site(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        static Site survey(WorldGenLevel level, int cx, int cz, int seaLevel) {
            Site site = new Site(cx, cz);
            int min = Integer.MAX_VALUE;
            int max = Integer.MIN_VALUE;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                    int lowest = Math.max(level.getMinY() + 1, y - 40);
                    while (y > lowest && !isGround(level.getBlockState(p.set(x, y, z)))) y--;
                    BlockState g = level.getBlockState(p.set(x, y, z));
                    if (!isGround(g) || y <= seaLevel + 1) return null;
                    // no water over or beside the ruin, no ice
                    if (!level.getBlockState(p.set(x, y + 1, z)).getFluidState().isEmpty()) return null;
                    if (g.is(Blocks.ICE) || g.is(Blocks.PACKED_ICE) || g.is(Blocks.BLUE_ICE)) return null;
                    site.ground[dx + R][dz + R] = y;
                    min = Math.min(min, y);
                    max = Math.max(max, y);
                }
            }
            if (max - min > 3) return null; // steep slope: skip rather than build a stilted ruin
            site.maxGround = max;
            return site;
        }

        int groundAt(int x, int z) {
            return ground[x - cx + R][z - cz + R];
        }
    }

    /** Terrain top: a solid block that is not vegetation, a tree part or air. */
    private static boolean isGround(BlockState st) {
        if (st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty()) return false;
        if (st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.CROPS)) return false;
        if (!st.isSolid()) return false;
        Identifier key = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        return key == null || !key.getNamespace().equals("dynamictrees");
    }

    private static boolean isVegetation(BlockState st) {
        if (st.isAir()) return false;
        if (st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.SAPLINGS)) return true;
        if (st.canBeReplaced() && st.getFluidState().isEmpty()) return true;
        if (st.is(Blocks.VINE) || st.is(Blocks.BROWN_MUSHROOM) || st.is(Blocks.RED_MUSHROOM) || st.is(Blocks.SWEET_BERRY_BUSH)
                || st.is(Blocks.MOSS_CARPET) || st.is(Blocks.SNOW)) {
            return true;
        }
        Identifier key = BuiltInRegistries.BLOCK.getKey(st.getBlock());
        return key != null && key.getNamespace().equals("dynamictrees");
    }

    private static final class Builder {
        final WorldGenLevel level;
        final RandomSource rand;
        final Palette pal;
        final Site site;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        final List<BlockPos> tops = new ArrayList<>();
        /** Floor level: the y of the highest ground block in the footprint. */
        final int floorY;
        final int cx, cz;

        Builder(WorldGenLevel level, RandomSource rand, Palette pal, Site site) {
            this.level = level;
            this.rand = rand;
            this.pal = pal;
            this.site = site;
            this.floorY = site.maxGround;
            this.cx = site.cx;
            this.cz = site.cz;
        }

        BlockState wall() {
            return pal.walls[rand.nextInt(pal.walls.length)];
        }

        BlockState floorBlock() {
            return pal.floor[rand.nextInt(pal.floor.length)];
        }

        void set(int x, int y, int z, BlockState st) {
            level.setBlock(p.set(x, y, z), st, 2);
        }

        /** Removes trees, leaves and plants above the ruin so it is not buried in foliage. */
        void clearVegetation(int radius, int height) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    int g = site.groundAt(x, z);
                    for (int y = g + 1; y <= floorY + height; y++) {
                        if (isVegetation(level.getBlockState(p.set(x, y, z)))) set(x, y, z, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }

        /** Solid wall column from the terrain surface up to {@code topY} (inclusive); fills any slope gap below. */
        void column(int x, int z, int topY, boolean decorateTop) {
            int g = site.groundAt(x, z);
            for (int y = g; y <= topY; y++) {
                set(x, y, z, wall());
            }
            if (topY > g || decorateTop) tops.add(new BlockPos(x, topY, z));
        }

        /** Fills the column under the floor and lays a floor block at {@code floorY}. */
        void floorAt(int x, int z, BlockState floor) {
            int g = site.groundAt(x, z);
            for (int y = g; y < floorY; y++) set(x, y, z, wall());
            set(x, floorY, z, floor);
        }

        void chest(int x, int z, Direction facing) {
            BlockPos chestPos = new BlockPos(x, floorY + 1, z);
            set(x, floorY + 1, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
            if (level.getBlockEntity(chestPos) instanceof RandomizableContainerBlockEntity rce) {
                rce.setLootTable(pal.loot, rand.nextLong());
            }
        }

        void rubble(int x, int z) {
            if (level.getBlockState(p.set(x, floorY + 1, z)).isAir() || isVegetation(level.getBlockState(p))) {
                int g = site.groundAt(x, z);
                if (g >= floorY - 1) set(x, floorY + 1, z, rand.nextInt(3) == 0 ? pal.slab : wall());
            }
        }

        // ---- ruin kinds --------------------------------------------------------------------------------------------

        /** Broken square tower: ring wall eroded from one side, arrow slits, a door gap, rubble and sometimes a chest. */
        void tower() {
            int half = 2 + rand.nextInt(2); // 5x5 or 7x7
            int maxH = 5 + rand.nextInt(5);
            double ang = rand.nextDouble() * Math.PI * 2;
            double bx = Math.cos(ang);
            double bz = Math.sin(ang);
            Direction door = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            clearVegetation(half + 1, maxH + 2);
            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    boolean ring = Math.abs(dx) == half || Math.abs(dz) == half;
                    if (!ring) {
                        floorAt(x, z, rand.nextInt(5) == 0 ? floorBlock() : wall());
                        continue;
                    }
                    double t = (dx * bx + dz * bz) / (half * 1.41); // -1..1 along the break direction
                    int h = maxH - (int) Math.round(Math.max(0.0, t + 0.45) * maxH * 0.85) - rand.nextInt(2);
                    boolean corner = Math.abs(dx) == half && Math.abs(dz) == half;
                    if (corner) h += 1 + rand.nextInt(2); // corners stand a bit higher
                    h = Math.max(0, h);
                    column(x, z, floorY + h, true);
                    // door gap on the chosen side, arrow slits on the others
                    boolean onDoorSide = dx * door.getStepX() == half || dz * door.getStepZ() == half;
                    if (onDoorSide && Math.abs(dx * door.getStepZ() + dz * door.getStepX()) == 0) {
                        for (int y = floorY + 1; y <= floorY + 2 && y <= floorY + h; y++) set(x, y, z, Blocks.AIR.defaultBlockState());
                    } else if (!corner && h >= 4 && (dx + dz) % 2 == 0) {
                        set(x, floorY + 3, z, Blocks.AIR.defaultBlockState());
                    }
                }
            }
            // a ledge of slabs on one inner side where the wall still stands
            for (int d = -half + 1; d <= half - 1; d++) {
                if (rand.nextInt(3) == 0) continue;
                // only where the wall behind it still stands, so the ledge never floats
                if (level.getBlockState(p.set(cx + d, floorY + 3, cz - half)).isAir()) continue;
                set(cx + d, floorY + 3, cz - half + 1, pal.slab);
            }
            for (int i = 0; i < 4 + half; i++) {
                rubble(cx - half + 1 + rand.nextInt(2 * half - 1), cz - half + 1 + rand.nextInt(2 * half - 1));
            }
            for (int i = 0; i < 2; i++) {
                set(cx - half + 1 + rand.nextInt(2 * half - 1), floorY + 2 + rand.nextInt(2), cz - half + 1, Blocks.COBWEB.defaultBlockState());
            }
            if (rand.nextInt(10) < 4) {
                chest(cx + half - 1, cz + half - 1, Direction.NORTH);
            }
        }

        /** Low wall outline of a vanished house: ragged walls, patchy floor, a door gap, rubble, sometimes a chest. */
        void foundation() {
            int hx = 3 + rand.nextInt(2);
            int hz = 2 + rand.nextInt(2);
            boolean swap = rand.nextBoolean();
            int rx = swap ? hz : hx;
            int rz = swap ? hx : hz;
            int maxH = 2 + rand.nextInt(2);
            Direction door = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            clearVegetation(Math.max(rx, rz) + 1, maxH + 2);
            for (int dx = -rx; dx <= rx; dx++) {
                for (int dz = -rz; dz <= rz; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    boolean ring = Math.abs(dx) == rx || Math.abs(dz) == rz;
                    if (!ring) {
                        if (rand.nextInt(10) < 6) floorAt(x, z, floorBlock());
                        else floorAt(x, z, level.getBlockState(p.set(x, site.groundAt(x, z), z)));
                        continue;
                    }
                    boolean corner = Math.abs(dx) == rx && Math.abs(dz) == rz;
                    int h = corner ? maxH + 1 : rand.nextInt(maxH + 1);
                    boolean doorCell = (dx * door.getStepX() == rx || dz * door.getStepZ() == rz)
                            && Math.abs(dx * door.getStepZ() + dz * door.getStepX()) <= 0;
                    if (doorCell) h = 0;
                    column(x, z, floorY + h, true);
                }
            }
            for (int i = 0; i < 3 + rand.nextInt(3); i++) {
                rubble(cx - rx + 1 + rand.nextInt(2 * rx - 1), cz - rz + 1 + rand.nextInt(2 * rz - 1));
            }
            if (rand.nextInt(3) == 0) {
                chest(cx + rx - 1, cz - rz + 1, Direction.SOUTH);
            }
        }

        /** Ring of broken pillars around a worn platform with a small altar; a few drums lie where pillars fell. */
        void columns() {
            int count = 5 + rand.nextInt(3);
            double radius = 4.0;
            clearVegetation(R, 8);
            for (int dx = -R + 1; dx <= R - 1; dx++) {
                for (int dz = -R + 1; dz <= R - 1; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d <= radius + 0.5 && rand.nextInt(10) < 7) {
                        floorAt(cx + dx, cz + dz, d <= 1.5 ? pal.pillar : floorBlock());
                    }
                }
            }
            double off = rand.nextDouble() * Math.PI * 2;
            for (int i = 0; i < count; i++) {
                double a = off + i * (Math.PI * 2 / count);
                int px = cx + (int) Math.round(Math.cos(a) * radius);
                int pz = cz + (int) Math.round(Math.sin(a) * radius);
                int h = 1 + rand.nextInt(6);
                for (int y = site.groundAt(px, pz); y <= floorY + h; y++) {
                    set(px, y, pz, (y == floorY + h && h > 2 && rand.nextBoolean()) ? pal.pillar : wall());
                }
                tops.add(new BlockPos(px, floorY + h, pz));
                if (h <= 3 && rand.nextBoolean()) {
                    int fx = px + rand.nextInt(3) - 1;
                    int fz = pz + rand.nextInt(3) - 1;
                    rubble(fx, fz);
                }
            }
            // altar
            set(cx, floorY + 1, cz, pal.pillar);
            if (rand.nextBoolean()) set(cx, floorY + 2, cz, pal.slab);
            if (rand.nextInt(10) < 3) chest(cx + 1, cz, Direction.WEST);
        }

        /** Lone freestanding arch with one pillar usually shorter than the other and a half-collapsed lintel. */
        void arch() {
            boolean alongX = rand.nextBoolean();
            int span = 2;
            int h = 5;
            clearVegetation(span + 2, h + 2);
            boolean[] intact = new boolean[2];
            for (int side = -1; side <= 1; side += 2) {
                int px = alongX ? cx + side * span : cx;
                int pz = alongX ? cz : cz + side * span;
                int ph = (rand.nextInt(3) == 0) ? 2 + rand.nextInt(3) : h;
                for (int y = site.groundAt(px, pz); y <= floorY + ph; y++) {
                    set(px, y, pz, y >= floorY + ph - 1 && ph == h ? pal.pillar : wall());
                }
                tops.add(new BlockPos(px, floorY + ph, pz));
                if (ph == h) {
                    intact[(side + 1) / 2] = true;
                    // flared stair caps on the inner side
                    int ix = alongX ? px - side : px;
                    int iz = alongX ? pz : pz - side;
                    Direction face = alongX ? (side < 0 ? Direction.WEST : Direction.EAST) : (side < 0 ? Direction.NORTH : Direction.SOUTH);
                    set(ix, floorY + h, iz, pal.stairs.setValue(StairBlock.FACING, face));
                }
            }
            // lintel grows inward only from pillars that still stand, so it never hangs in the air
            for (int side = -1; side <= 1; side += 2) {
                if (!intact[(side + 1) / 2]) continue;
                for (int k = 1; k <= span; k++) {
                    int d = side * (span - k);
                    if (rand.nextInt(10) >= 7) break;
                    set(alongX ? cx + d : cx, floorY + h + 1, alongX ? cz : cz + d, wall());
                }
            }
            for (int i = 0; i < 3; i++) {
                rubble(cx + rand.nextInt(5) - 2, cz + rand.nextInt(5) - 2);
            }
            // a worn path stone or two under the arch
            for (int d = -1; d <= 1; d++) {
                int x = alongX ? cx + d : cx;
                int z = alongX ? cz : cz + d;
                if (rand.nextBoolean()) floorAt(x, z, floorBlock());
            }
        }

        /** Vines on the wet ruins, a dusting of snow on the cold ones. */
        void finish() {
            for (BlockPos top : tops) {
                if (pal.snow && level.getBlockState(p.set(top.getX(), top.getY() + 1, top.getZ())).isAir()) {
                    set(top.getX(), top.getY() + 1, top.getZ(), Blocks.SNOW.defaultBlockState());
                }
                if (pal.vines && rand.nextInt(2) == 0) {
                    Direction dir = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
                    int vx = top.getX() + dir.getStepX();
                    int vz = top.getZ() + dir.getStepZ();
                    BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(dir.getOpposite()), true);
                    int len = 1 + rand.nextInt(3);
                    for (int i = 0; i < len; i++) {
                        int vy = top.getY() - i;
                        if (!level.getBlockState(p.set(vx, vy, vz)).isAir()) break;
                        set(vx, vy, vz, vine);
                    }
                }
            }
        }
    }
}
