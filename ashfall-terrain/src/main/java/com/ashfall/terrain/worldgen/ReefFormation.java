package com.ashfall.terrain.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import com.ashfall.terrain.worldgen.TerraReef.Theme;

/**
 * One formation of coral blocks, 2 to 9 blocks high and all of one colour: a group of columns, a claw or a tree with bent arms, a mound, a table or an arch, with
 * corals, fans and sea pickles of every colour on it. They stand close together on the reefs, between the larger colonies of {@link TerraReef}.
 *
 * <p>Pure: the shape follows from the seed of its place, the water over it and the ground alone, so every chunk that sees a formation knows all of it.
 */
final class ReefFormation {

    /** How far a formation reaches sideways from its foot, with everything that grows on it. */
    static final int REACH = 5;
    /** The tallest ones; {@link #MIN_ROOM} is the least room for one. */
    static final int MAX_ROOM = 9, MIN_ROOM = 2;

    enum Shape { COLUMNS, CLAW, TREE, MOUND, TABLE, ARCH }

    enum Dress { CORAL, FAN, WALL_FAN, PICKLES }

    /** Something on a formation; {@code facing} is away from the block that holds it, {@code count} the number of sea pickles. */
    record Dressing(Dress what, Theme theme, Direction facing, int count) {}

    final BlockPos foot;
    final long seed;
    final Theme theme;
    final Shape shape;
    /** the coral blocks, each with a neighbour that was there before it or on the ground */
    final LongLinkedOpenHashSet body = new LongLinkedOpenHashSet();
    final Long2ObjectLinkedOpenHashMap<Dressing> dress = new Long2ObjectLinkedOpenHashMap<>();
    /** where things grew before {@link #giveWay} took some off */
    private final LongOpenHashSet grown;
    private final int room;
    private final IntBinaryOperator ground;

    /** {@code foot} is the first water block over the ground, {@code room} the blocks from there that the coral blocks may fill (what grows on them needs one more). */
    ReefFormation(long seed, BlockPos foot, int room, IntBinaryOperator ground) {
        this.foot = foot;
        this.seed = seed;
        this.room = Math.min(room, MAX_ROOM);
        this.ground = ground;
        RandomSource rand = new XoroshiroRandomSource(seed ^ 0xF0A7L);
        this.theme = Theme.pick(rand.nextFloat());
        this.shape = pick(rand.nextFloat(), this.room);
        switch (this.shape) {
            case COLUMNS -> columns(rand);
            case CLAW -> claw(rand);
            case TREE -> tree(rand);
            case MOUND -> mound(rand);
            case TABLE -> table(rand);
            case ARCH -> arch(rand);
        }
        dress(rand);
        this.grown = new LongOpenHashSet(this.dress.keySet());
    }

    private static Shape pick(float r, int room) {
        if (room < 4) return r < 0.6f ? Shape.MOUND : Shape.COLUMNS;
        return r < 0.27f ? Shape.COLUMNS : r < 0.52f ? Shape.CLAW : r < 0.71f ? Shape.TREE : r < 0.85f ? Shape.MOUND : r < 0.95f ? Shape.TABLE : Shape.ARCH;
    }

    // ------------------------------------------------------------------ the shapes

    /** Adds a block, given from the foot, unless it lies in the ground or too high. */
    private void add(int dx, int dy, int dz) {
        if (dy >= this.room || Math.max(Math.abs(dx), Math.abs(dz)) >= REACH) return;
        int x = this.foot.getX() + dx, y = this.foot.getY() + dy, z = this.foot.getZ() + dz;
        if (y >= this.ground.applyAsInt(x, z)) this.body.add(BlockPos.asLong(x, y, z));
    }

    /** A column from the ground up to {@code high} blocks over the foot. */
    private void column(int dx, int dz, int high) {
        int from = this.ground.applyAsInt(this.foot.getX() + dx, this.foot.getZ() + dz) - this.foot.getY();
        if (from < -5) return;
        for (int y = from; y < high; y++) add(dx, y, dz);
    }

    /** Columns side by side: a tall one, now and then two blocks thick, and lower ones leaning on it. */
    private void columns(RandomSource rand) {
        int high = 3 + rand.nextInt(6);
        boolean thick = rand.nextFloat() < 0.35f;
        for (int i = 0; i < (thick ? 4 : 1); i++) column(i & 1, i >> 1, Math.min(this.room, high) - (i == 3 ? 1 : 0));
        int more = 1 + rand.nextInt(3), turn = rand.nextInt(4);
        for (int i = 0; i < more; i++) {
            Direction d = Direction.from2DDataValue(turn + i);
            boolean far = thick && (d.getStepX() > 0 || d.getStepZ() > 0);
            column(d.getStepX() * (far ? 2 : 1), d.getStepZ() * (far ? 2 : 1), Math.max(1, Math.round(Math.min(this.room, high) * (0.25f + 0.5f * rand.nextFloat()))));
        }
    }

    /** A short foot with two or three bent fingers. */
    private void claw(RandomSource rand) {
        int foot = 1 + rand.nextInt(2), turn = rand.nextInt(4), arms = 2 + rand.nextInt(2);
        column(0, 0, foot);
        for (int i = 0; i < arms; i++) arm(rand, Direction.from2DDataValue(turn + i), foot - 1, 1 + rand.nextInt(2), 2 + rand.nextInt(3));
        if (rand.nextBoolean()) column(0, 0, foot + 1 + rand.nextInt(3));
    }

