package com.ashfall.terrain.worldgen;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BaseCoralWallFanBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraftforge.fml.ModList;
import com.ashfall.terrain.TerraCorals;
import com.ashfall.terrain.TerraReefCorals;
import com.ashfall.terrain.TerraSeaBlocks;
import com.ashfall.terrain.block.CoralPlateBlock;
import com.ashfall.terrain.block.CoralPolypsBlock;
import com.ashfall.terrain.block.CoralSproutBlock;
import com.ashfall.terrain.block.CoralStemBlock;
import com.ashfall.terrain.block.TubeSpongeBlock;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Coral reefs of the warm oceans (own code) on the mounds of reef rock ({@link TerraOcean#reefRock}), with open sand between the mounds. On a reef many small
 * formations stand close together, each of one colour and all colours mixed ({@link ReefFormation}), and larger colonies between them. A colony is one body of
 * one colour: a dome, a bundle of tubes, a thicket, a stand of table corals or sea plumes, a rock with sponges or a bed of anemones; its branching corals are
 * trees of Dynamic Trees where that mod is installed ({@link CoralShape}). Wide shelves of coral grow out of the cliffs ({@link #shelves}). Lukewarm oceans have
 * few of them.
 *
 * <p>Reefs grow in water of at least {@link #MIN_REEF_DEPTH} blocks, thickest from about 12 to 30 blocks deep and thinning out towards 42, never in the shallows
 * along the shore, and nothing in them has less than {@link #MIN_WATER_ABOVE} blocks of water above it. The game's own coral feature needs only one block of water
 * and stood out of the shallows, so the {@code ashfall_terrain:no_vanilla_warm_ocean_corals} biome modifier takes it out; the reefs here grow the same corals instead.
 *
 * <p>Colonies cross chunk borders. Where they lie, their size and the shape of every coral follow from the seed and the ground alone ({@link Plan}); each chunk
 * sets what stands on its own columns, and a big coral belongs to the chunk of its foot. So the order of the chunks changes nothing, and far terrain shows the same.
 */
public final class TerraReef {

    private TerraReef() {}

    /** Blocks of water every reef block keeps above it: corals never touch or come near the surface. */
    static final int MIN_WATER_ABOVE = 3;
    /** Water blocks (sea floor to surface) a column needs before a reef starts on it. */
    static final int MIN_REEF_DEPTH = 7;
    /** Depth from which reefs thin out; none from 42 down (no light). */
    static final int REEF_FADE_DEPTH = 32;
    static final int MAX_REEF_DEPTH = 42;

    /** Side of the grid cells that hold one colony each, and how far a colony with its corals can reach from its middle. */
    static final int CELL = 11, REACH = 9;
    /** The tallest coral. */
    private static final int MAX_ROOM = 12;

    /**
     * 0..1: how likely a reef is at a column with this many water blocks over its floor. 0 in the shallows (below
     * {@link #MIN_REEF_DEPTH}), rising to 1 by 12 blocks, full down to {@link #REEF_FADE_DEPTH}, 0 at {@link #MAX_REEF_DEPTH}.
     */
    static float depthWeight(int depth) {
        if (depth < MIN_REEF_DEPTH || depth >= MAX_REEF_DEPTH) return 0.0f;
        float rise = smooth((depth - MIN_REEF_DEPTH + 1) / 6.0f);
        float fade = smooth((MAX_REEF_DEPTH - depth) / (float) (MAX_REEF_DEPTH - REEF_FADE_DEPTH));
        return Math.min(rise, fade);
    }

    private static float smooth(float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        return t * t * (3.0f - 2.0f * t);
    }

    /** Reef strength 0..1 at a column: reefs stand on the mounds of reef rock and nowhere else, thickest on their tops. */
    static float reefStrength(NoiseGenerator noise, int x, int z) {
        return smooth((TerraOcean.reefRock(noise, TerraSeabed.WARM, x, z) - 0.26f) / 0.22f);
    }

    // ------------------------------------------------------------------ colours

    /** One coral kind of the game: full block, plant, fan and wall fan. */
    record Coral(Block block, Block plant, Block fan, Block wallFan) {}

    /**
     * The colours of the reefs: the five corals of the game and Terra's ten ({@link TerraReefCorals}), all mixed. {@code species} is the big branching coral
     * that goes with a colour ({@link TerraCorals}; null: none) and {@code sponge} the sponges beside it.
     */
    enum Theme {
        LACE(null, TubeSpongeBlock.Colour.VIOLET), BUBBLE("pillar", TubeSpongeBlock.Colour.VIOLET), BRAIN("rose", TubeSpongeBlock.Colour.ROSE),
        FIRE("rose", TubeSpongeBlock.Colour.ROSE), SUN(null, TubeSpongeBlock.Colour.YELLOW), HORN("gold", TubeSpongeBlock.Colour.YELLOW),
        LETTUCE(null, TubeSpongeBlock.Colour.YELLOW), HAMMER(null, TubeSpongeBlock.Colour.VIOLET), TORCH("azure", TubeSpongeBlock.Colour.ROSE),
        TUBE("azure", TubeSpongeBlock.Colour.VIOLET), IVORY("staghorn", TubeSpongeBlock.Colour.YELLOW), FROGSPAWN(null, TubeSpongeBlock.Colour.VIOLET),
        // the dark ones come up half as often
        CACTUS(null, TubeSpongeBlock.Colour.YELLOW), LEATHER("staghorn", TubeSpongeBlock.Colour.ROSE), BLACK(null, TubeSpongeBlock.Colour.VIOLET);

        final String species;
        final TubeSpongeBlock.Colour sponge;

        Theme(String species, TubeSpongeBlock.Colour sponge) {
            this.species = species;
            this.sponge = sponge;
        }

        /** A colour for a number from 0 to 1. */
        static Theme pick(float r) {
            int bright = CACTUS.ordinal(), dark = values().length - bright;
            float at = r * (bright + dark * 0.5f);
            return values()[Math.min(values().length - 1, at < bright ? (int) at : bright + (int) ((at - bright) * 2.0f))];
        }

        Coral coral() {
            return switch (this) {
                case TUBE -> new Coral(Blocks.TUBE_CORAL_BLOCK, Blocks.TUBE_CORAL, Blocks.TUBE_CORAL_FAN, Blocks.TUBE_CORAL_WALL_FAN);
                case BRAIN -> new Coral(Blocks.BRAIN_CORAL_BLOCK, Blocks.BRAIN_CORAL, Blocks.BRAIN_CORAL_FAN, Blocks.BRAIN_CORAL_WALL_FAN);
                case BUBBLE -> new Coral(Blocks.BUBBLE_CORAL_BLOCK, Blocks.BUBBLE_CORAL, Blocks.BUBBLE_CORAL_FAN, Blocks.BUBBLE_CORAL_WALL_FAN);
                case FIRE -> new Coral(Blocks.FIRE_CORAL_BLOCK, Blocks.FIRE_CORAL, Blocks.FIRE_CORAL_FAN, Blocks.FIRE_CORAL_WALL_FAN);
                case HORN -> new Coral(Blocks.HORN_CORAL_BLOCK, Blocks.HORN_CORAL, Blocks.HORN_CORAL_FAN, Blocks.HORN_CORAL_WALL_FAN);
                default -> {
                    TerraReefCorals.Set own = TerraReefCorals.KINDS.get(name().toLowerCase(Locale.ROOT)).living();
                    yield new Coral(own.block().get(), own.plant().get(), own.fan().get(), own.wallFan().get());
                }
            };
        }
    }

    // ------------------------------------------------------------------ colonies

    enum Form { MOUND, TUBES, THICKET, TABLES, PLUMES, SPONGES, ANEMONES }

    /**
     * One colony: its middle, the first water block there, its radius, the height of its rock, and whether its rock and its
     * low corals are of the kind the game has (block, coral, fan) or of its big branching coral. */
    record Colony(int x, int z, int floor, float radius, int high, Form form, Theme theme, boolean blocks, long seed) {

        /** 0 in the middle, 1 at the wavy rim. */
        float at(int px, int pz) {
            int dx = px - this.x, dz = pz - this.z;
            if (dx == 0 && dz == 0) return 0.0f;
            double angle = Math.atan2(dz, dx), turn = (this.seed & 1023) * 0.00614;
            double rim = this.radius * (1.0 + 0.17 * Math.sin(angle * 3.0 + turn) + 0.13 * Math.sin(angle * 2.0 - turn));
            return (float) (Math.sqrt(dx * dx + dz * dz) / rim);
        }

        /** Blocks of coral rock on a column whose first water block is {@code ground}. */
        int rise(int px, int pz, int ground) {
            float t = at(px, pz);
            if (t > 1.0f || Math.abs(ground - this.floor) > 4) return 0;
            if (this.form == Form.TUBES) return tubes(px, pz, ground);
            int h = Math.round((float) Math.sqrt(1.0f - t * t) * this.high + (roll(1, px, 0, pz) - 0.5f) * 0.5f);
            return Math.max(0, Math.min(Math.min(h, this.high), this.floor + this.high - ground));
        }

        /** A bundle of thick upright tubes, no two beside each other of one height, the tallest in the middle. */
        private int tubes(int px, int pz, int ground) {
            int best = 0;
            for (int i = 0; i < 9; i++) {
                float away = i == 0 ? 0.0f : this.radius * (0.35f + 0.5f * roll(6, i, 0, 0)), angle = (this.seed & 1023) * 0.00614f + i * 0.7854f;
                float dx = this.x + away * (float) Math.cos(angle) - px, dz = this.z + away * (float) Math.sin(angle) - pz, thick = i % 3 == 0 ? 1.1f : 0.75f;
                if (dx * dx + dz * dz > thick * thick) continue;
                best = Math.max(best, Math.round(this.high * (i == 0 ? 1.0f : 0.25f + 0.65f * roll(7, i, 0, 0))));
            }
            return Math.max(0, Math.min(best, this.floor + this.high - ground));
        }

        /** 0..1, one number for each place and purpose. */
        float roll(int salt, int px, int py, int pz) {
            return (RandomSupport.mixStafford13(this.seed + salt * 0x632BE59BD9B4E019L ^ BlockPos.asLong(px, py, pz) * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24);
        }
    }

    /** A big coral: its species, its foot, and the blocks it grows into. */
    record Big(String coral, BlockPos foot, CoralShape shape) {}

    /** The colony of one grid cell, or null; {@code depth} gives the water blocks at a column, or 0 where no reef can be. */
    static Colony colony(NoiseGenerator noise, long worldSeed, int cellX, int cellZ, IntBinaryOperator depth, int seaLevel) {
        long seed = RandomSupport.mixStafford13(worldSeed ^ ChunkPos.asLong(cellX, cellZ) * 0x9E3779B97F4A7C15L ^ 0x5EEFL);
        RandomSource rand = new XoroshiroRandomSource(seed);
        int x = cellX * CELL + rand.nextInt(CELL), z = cellZ * CELL + rand.nextInt(CELL);
        float there = rand.nextFloat(), strength = reefStrength(noise, x, z) * 1.15f;
        if (there >= strength) return null;
        int deep = depth.applyAsInt(x, z);
        strength *= depthWeight(deep);
        if (there >= strength) return null;

        Theme theme = Theme.pick(rand.nextFloat());
        float r = rand.nextFloat();
        Form form = switch (theme) {
            case HORN -> r < 0.40f ? Form.PLUMES : r < 0.86f ? Form.MOUND : Form.SPONGES;
            case IVORY, LEATHER -> r < 0.42f ? Form.THICKET : r < 0.8f ? Form.TABLES : Form.MOUND;
            case TUBE, TORCH -> r < 0.44f ? Form.TUBES : r < 0.76f ? Form.THICKET : Form.MOUND;
            case BUBBLE -> r < 0.38f ? Form.TUBES : r < 0.88f ? Form.MOUND : Form.SPONGES;
            case BRAIN, FIRE -> r < 0.42f ? Form.MOUND : r < 0.87f ? Form.THICKET : Form.ANEMONES;
            default -> r < 0.36f ? Form.TUBES : r < 0.78f ? Form.MOUND : r < 0.90f ? Form.SPONGES : Form.ANEMONES;
        };
        float size = Math.min(1.0f, 0.6f + strength * 0.5f);
        float radius = size * switch (form) {
            case MOUND -> 2.3f + rand.nextFloat() * 2.1f;
            case TUBES -> 2.6f + rand.nextFloat() * 1.0f;
            case THICKET -> 2.8f + rand.nextFloat() * 2.0f;
            case TABLES -> 3.2f + rand.nextFloat() * 1.4f;
            case PLUMES -> 2.2f + rand.nextFloat() * 1.6f;
            case SPONGES -> 1.7f + rand.nextFloat() * 0.9f;
            case ANEMONES -> 1.8f + rand.nextFloat() * 1.0f;
        };
        int high = switch (form) {
            case MOUND -> 2 + rand.nextInt(radius > 3.2f ? 4 : 2);
            case TUBES -> 4 + rand.nextInt(6);
            case SPONGES -> 1 + rand.nextInt(2);
            case THICKET -> rand.nextInt(2);
            default -> 1;
        };
        boolean blocks = rand.nextFloat() < 0.6f || theme.species == null;
        return new Colony(x, z, seaLevel - deep + 1, radius, Math.max(0, Math.min(high, deep - MIN_REEF_DEPTH)), form, theme, blocks, seed);
    }

    /** Side of the grid cells that hold one formation each. */
    static final int FORMATION_CELL = 5;

    /** The formation that may grow in one grid cell ({@code go} counts the tries), or null. They stand on the mounds of reef rock and, thinning out, on the sand round them. */
    static ReefFormation formation(NoiseGenerator noise, long worldSeed, int cellX, int cellZ, int go, IntBinaryOperator depth, IntBinaryOperator ground, int seaLevel) {
        long seed = RandomSupport.mixStafford13(worldSeed ^ ChunkPos.asLong(cellX, cellZ) * 0x9E3779B97F4A7C15L ^ 0xC0A1L + go);
        RandomSource rand = new XoroshiroRandomSource(seed);
        // close, but not so close that they often meet: near the middles of the cells, every other row moved by half a cell
        int x = cellX * FORMATION_CELL + rand.nextInt(3) + (cellZ & 1) * 2, z = cellZ * FORMATION_CELL + rand.nextInt(3);
        float there = rand.nextFloat(), strength = 0.92f * smooth((TerraOcean.reefRock(noise, TerraSeabed.WARM, x, z) - 0.12f) / 0.24f);
        if (there >= strength) return null;
        int deep = depth.applyAsInt(x, z);
        if (there >= strength * depthWeight(deep)) return null;
        int y = ground.applyAsInt(x, z), room = seaLevel - y - MIN_WATER_ABOVE;
        if (room < ReefFormation.MIN_ROOM) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) { // not on a cliff, where the shelves are
            if (Math.abs(ground.applyAsInt(x + 3 * d.getStepX(), z + 3 * d.getStepZ()) - y) > 4) return null;
        }
        return new ReefFormation(seed, new BlockPos(x, y, z), room, ground);
    }

    /** What stands in and around one chunk. Pure: {@code ground} is the first water block over the bare terrain of a column. */
    static final class Plan {
        final List<Colony> colonies = new ArrayList<>();
        final List<Big> corals = new ArrayList<>();
        /** the formations that stand in the chunk or reach into it */
        final List<ReefFormation> formations = new ArrayList<>();
        /** every block of the big corals and of the polyps on them, and the columns under them */
        final LongSet taken = new LongOpenHashSet(), shaded = new LongOpenHashSet();
        private final IntBinaryOperator ground;
        /** How far round the chunk the colonies matter: one can be in the way of a formation that is in the way of another which reaches into the chunk. */
        private static final int SIGHT = 3 * ReefFormation.REACH + 2 + ReefFormation.REACH + REACH + 1;

        Plan(NoiseGenerator noise, long worldSeed, ChunkPos chunk, IntBinaryOperator depth, IntBinaryOperator ground, int seaLevel) {
            this.ground = ground;
            // the colonies that reach into the chunk, those whose corals could meet theirs, and those that could crowd out one of them
            int around = SIGHT + CELL + 2;
            int x0 = Math.floorDiv(chunk.getMinBlockX() - around, CELL) - 1, x1 = Math.floorDiv(chunk.getMaxBlockX() + around, CELL) + 1;
            int z0 = Math.floorDiv(chunk.getMinBlockZ() - around, CELL) - 1, z1 = Math.floorDiv(chunk.getMaxBlockZ() + around, CELL) + 1;
            List<Colony> all = new ArrayList<>(), near = new ArrayList<>();
            for (int cx = x0; cx <= x1; cx++) {
                for (int cz = z0; cz <= z1; cz++) {
                    Colony c = colony(noise, worldSeed, cx, cz, depth, seaLevel);
                    if (c != null) all.add(c);
                }
            }
            for (Colony c : all) {
                if (!within(c, chunk, SIGHT)) continue;
                boolean crowded = false; // the stronger of two that would run into each other stays
                for (Colony o : all) {
                    double apart = (c.radius + o.radius) * 1.05 + 0.8;
                    if (o.seed > c.seed && (c.x - o.x) * (c.x - o.x) + (c.z - o.z) * (c.z - o.z) < apart * apart) crowded = true;
                }
                if (crowded) continue;
                near.add(c);
                if (within(c, chunk, REACH)) this.colonies.add(c);
            }
            List<List<Growth>> grown = new ArrayList<>();
            for (Colony c : near) grown.add(corals(c, worldSeed, seaLevel));
            for (int i = 0; i < near.size(); i++) {
                if (!within(near.get(i), chunk, REACH)) continue;
                for (Growth g : grown.get(i)) {
                    boolean free = true; // corals of two colonies never grow into each other: the one of the stronger colony stands
                    for (int k = 0; k < near.size() && free; k++) {
                        if (near.get(k).seed <= near.get(i).seed) continue;
                        for (Growth o : grown.get(k)) free &= !g.touches(o);
                    }
                    if (!free) continue;
                    this.corals.add(g.big);
                    for (long p : g.blocks) {
                        this.taken.add(p);
                        this.shaded.add(ChunkPos.asLong(BlockPos.getX(p), BlockPos.getZ(p)));
                    }
                }
            }
            formations(noise, worldSeed, chunk, depth, seaLevel, near, grown);
        }

        /** The formations between the colonies: one that would run into a colony does not grow, and of two that would grow into each other the stronger stands. */
        private void formations(NoiseGenerator noise, long worldSeed, ChunkPos chunk, IntBinaryOperator depth, int seaLevel, List<Colony> near, List<List<Growth>> grown) {
            int reach = ReefFormation.REACH, minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
            List<ReefFormation> all = new ArrayList<>();
            for (int cx = Math.floorDiv(minX - 3 * reach, FORMATION_CELL); cx <= Math.floorDiv(minX + 15 + 3 * reach, FORMATION_CELL); cx++) {
                for (int cz = Math.floorDiv(minZ - 3 * reach, FORMATION_CELL); cz <= Math.floorDiv(minZ + 15 + 3 * reach, FORMATION_CELL); cz++) {
                    for (int go = 0; go < 3; go++) { // where a colony is in the way, another shape at another spot of the cell may fit
                        ReefFormation f = formation(noise, worldSeed, cx, cz, go, depth, this.ground, seaLevel);
                        if (f == null || !within(f.foot, chunk, 3 * reach + 2)) break;
                        if (!free(f, near, grown)) continue;
                        all.add(f);
                        break;
                    }
                }
            }
            for (ReefFormation f : all) {
                if (!within(f.foot, chunk, reach)) continue;
                boolean stands = true;
                for (ReefFormation o : all) stands &= o.seed <= f.seed || !f.meets(o);
                if (stands) this.formations.add(f);
            }
            for (ReefFormation f : this.formations) {
                for (ReefFormation o : all) if (o != f) f.giveWay(o);
                for (long p : f.body) shade(p);
                for (long p : f.dress.keySet()) shade(p);
            }
        }

        /** Nothing grows on the ground right under a coral; under a high arm there is room for grass. */
        private void shade(long p) {
            int x = BlockPos.getX(p), z = BlockPos.getZ(p);
            if (BlockPos.getY(p) < this.ground.applyAsInt(x, z) + 3) this.shaded.add(ChunkPos.asLong(x, z));
        }

        /** Whether a formation has room between the colonies; what would grow on it against them is left out. */
        private static boolean free(ReefFormation f, List<Colony> near, List<List<Growth>> grown) {
            for (int i = 0; i < near.size(); i++) {
                Colony c = near.get(i);
                int dx = c.x - f.foot.getX(), dz = c.z - f.foot.getZ(), reach = REACH + ReefFormation.REACH + 1;
                if (Math.abs(dx) > reach || Math.abs(dz) > reach) continue;
                for (long p : f.body) if (blocked(p, c, grown.get(i))) return false;
                List<Growth> corals = grown.get(i);
                f.dress.keySet().removeIf((long p) -> blocked(p, c, corals));
            }
            return true;
        }

        private static boolean blocked(long p, Colony c, List<Growth> corals) {
            int x = BlockPos.getX(p), z = BlockPos.getZ(p);
            if (c.at(x, z) <= 1.0f) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) if (c.at(x + d.getStepX(), z + d.getStepZ()) <= 1.0f) return true;
            for (Growth g : corals) {
                if (g.blocks.contains(p)) return true;
                for (Direction d : Direction.values()) if (g.blocks.contains(BlockPos.offset(p, d))) return true;
            }
            return false;
        }

        private static boolean within(BlockPos p, ChunkPos chunk, int reach) {
            return p.getX() >= chunk.getMinBlockX() - reach && p.getX() <= chunk.getMaxBlockX() + reach && p.getZ() >= chunk.getMinBlockZ() - reach && p.getZ() <= chunk.getMaxBlockZ() + reach;
        }

        private static boolean within(Colony c, ChunkPos chunk, int reach) {
            return c.x >= chunk.getMinBlockX() - reach && c.x <= chunk.getMaxBlockX() + reach && c.z >= chunk.getMinBlockZ() - reach && c.z <= chunk.getMaxBlockZ() + reach;
        }

        /** A big coral with all the blocks it fills. */
        private record Growth(Big big, LongSet blocks) {

            boolean touches(Growth o) {
                if (Math.abs(this.big.foot.getX() - o.big.foot.getX()) > REACH + 2 || Math.abs(this.big.foot.getZ() - o.big.foot.getZ()) > REACH + 2) return false;
                for (long p : this.blocks) {
                    if (o.blocks.contains(p)) return true;
                    for (Direction d : Direction.values()) if (o.blocks.contains(BlockPos.offset(p, d))) return true;
                }
                return false;
            }
        }

        private List<Growth> corals(Colony c, long worldSeed, int seaLevel) {
            List<Growth> grown = new ArrayList<>();
            RandomSource rand = new XoroshiroRandomSource(c.seed ^ 0x3C0L);
            int count = c.theme.species == null && c.form != Form.TABLES ? 0 : switch (c.form) {
                case MOUND -> rand.nextFloat() < 0.25f ? 1 : 0;
                case THICKET -> c.radius > 3.6f ? 3 : 2;
                case TABLES -> 2 + rand.nextInt(2);
                case PLUMES -> 2 + rand.nextInt(3);
                default -> 0;
            };
            float turn = rand.nextFloat() * 6.283f;
            for (int i = 0; i < count; i++) {
                float away = i == 0 ? c.form == Form.MOUND ? 0.0f : 1.0f : c.radius * 0.85f, angle = turn + i * 6.283f / Math.max(2, count);
                int x = c.x + Math.round(away * (float) Math.cos(angle)), z = c.z + Math.round(away * (float) Math.sin(angle));
                int ground = this.ground.applyAsInt(x, z);
                if (Math.abs(ground - c.floor) > 4) continue;
                BlockPos foot = new BlockPos(x, ground + c.rise(x, z, ground), z);
                int room = Math.min(MAX_ROOM, seaLevel - foot.getY() - MIN_WATER_ABOVE); // one block of it for the polyps on the tips
                if (room < 3) continue;
                String coral = c.form == Form.TABLES ? "plate" : c.theme.species;
                CoralShape shape = CoralShape.at(CoralShape.Kind.of(coral), worldSeed, foot, room);
                LongSet mine = new LongOpenHashSet();
                shape.blocks().forEach(p -> mine.add(foot.offset(p).asLong()));
                Growth growth = new Growth(new Big(coral, foot, shape), mine);
                if (grown.stream().noneMatch(growth::touches)) grown.add(growth);
            }
            return grown;
        }

        Colony colonyAt(int x, int z) {
            for (Colony c : this.colonies) {
                if (c.at(x, z) <= 1.0f) return c;
            }
            return null;
        }

        /** Whether a column belongs to the reef and not to the plants between the colonies. */
        boolean covers(int x, int z) {
            return this.shaded.contains(ChunkPos.asLong(x, z)) || colonyAt(x, z) != null;
        }

        /** The first block over the ground and the coral rock on it. */
        int top(int x, int z) {
            int ground = this.ground.applyAsInt(x, z);
            Colony c = colonyAt(x, z);
            return c == null ? ground : ground + c.rise(x, z, ground);
        }
    }

    // ------------------------------------------------------------------ setting the blocks

    /** Grows the reefs of a chunk; the plan tells the other sea life which columns are taken. */
    static Plan populateChunk(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, int seaLevel) {
        NoiseGenerator noise = biomes.getTerrainNoise();
        IntBinaryOperator depth = (x, z) -> reefDepth(biomes, x, z, seaLevel);
        Plan plan = new Plan(noise, level.getSeed(), chunk, depth, (x, z) -> biomes.heightAt(x, z, seaLevel) + 1, seaLevel);
        shelves(level, chunk, biomes, noise, seaLevel);
        for (ReefFormation f : plan.formations) {
            if (new ChunkPos(f.foot).equals(chunk)) build(level, f);
        }
        if (plan.colonies.isEmpty()) return plan;
        int[] tops = new int[18 * 18];
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        for (int i = 0; i < tops.length; i++) tops[i] = plan.top(minX - 1 + i % 18, minZ - 1 + i / 18);
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                Colony c = plan.colonyAt(x, z);
                if (c != null) column(level, plan, c, x, z);
                sides(level, plan, tops, minX, minZ, x, z);
            }
        }
        for (Big big : plan.corals) {
            BlockPos bed = big.foot.below(); // a sea cave may have opened there
            if (new ChunkPos(big.foot).equals(chunk) && level.getBlockState(bed).isFaceSturdy(level, bed, Direction.UP)) plant(level, level.getSeed(), big.foot, big.coral, true);
        }
        return plan;
    }

    /** Sets a formation. The plan has seen to the water over it and that nothing else grows there. */
    private static void build(WorldGenLevel level, ReefFormation f) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        pos.set(f.foot).move(Direction.DOWN);
        BlockState bed = level.getBlockState(pos); // a sea cave may have opened there
        if (!bed.isFaceSturdy(level, pos, Direction.UP) || bed.is(Blocks.MAGMA_BLOCK)) return;
        BlockState block = f.theme.coral().block().defaultBlockState();
        for (long p : f.body) {
            if (canWrite(level, pos.set(p)) && level.getBlockState(pos).is(Blocks.WATER)) level.setBlock(pos, block, 2);
        }
        f.dress.forEach((p, dressing) -> {
            if (!canWrite(level, pos.set(p)) || !level.getBlockState(pos).is(Blocks.WATER)) return;
            Coral coral = dressing.theme().coral();
            BlockState state = switch (dressing.what()) {
                case CORAL -> waterlogged(coral.plant());
                case FAN -> waterlogged(coral.fan());
                case WALL_FAN -> waterlogged(coral.wallFan()).setValue(BaseCoralWallFanBlock.FACING, dressing.facing());
                case PICKLES -> waterlogged(Blocks.SEA_PICKLE).setValue(SeaPickleBlock.PICKLES, dressing.count());
            };
            if (state.canSurvive(level, pos)) level.setBlock(pos, state, 2);
        });
    }

    /** Whether a place belongs to a warm or a lukewarm sea. */
    private static boolean warm(TerraBiomeSource biomes, int x, int z) {
        String path = TerraColumns.biomeId(biomes.getBiomeAtBlock(x, z));
        return path.contains("warm") && path.contains("ocean");
    }

    /** Water blocks over the floor where a reef can grow; 0 elsewhere. In lukewarm seas only on their few outcrops of reef rock. */
    private static int reefDepth(TerraBiomeSource biomes, int x, int z, int seaLevel) {
        if (!warm(biomes, x, z)) return 0;
        int kind = TerraSeabed.kind((float) biomes.climateAt(x, z)[0]);
        if (kind > TerraSeabed.WARM && TerraOcean.reefRock(biomes.getTerrainNoise(), kind, x, z) < 0.3f) return 0;
        return seaLevel - biomes.heightAt(x, z, seaLevel);
    }

    private static void column(WorldGenLevel level, Plan plan, Colony c, int x, int z) {
        int ground = plan.ground.applyAsInt(x, z);
        if (Math.abs(ground - c.floor) > 4) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, ground - 1, z);
        BlockState bed = level.getBlockState(pos);
        if (!bed.isFaceSturdy(level, pos, Direction.UP) || bed.is(Blocks.MAGMA_BLOCK) || !level.getFluidState(pos.move(Direction.UP)).is(FluidTags.WATER)) return;
        float t = c.at(x, z);
        int rise = c.rise(x, z, ground);
        BlockState rubble = TerraSeabed.rubble(), skin = rock(c);
        if (rise == 0 && c.roll(2, x, 0, z) < 0.8f - t * 0.6f) level.setBlock(pos.set(x, ground - 1, z), rubble, 2); // broken coral lies round the foot
        for (int i = 0; i < rise; i++) {
            boolean living = c.form != Form.SPONGES && c.form != Form.ANEMONES || c.roll(3, x, ground + i, z) < 0.3f; // one body, one colour
            if (!put(level, pos.set(x, ground + i, z), living ? skin : rubble)) return;
        }
        pos.set(x, ground + rise, z);
        if (!plan.taken.contains(pos.asLong())) cover(level, c, pos, t);
    }

    private static BlockState rock(Colony c) {
        if (c.blocks) return c.theme.coral().block().defaultBlockState();
        return TerraCorals.byName(c.theme.species).block().get().defaultBlockState();
    }

    /** What grows on the top of one column of a colony. */
    private static void cover(WorldGenLevel level, Colony c, BlockPos pos, float t) {
        int x = pos.getX(), z = pos.getZ();
        float r = c.roll(4, x, 0, z);
        // a cluster of sponges in the colour of the colony leans against the foot of some mounds
        boolean sponges = c.form == Form.SPONGES || (c.form == Form.MOUND || c.form == Form.PLUMES) && (c.seed >>> 12 & 7) < 3 && beside(c, x, z, 20, 0.85f, 1.7f);
        if (sponges) {
            if (r < (c.form == Form.SPONGES ? 0.72f - t * 0.3f : 0.85f)) {
                put(level, pos, TerraSeaBlocks.TUBE_SPONGE.get().defaultBlockState().setValue(TubeSpongeBlock.COLOUR, c.theme.sponge));
            } else if (c.form == Form.SPONGES && r > 0.94f) {
                put(level, pos, TerraSeaBlocks.BARREL_SPONGE.get().defaultBlockState());
            }
            return;
        }
        if (c.form == Form.ANEMONES) {
            if (r < 0.85f - t * 0.4f) put(level, pos, ((c.seed & 4096) == 0 ? TerraCorals.ANEMONE_MAGENTA : TerraCorals.ANEMONE_TEAL).get().defaultBlockState());
            else if (t > 0.6f && r > 0.7f) put(level, pos, TerraCorals.REEF_FERN.get().defaultBlockState());
            return;
        }
        // sea pickles only ever as one small group on the living rock
        if (c.blocks && c.form == Form.MOUND && (c.seed >>> 16 & 3) == 0 && beside(c, x, z, 26, 0.45f, 1.1f)) {
            put(level, pos, Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 2 + (int) (r * 3.0f)).setValue(SeaPickleBlock.WATERLOGGED, true));
            return;
        }
        float dense = switch (c.form) {
            case MOUND -> 0.34f;
            case TUBES -> 0.22f;
            case THICKET -> 0.80f - t * 0.35f;
            case PLUMES -> 0.42f - t * 0.2f;
            default -> 0.34f - t * 0.2f;
        };
        if (r < dense) put(level, pos, low(c, Direction.UP, x, pos.getY(), z));
    }

    /** Whether a column lies in a small patch of a colony that is chosen by some bits of its seed. */
    private static boolean beside(Colony c, int x, int z, int bits, float away, float radius) {
        double angle = (c.seed >>> bits & 63) * 0.09817;
        double dx = x - c.x - Math.cos(angle) * c.radius * away, dz = z - c.z - Math.sin(angle) * c.radius * away;
        return dx * dx + dz * dz <= radius * radius;
    }

    /** One low coral of a colony, on the ground or on the side of a rock. */
    private static BlockState low(Colony c, Direction facing, int x, int y, int z) {
        return low(c.theme, c.blocks, facing, c.roll(5, x, y, z));
    }

    private static BlockState low(Theme theme, boolean blocks, Direction facing, float roll) {
        if (blocks) {
            Coral coral = theme.coral();
            if (facing != Direction.UP) return waterlogged(coral.wallFan()).setValue(BaseCoralWallFanBlock.FACING, facing);
            return waterlogged(roll < 0.7f ? coral.plant() : coral.fan());
        }
        return TerraCorals.byName(theme.species).polyps().get().defaultBlockState().setValue(CoralPolypsBlock.FACING, facing).setValue(CoralPolypsBlock.TURNED, roll < 0.5f);
    }

    /** Corals on the flanks of the colony beside a column. */
    private static void sides(WorldGenLevel level, Plan plan, int[] tops, int minX, int minZ, int x, int z) {
        int here = tops[(z - minZ + 1) * 18 + x - minX + 1];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ(), wall = tops[(nz - minZ + 1) * 18 + nx - minX + 1];
            if (wall <= here) continue;
            Colony c = plan.colonyAt(nx, nz);
            if (c == null || c.form == Form.SPONGES || c.form == Form.ANEMONES) continue;
            for (int y = here; y < wall; y++) {
                long roll = RandomSupport.mixStafford13(level.getSeed() ^ BlockPos.asLong(x, y, z) * 0x9E3779B97F4A7C15L + d.ordinal());
                if ((roll >>> 40) / (float) (1 << 24) >= 0.16f) continue;
                pos.set(x, y, z);
                if (!plan.taken.contains(pos.asLong()) && level.getBlockState(pos).is(Blocks.WATER)) put(level, pos, low(c, d.getOpposite(), x, y, z));
            }
        }
    }

    // ------------------------------------------------------------------ shelves on the cliffs

    /** Side of the grid cells that hold one shelf coral each, and how far one reaches. */
    private static final int SHELF_CELL = 8, SHELF_REACH = 6;

    /**
     * Wide flat shelves of coral that grow out of the walls of cliffs and pillars, a few above each other and all of one colour, on some walls and not on others.
     * Pure like the colonies: every chunk works out the shelves around it from the terrain and sets its own part of them.
     */
    private static void shelves(WorldGenLevel level, ChunkPos chunk, TerraBiomeSource biomes, NoiseGenerator noise, int seaLevel) {
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = Math.floorDiv(minX - SHELF_REACH, SHELF_CELL); cx <= Math.floorDiv(minX + 15 + SHELF_REACH, SHELF_CELL); cx++) {
            for (int cz = Math.floorDiv(minZ - SHELF_REACH, SHELF_CELL); cz <= Math.floorDiv(minZ + 15 + SHELF_REACH, SHELF_CELL); cz++) {
                long seed = RandomSupport.mixStafford13(level.getSeed() ^ ChunkPos.asLong(cx, cz) * 0x9E3779B97F4A7C15L ^ 0x5E1FL);
                RandomSource rand = new XoroshiroRandomSource(seed);
                int x = cx * SHELF_CELL + rand.nextInt(SHELF_CELL), z = cz * SHELF_CELL + rand.nextInt(SHELF_CELL);
                if (noise.noise2(x / 120.0f + 401.0f, z / 120.0f - 87.0f) < -0.05f) continue;
                int top = biomes.heightAt(x, z, seaLevel), low = top;
                for (Direction d : Direction.Plane.HORIZONTAL) low = Math.min(low, biomes.heightAt(x + 3 * d.getStepX(), z + 3 * d.getStepZ(), seaLevel));
                if (top - low < 7 || !warm(biomes, x, z)) continue;
                Theme theme = Theme.pick(rand.nextFloat());
                BlockState body = theme.coral().block().defaultBlockState();
                int count = top - low > 13 && rand.nextBoolean() ? 2 : 1;
                for (int k = 0; k < count; k++) {
                    int y = low + 3 + rand.nextInt(Math.max(1, top - low - 3));
                    float radius = 2.4f + rand.nextFloat() * 2.2f, turn = rand.nextFloat() * 6.283f;
                    if (seaLevel - y < MIN_REEF_DEPTH || seaLevel - y > MAX_REEF_DEPTH + 6) continue;
                    for (int px = Math.max(minX, x - SHELF_REACH); px <= Math.min(minX + 15, x + SHELF_REACH); px++) {
                        for (int pz = Math.max(minZ, z - SHELF_REACH); pz <= Math.min(minZ + 15, z + SHELF_REACH); pz++) {
                            double away = Math.sqrt((px - x) * (px - x) + (pz - z) * (pz - z)), rim = radius + 0.5 * Math.sin(Math.atan2(pz - z, px - x) * 3.0 + turn);
                            if (away > rim || biomes.heightAt(px, pz, seaLevel) >= y || !put(level, pos.set(px, y, pz), body)) continue;
                            if (away < rim - 1.7) put(level, pos.set(px, y - 1, pz), body); // thicker where it holds on to the rock
                            float r = (RandomSupport.mixStafford13(seed + BlockPos.asLong(px, y, pz) * 0x9E3779B97F4A7C15L) >>> 40) / (float) (1 << 24);
                            if (r < 0.30f) put(level, pos.set(px, y + 1, pz), low(theme, true, Direction.UP, r / 0.30f));
                        }
                    }
                }
            }
        }
    }

    private static boolean canWrite(LevelAccessor level, BlockPos p) {
        return level instanceof WorldGenLevel wg ? wg.ensureCanWrite(p) : level.hasChunkAt(p);
    }

    /** True when the {@code n} blocks above {@code p} all hold water (open water or a waterlogged plant or coral). */
    private static boolean waterAbove(LevelAccessor level, BlockPos p, int n) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos().set(p);
        for (int k = 0; k < n; k++) {
            if (!level.getFluidState(q.move(Direction.UP)).is(FluidTags.WATER)) return false;
        }
        return true;
    }

    /** Places a reef block in open water that keeps at least {@link #MIN_WATER_ABOVE} blocks of water over it. */
    private static boolean put(LevelAccessor level, BlockPos p, BlockState s) {
        if (!canWrite(level, p) || !level.getBlockState(p).is(Blocks.WATER) || !waterAbove(level, p, MIN_WATER_ABOVE)) return false;
        level.setBlock(p, s, 2);
        return true;
    }

    private static BlockState waterlogged(Block b) {
        BlockState s = b.defaultBlockState();
        return s.hasProperty(BlockStateProperties.WATERLOGGED) ? s.setValue(BlockStateProperties.WATERLOGGED, true) : s;
    }

    // ------------------------------------------------------------------ the big corals

    /** Whether a coral may grow into a block: open water, a young coral or loose polyps, with enough water above. */
    public static boolean open(LevelAccessor level, BlockPos pos) {
        if (!canWrite(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        return (state.is(Blocks.WATER) && state.getFluidState().isSource() || state.getBlock() instanceof CoralSproutBlock || state.getBlock() instanceof CoralPolypsBlock)
                && waterAbove(level, pos, MIN_WATER_ABOVE);
    }

    /** How high a coral with its foot here can grow, up to {@code max}: the water over it less what stays free above every coral and one block for the polyps on its tips. */
    public static int room(LevelAccessor level, BlockPos foot, int max) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos().set(foot);
        int water = 0;
        while (water <= max + MIN_WATER_ABOVE && level.getFluidState(p).is(FluidTags.WATER)) {
            water++;
            p.move(Direction.UP);
        }
        return water - MIN_WATER_ABOVE - 1;
    }

    /** Sets a big coral, full grown or as the first twig of one. */
    private static boolean plant(LevelAccessor level, long seed, BlockPos foot, String coral, boolean grown) {
        if (ModList.get() != null && ModList.get().isLoaded("dynamictrees")) return com.ashfall.terrain.compat.dt.CoralTrees.plant(level, seed, foot, coral, grown);
        return stems(level, seed, foot, coral);
    }

    /** Without Dynamic Trees: the same shape at once, out of the plain coral branches that can be built with. */
    private static boolean stems(LevelAccessor level, long seed, BlockPos foot, String coral) {
        int room = room(level, foot, MAX_ROOM);
        if (room < 3) return false;
        TerraCorals.Species species = TerraCorals.byName(coral);
        CoralShape shape = CoralShape.at(CoralShape.Kind.of(coral), seed, foot, room);
        boolean[] there = new boolean[shape.nodes.size()];
        for (int i = 0; i < there.length; i++) {
            CoralShape.Node node = shape.nodes.get(i);
            BlockPos pos = foot.offset(node.at());
            there[i] = (i == 0 || there[node.parent()]) && open(level, pos);
            if (there[i]) {
                level.setBlock(pos, species.stem().get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, node.from().getAxis()).setValue(CoralStemBlock.WATERLOGGED, true), 2);
            }
        }
        dress(level, foot, shape, there, species);
        return there[0];
    }

    /** The polyps and plates on the grown branches of a coral. */
    public static void dress(LevelAccessor level, BlockPos foot, CoralShape shape, boolean[] there, TerraCorals.Species species) {
        if (species.polyps() != null) {
            shape.tufts(there).forEach((at, tuft) -> {
                BlockPos pos = foot.offset(at);
                if (open(level, pos)) {
                    level.setBlock(pos, species.polyps().get().defaultBlockState().setValue(CoralPolypsBlock.FACING, tuft.facing()).setValue(CoralPolypsBlock.TURNED, tuft.turned()), 2);
                }
            });
        }
        shape.plates.forEach((at, held) -> {
            BlockPos pos = foot.offset(at);
            if (level.getBlockState(pos).is(TerraCorals.TABLE.get()) || !open(level, pos)) return;
            BlockState state = TerraCorals.TABLE.get().defaultBlockState().setValue(CoralPlateBlock.HELD, held).setValue(CoralPlateBlock.WATERLOGGED, true);
            if (!state.canSurvive(level, pos)) return;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos beside = pos.relative(d);
                BlockState other = level.getBlockState(beside);
                if (!other.is(TerraCorals.TABLE.get())) continue;
                state = state.setValue(CoralPlateBlock.JOINED.get(d), true);
                level.setBlock(beside, other.setValue(CoralPlateBlock.JOINED.get(d.getOpposite()), true), 2);
            }
            level.setBlock(pos, state, 2);
        });
    }

    /**
     * Called by a fully grown sprout: it takes root and goes on as a coral of its species, which keeps {@link #MIN_WATER_ABOVE} blocks of water over its top
     * like the generated ones. In shallow water a sprout stays a sprout.
     */
    public static boolean growCoralTree(ServerLevel level, BlockPos pos, TerraCorals.Species species) {
        return species != null && plant(level, level.getSeed(), pos, species.name(), false);
    }
}
