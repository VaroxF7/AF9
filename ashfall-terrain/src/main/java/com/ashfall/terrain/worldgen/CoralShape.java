package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * The skeleton of one branching coral: the blocks its branches run through, from the foot outwards, and how thick each is. A pure function of the species, the
 * world seed and the place, so a coral that grows up from a sprout ends as the coral the world generator would have put there, and far terrain shows the same.
 *
 * <p>Two branches never lie side by side unless one grows out of the other: the branch blocks of Dynamic Trees join every neighbour of their kind.
 */
public final class CoralShape {

    /** How a species grows. */
    public enum Kind {
        /** antler thickets: thin arms that leave the foot low, bend up and fork again and again */
        STAGHORN(1, 3, 0.35f),
        /** purple finger coral: a few thick, blunt columns close together */
        PILLAR(4, 6, 0.3f),
        /** table coral: a short stout stem and a wide flat plate, sometimes a smaller one below it */
        PLATE(1, 5, 0.55f),
        /** soft coral trees: a fleshy stem that splits into a round crown */
        ROSE(1, 5, 0.6f),
        /** sea plumes: slender stems with feathers on both sides, all in a single plane */
        GOLD(1, 2, 0.12f),
        /** low, dense bushes, wider than high */
        AZURE(1, 3, 0.3f);

        /** thickness of a tip and of the stoutest stem, in pixels from the middle of the block, and what every block adds on the way down */
        final int tip, stout;
        final float taper;

        Kind(int tip, int stout, float taper) {
            this.tip = tip;
            this.stout = stout;
            this.taper = taper;
        }

        public int tip() {
            return this.tip;
        }