    /** A trunk with branches to three or four sides, the middle one the tallest. */
    private void tree(RandomSource rand) {
        int trunk = 2 + rand.nextInt(Math.max(1, Math.min(3, this.room - 3))), turn = rand.nextInt(4), arms = 3 + rand.nextInt(2);
        column(0, 0, trunk + 1 + rand.nextInt(3));
        for (int i = 0; i < arms; i++) arm(rand, Direction.from2DDataValue(turn + i), trunk - rand.nextInt(2), 1 + rand.nextInt(2), 1 + rand.nextInt(2));
    }

    /** Out from the middle, then up, and sometimes out and up once more; always over at least one block that touches the last. */
    private void arm(RandomSource rand, Direction d, int y, int out, int up) {
        int x = 0, z = 0;
        for (int i = 0; i < out; i++) add(x += d.getStepX(), y, z += d.getStepZ());
        for (int i = 0; i < up; i++) add(x, ++y, z);
        if (rand.nextFloat() < 0.55f) {
            Direction bend = rand.nextFloat() < 0.6f ? d : rand.nextBoolean() ? d.getClockWise() : d.getCounterClockWise();
            add(x += bend.getStepX(), y, z += bend.getStepZ());
            for (int i = rand.nextInt(3); i > 0; i--) add(x, ++y, z);
        }
    }

    /** A low dome. */
    private void mound(RandomSource rand) {
        float radius = 1.3f + rand.nextFloat() * 1.4f, turn = rand.nextFloat() * 6.283f, high = Math.min(this.room, 2 + rand.nextInt(2));
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double rim = radius * (1.0 + 0.2 * Math.sin(Math.atan2(dz, dx) * 2.0 + turn)), t = Math.sqrt(dx * dx + dz * dz) / rim;
                if (t < 1.0) column(dx, dz, Math.max(1, (int) Math.round(high * Math.sqrt(1.0 - t * t))));
            }
        }
    }

    /** A stem with a wide flat top, on some a second, smaller one over it. */
    private void table(RandomSource rand) {
        int y = 1 + rand.nextInt(3);
        boolean second = rand.nextFloat() < 0.45f && y + 3 <= this.room;
        column(0, 0, y + (second ? 2 : 0));
        float turn = rand.nextFloat() * 6.283f, radius = 1.7f + rand.nextFloat() * 1.2f;
        plate(0, 0, y, radius, turn);
        if (second) plate(0, 0, y + 2, radius * 0.6f, turn + 2.0f);
    }

    private void plate(int x, int z, int y, float radius, float turn) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (Math.sqrt(dx * dx + dz * dz) <= radius * (1.0 + 0.16 * Math.sin(Math.atan2(dz, dx) * 3.0 + turn))) add(x + dx, y, z + dz);
            }
        }
    }

    /** Two legs with a bridge between them. */
    private void arch(RandomSource rand) {
        Direction d = Direction.from2DDataValue(rand.nextInt(4));
        int high = Math.min(this.room - 1, 3 + rand.nextInt(2)), a = 1 + rand.nextInt(2), b = 1 + rand.nextInt(2);
        column(-a * d.getStepX(), -a * d.getStepZ(), high + rand.nextInt(2));
        column(b * d.getStepX(), b * d.getStepZ(), high + rand.nextInt(2));
        for (int i = -a; i <= b; i++) add(i * d.getStepX(), high - 1, i * d.getStepZ());
    }

    // ------------------------------------------------------------------ what grows on it

    private void dress(RandomSource rand) {
        for (long p : this.body) {
            for (Direction d : Direction.values()) {
                float r = rand.nextFloat();
                Theme theme = rand.nextFloat() < 0.45f ? this.theme : Theme.pick(rand.nextFloat());
                if (d == Direction.DOWN) continue;
                long at = BlockPos.offset(p, d);
                if (this.body.contains(at) || this.dress.containsKey(at)) continue;
                if (d == Direction.UP) {
                    if (r < 0.13f) this.dress.put(at, new Dressing(Dress.PICKLES, theme, d, 1 + (int) (r / 0.13f * 4.0f)));
                    else if (r < 0.60f) this.dress.put(at, new Dressing(r < 0.38f ? Dress.CORAL : Dress.FAN, theme, d, 0));
                    continue;
                }
                int x = BlockPos.getX(at), y = BlockPos.getY(at), z = BlockPos.getZ(at), floor = this.ground.applyAsInt(x, z);
                if (y < floor) continue;
                if (r < 0.25f) this.dress.put(at, new Dressing(Dress.WALL_FAN, theme, d, 0));
                else if (r < 0.38f && y == floor) this.dress.put(at, new Dressing(r < 0.32f ? Dress.CORAL : Dress.FAN, theme, Direction.UP, 0)); // on the ground beside it
            }
        }
    }

    /** Whether the two have a coral block in common. */
    boolean meets(ReefFormation o) {
        if (apart(o)) return false;
        for (long p : this.body) if (o.body.contains(p)) return true;
        return false;
    }

    /** Takes off what would grow where the other formation has a block, or something of its own when the other is the stronger. */
    void giveWay(ReefFormation o) {
        if (apart(o)) return;
        this.dress.keySet().removeIf((long p) -> o.body.contains(p) || o.seed > this.seed && o.grown.contains(p));
    }

    private boolean apart(ReefFormation o) {
        return Math.abs(this.foot.getX() - o.foot.getX()) > 2 * REACH || Math.abs(this.foot.getZ() - o.foot.getZ()) > 2 * REACH;
    }

    boolean fills(long pos) {
        return this.body.contains(pos) || this.dress.containsKey(pos);
    }
}