        public static Kind of(String species) {
            return valueOf(species.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /** One block of a branch, relative to the foot; {@code parent} is the index of the block it grows out of (-1: the foot itself), {@code from} the direction it grew in. */
    public record Node(BlockPos at, int parent, Direction from) {}

    public final Kind kind;
    /** parents always come before their children, and the order is the order of growth */
    public final List<Node> nodes = new ArrayList<>();
    /** the flat plate of a table coral: the blocks over the arms, with the direction in which each is held (down to an arm, or sideways to the next plate) */
    public final Map<BlockPos, Direction> plates = new java.util.LinkedHashMap<>();

    private final Map<BlockPos, Integer> taken = new HashMap<>();
    private final RandomSource rand;
    private final int height;
    /** decides which sides of the branches carry polyps, the same at every stage of growth */
    private final long salt;
    /** the plane of a sea plume; null for the round corals */
    private Direction.Axis plane;

    private CoralShape(Kind kind, RandomSource rand, int room) {
        this.kind = kind;
        this.rand = rand;
        this.height = room;
        this.salt = rand.nextLong();
        add(BlockPos.ZERO, -1, Direction.UP);
        switch (kind) {
            case STAGHORN -> bush(4, Math.min(room, 5 + rand.nextInt(4)), 4, 0.62f, 0.55f, 9);
            case AZURE -> bush(4, Math.min(room, 3 + rand.nextInt(2)), 3, 0.5f, 0.5f, 5);
            case PILLAR -> fingers(Math.min(room, 4 + rand.nextInt(5)));
            case PLATE -> table(Math.min(room - 1, 2 + rand.nextInt(4)));
            case ROSE -> tree(Math.min(room, 5 + rand.nextInt(6)));
            case GOLD -> plume(Math.min(room, 5 + rand.nextInt(5)));
        }
    }

    /** The coral of this species at a place, no higher than {@code room} blocks (3 at least). */
    public static CoralShape at(Kind kind, long seed, BlockPos foot, int room) {
        long mixed = RandomSupport.mixStafford13(seed ^ foot.asLong() * 0x9E3779B97F4A7C15L ^ (long) kind.ordinal() << 52);
        return new CoralShape(kind, new XoroshiroRandomSource(mixed), Math.max(3, room));
    }

    private boolean free(BlockPos p, int parent) {
        if (p.getY() < 0 || p.getY() >= this.height || this.taken.containsKey(p)) return false;
        for (Direction d : Direction.values()) {
            Integer next = this.taken.get(p.relative(d));
            if (next != null && next != parent) return false;
        }
        return true;
    }

    /** Lets a branch grow one block on; the index of the new block, or -1 where another branch is in the way. */
    private int grow(int parent, Direction dir) {
        BlockPos p = this.nodes.get(parent).at.relative(dir);
        return free(p, parent) ? add(p, parent, dir) : -1;
    }

    private int add(BlockPos p, int parent, Direction from) {
        this.nodes.add(new Node(p, parent, from));
        this.taken.put(p, this.nodes.size() - 1);
        return this.nodes.size() - 1;
    }

    private Direction side() {
        return Direction.from2DDataValue(this.rand.nextInt(4));
    }

    private record Tip(int node, Direction out, int energy) {}

    /** Arms in every direction from a low foot; each step rises or goes further out, and forks while it has the strength. */
    private void bush(int arms, int high, int reach, float rise, float fork, int energy) {
        int foot = high > 3 && this.rand.nextBoolean() ? Math.max(0, grow(0, Direction.UP)) : 0;
        List<Tip> tips = new ArrayList<>();
        int turn = this.rand.nextInt(4);
        for (int i = 0; i < arms; i++) {
            Direction out = Direction.from2DDataValue(turn + i);
            int n = grow(foot, out);
            if (n >= 0) tips.add(new Tip(n, out, energy - this.rand.nextInt(3)));
        }
        int up = grow(foot, Direction.UP);
        if (up >= 0) tips.add(new Tip(up, side(), energy));
        spread(tips, high, reach, rise, fork);
    }

    /** Breadth first, so the coral is evenly shaped however far it has grown. */
    private void spread(List<Tip> tips, int high, int reach, float rise, float fork) {
        for (int head = 0; head < tips.size(); head++) {
            Tip tip = tips.get(head);
            if (tip.energy <= 0) continue;
            Node at = this.nodes.get(tip.node);
            boolean flat = at.from.getAxis().isHorizontal();
            Direction first = flat || this.rand.nextFloat() < rise ? Direction.UP : tip.out;
            Direction turned = this.rand.nextBoolean() ? tip.out.getClockWise() : tip.out.getCounterClockWise();
            Direction[] tries = {first, first == Direction.UP ? tip.out : Direction.UP, turned};
            int grown = 0, want = this.rand.nextFloat() < fork ? 2 : 1;
            for (Direction d : tries) {
                if (grown == want) break;
                BlockPos p = at.at.relative(d);
                if (p.getY() >= high || Math.abs(p.getX()) > reach || Math.abs(p.getZ()) > reach || p.getX() * p.getX() + p.getZ() * p.getZ() > reach * reach + 1) continue;
                int n = grow(tip.node, d);
                if (n < 0) continue;
                tips.add(new Tip(n, d == turned ? turned : tip.out, tip.energy - 1));
                grown++;
            }
        }
    }

    /** Thick columns of different heights that rise from a common foot, a block apart. */
    private void fingers(int high) {
        int trunk = 0;
        for (int y = 1; y < high; y++) {
            int n = grow(trunk, Direction.UP);
            if (n < 0) break;
            trunk = n;
        }
        int turn = this.rand.nextInt(4), arms = 2 + this.rand.nextInt(3);
        for (int i = 0; i < arms; i++) {
            Direction out = Direction.from2DDataValue(turn + i);
            int from = Math.min(this.nodes.size() - 1, this.rand.nextInt(Math.max(1, high / 2)));
            int n = grow(from, out);
            if (n >= 0) n = grow(n, out);
            for (int y = 0; n >= 0 && y < high - from - 2 - this.rand.nextInt(2); y++) n = grow(n, Direction.UP);
        }
    }

    /** A stem, arms that lie flat like the ribs of an umbrella, and the plate over them. */
    private void table(int high) {
        int stem = 0;
        for (int y = 1; y < high; y++) {
            int up = grow(stem, Direction.UP);
            if (up < 0) break; // an arm of the lower plate is in the way
            stem = up;
            if (high > 3 && y == high / 2 && this.rand.nextFloat() < 0.6f) {
                Direction out = side(); // a smaller plate half way up
                int n = grow(stem, out);
                if (n >= 0) n = grow(n, out);
                if (n >= 0) plate(this.nodes.get(n).at, 1.3f);
            }
        }
        float radius = 2.3f + this.rand.nextFloat() * 1.3f;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            int n = stem;
            for (int k = 1; n >= 0 && k <= (int) radius; k++) {
                n = grow(n, out);
                if (n >= 0 && k == 2) {
                    grow(n, out.getClockWise());
                    grow(n, out.getCounterClockWise());
                }
            }
        }
        plate(this.nodes.get(stem).at, radius);
    }

    /** Fills a disc with a wavy rim over the arms of its height, every block held by an arm under it or by its neighbour towards the middle. */
    private void plate(BlockPos middle, float radius) {
        float lean = this.rand.nextFloat() * Mth.TWO_PI, wave = 0.25f + this.rand.nextFloat() * 0.3f;
        int r = Mth.ceil(radius + 1);
        BlockPos top = middle.above();
        List<BlockPos> disc = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double angle = Math.atan2(dz, dx);
                double rim = radius + wave * Math.sin(angle * 3.0 + lean) + wave * 0.6 * Math.sin(angle * 2.0 - lean);
                if (Math.sqrt(dx * dx + dz * dz) <= rim) disc.add(top.offset(dx, 0, dz));
            }
        }
        disc.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(top)));
        for (BlockPos p : disc) {
            if (this.taken.containsKey(p) || this.plates.containsKey(p)) continue;
            if (this.taken.containsKey(p.below())) {
                this.plates.put(p, Direction.DOWN);
                continue;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos in = p.relative(d);
                if (this.plates.containsKey(in) && in.distSqr(top) < p.distSqr(top)) {
                    this.plates.put(p, d);
                    break;
                }
            }
        }
    }

    /** A bare stem for the lower third, then a round head of branches. */
    private void tree(int high) {
        int stem = 0, bare = Math.max(1, high / 4);
        for (int y = 1; y <= bare; y++) {
            int n = grow(stem, Direction.UP);
            if (n >= 0) stem = n;
        }
        List<Tip> tips = new ArrayList<>();
        int turn = this.rand.nextInt(4), arms = 2 + this.rand.nextInt(3);
        for (int i = 0; i < arms; i++) {
            Direction out = Direction.from2DDataValue(turn + i);
            int n = grow(stem, out);
            if (n >= 0) tips.add(new Tip(n, out, high > 7 ? 7 : 5));
        }
        int up = grow(stem, Direction.UP);
        if (up >= 0) tips.add(new Tip(up, side(), high > 7 ? 9 : 6));
        spread(tips, high, high > 7 ? 4 : high > 5 ? 3 : 2, 0.62f, 0.62f);
    }

    /** A tall feather, often with one or two smaller ones beside it from the same foot, all in one plane. */
    private void plume(int high) {
        Direction left = this.rand.nextBoolean() ? Direction.EAST : Direction.SOUTH;
        this.plane = left.getAxis();
        int stem = 0;
        for (int y = 1; y < high; y++) {
            int n = grow(stem, Direction.UP);
            if (n < 0) break;
            stem = n;
        }
        for (Direction out : new Direction[] {left, left.getOpposite()}) {
            if (high < 4 || this.rand.nextFloat() < 0.45f) continue;
            int from = this.rand.nextInt(2), rise = 1 + this.rand.nextInt(Math.max(1, high - from - 2));
            int arm = grow(from, out);
            if (arm >= 0) arm = grow(arm, out);
            for (int k = 0; arm >= 0 && k < rise; k++) arm = grow(arm, Direction.UP);
        }
    }

    /** Whether nothing grows on from a block. */
    public boolean[] tips(boolean[] grown) {
        boolean[] tips = grown.clone();
        for (int i = 0; i < this.nodes.size(); i++) {
            if (grown[i] && this.nodes.get(i).parent >= 0) tips[this.nodes.get(i).parent] = false;
        }
        return tips;
    }

    /** How thick every grown block is (0: not grown): the branches out of a block carry over their cross section, as in a tree. */
    public int[] thickness(boolean[] grown) {
        int count = this.nodes.size();
        float[] area = new float[count];
        int[] thick = new int[count];
        for (int i = count - 1; i >= 0; i--) {
            if (!grown[i]) continue;
            float r = area[i] == 0.0f ? this.kind.tip : Math.min(this.kind.stout, Mth.sqrt(area[i]) + this.kind.taper);
            thick[i] = Math.max(this.kind.tip, (int) r);
            int parent = this.nodes.get(i).parent;
            if (parent >= 0) area[parent] += r * r;
        }
        return thick;
    }

    /** One tuft of polyps: which way it points, and for the flat sea plumes whether its plane is turned. */
    public record Tuft(Direction facing, boolean turned) {}

    /** The tufts of polyps on the grown branches: on every tip, and here and there along the arms. */
    public Map<BlockPos, Tuft> tufts(boolean[] grown) {
        Map<BlockPos, Tuft> tufts = new java.util.LinkedHashMap<>();
        if (this.kind == Kind.PLATE) return tufts;
        boolean[] tips = tips(grown);
        for (int i = 0; i < this.nodes.size(); i++) {
            if (!grown[i]) continue;
            Node node = this.nodes.get(i);
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos p = node.at.relative(d);
                Integer other = this.taken.get(p);
                if (other != null && grown[other] || p.getY() < 1) continue;
                long roll = RandomSupport.mixStafford13(this.salt + i * 6L + d.ordinal());
                if ((roll >>> 40) / (float) (1 << 24) >= share(node, d, tips[i])) continue;
                if (d == Direction.UP || !tufts.containsKey(p)) tufts.put(p, new Tuft(d, d == Direction.UP ? this.plane == Direction.Axis.Z : false));
            }
        }
        return tufts;
    }

    private float share(Node node, Direction d, boolean tip) {
        boolean ahead = d == Direction.UP || d == node.from;
        return switch (this.kind) {
            case ROSE -> tip ? 1.0f : node.at.getY() > this.height / 4 ? 0.75f : 0.0f;
            case PILLAR -> tip && ahead ? 1.0f : node.at.getY() > 0 ? 0.25f : 0.0f;
            case GOLD -> d.getAxis() != Direction.Axis.Y && d.getAxis() != this.plane ? 0.0f : 1.0f;
            default -> tip ? ahead ? 1.0f : 0.45f : node.at.getY() > 0 ? 0.22f : 0.0f;
        };
    }

    /** Every block the full grown coral fills: branches, polyps and plates. */
    public java.util.Set<BlockPos> blocks() {
        java.util.Set<BlockPos> blocks = new java.util.LinkedHashSet<>(this.taken.keySet());
        blocks.addAll(tufts(whole()).keySet());
        blocks.addAll(this.plates.keySet());
        return blocks;
    }

    public boolean[] whole() {
        boolean[] all = new boolean[this.nodes.size()];
        java.util.Arrays.fill(all, true);
        return all;
    }
}
