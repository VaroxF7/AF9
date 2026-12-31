package com.ashfall.terrain.compat.dt;

import com.ferreusveritas.dynamictrees.api.TreeHelper;
import com.ferreusveritas.dynamictrees.api.network.MapSignal;
import com.ferreusveritas.dynamictrees.api.registry.TypedRegistry;
import com.ferreusveritas.dynamictrees.api.treedata.TreePart;
import com.ferreusveritas.dynamictrees.block.branch.BranchBlock;
import com.ferreusveritas.dynamictrees.block.leaves.LeavesProperties;
import com.ferreusveritas.dynamictrees.block.rooty.RootyBlock;
import com.ferreusveritas.dynamictrees.init.DTConfigs;
import com.ferreusveritas.dynamictrees.tree.family.Family;
import com.ferreusveritas.dynamictrees.tree.species.Species;
import com.ferreusveritas.dynamictrees.util.SafeChunkBounds;
import com.ferreusveritas.dynamictrees.worldgen.GenerationContext;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.TerraCorals;
import com.ashfall.terrain.TerraSeaBlocks;
import com.ashfall.terrain.worldgen.CoralShape;
import com.ashfall.terrain.worldgen.TerraReef;

/**
 * A coral that is a tree of Dynamic Trees ("type": "ashfall_terrain:coral" in trees/ashfall_terrain/species): the same tapering branches, felled as a whole, fed by its root block
 * and by bone meal. Only the growing is different, because the mod's own growth stops at anything that is not air: every coral has a {@link CoralShape} that
 * belongs to its place, and grows into it block by block, so one raised from a sprout ends like the ones the world was made with.
 */
final class CoralSpecies extends Species {

    static final TypedRegistry.EntryType<Species> TYPE = createDefaultType(CoralSpecies::new);
    /** what corals stand on: only the reef rubble that is set under them */
    static final String SOIL = "ashfall_terrain_reef_like";

    private final CoralShape.Kind kind;
    private final String coral;

    CoralSpecies(ResourceLocation name, Family family, LeavesProperties leaves) {
        super(name, family, leaves);
        this.coral = name.getPath().replace("_coral", "");
        this.kind = CoralShape.Kind.of(this.coral);
        setShouldGenerateSeed(false);
        setShouldGenerateSapling(false);
    }

    @Override
    protected void setStandardSoils() {
        addAcceptableSoils(SOIL);
    }

    // ------------------------------------------------------------------ in the world generator

    /** Dynamic Trees' own way to place a tree (its staff, for one); the reefs call {@link #plant}. */
    @Override
    public boolean generate(GenerationContext context) {
        BlockPos foot = context.rootPos().above();
        return context.level() instanceof ServerLevelAccessor level && plant(level, level.getLevel().getSeed(), foot, true);
    }

    /** Sets a coral on its foot, full grown or as a single twig that will grow. False where the water is too shallow or something stands in the way. */
    boolean plant(LevelAccessor level, long seed, BlockPos foot, boolean grown) {
        CoralShape shape = shape(level, seed, foot);
        if (shape == null) return false;
        boolean[] there = new boolean[shape.nodes.size()];
        for (int i = 0; i < (grown ? there.length : 1); i++) {
            CoralShape.Node node = shape.nodes.get(i);
            there[i] = (i == 0 || there[node.parent()]) && open(level, foot.offset(node.at()), node.from());
        }
        if (!there[0]) return false;
        level.setBlock(foot.below(), TerraSeaBlocks.CORAL_RUBBLE.get().defaultBlockState(), 2);
        placeRootyDirtBlock(level, foot.below(), grown ? 0 : 15);
        dress(level, foot, shape, there);
        return true;
    }

    private CoralShape shape(LevelAccessor level, long seed, BlockPos foot) {
        int room = TerraReef.room(level, foot, 12);
        return room < 3 ? null : CoralShape.at(this.kind, seed, foot, room);
    }

    /** Whether a branch may grow into a block: water (or the polyps of a branch end) with enough water over it and no other coral of this kind beside it. */
    private boolean open(LevelAccessor level, BlockPos pos, Direction from) {
        if (!TerraReef.open(level, pos)) return false;
        for (Direction d : Direction.values()) {
            if (d != from.getOpposite() && isOwn(level.getBlockState(pos.relative(d)))) return false;
        }
        return true;
    }

    private boolean isOwn(BlockState state) {
        BranchBlock branch = TreeHelper.getBranch(state);
        return branch != null && branch.getFamily() == getFamily();
    }

    /** Writes the grown branches with their thickness, then the polyps and plates on them. */
    private void dress(LevelAccessor level, BlockPos foot, CoralShape shape, boolean[] there) {
        BranchBlock branch = getFamily().getBranch().orElse(null);
        if (branch == null) return;
        int[] thick = shape.thickness(there);
        for (int i = 0; i < there.length; i++) {
            BlockPos pos = foot.offset(shape.nodes.get(i).at());
            if (there[i] && branch.getRadius(level.getBlockState(pos)) != thick[i]) branch.setRadius(level, pos, thick[i], null, 2);
        }
        TerraReef.dress(level, foot, shape, there, TerraCorals.byName(this.coral));
    }

    // ------------------------------------------------------------------ in the living world

    /** Grows the next block of the coral's shape (Dynamic Trees asks at random ticks of the root block, and for bone meal). */
    @Override
    public boolean grow(Level level, RootyBlock rooty, BlockPos rootPos, int fertility, TreePart treeBase, BlockPos foot, RandomSource random, boolean natural) {
        if (fertility <= 0 || !(level instanceof ServerLevel server)) return true;
        if (natural && random.nextDouble() >= 0.35 * DTConfigs.TREE_GROWTH_MULTIPLIER.get()) return true;
        CoralShape shape = shape(level, server.getSeed(), foot);
        if (shape == null) return true;
        boolean[] there = new boolean[shape.nodes.size()];
        int next = -1;
        for (int i = 0; i < there.length; i++) {
            CoralShape.Node node = shape.nodes.get(i);
            if (i > 0 && !there[node.parent()]) continue;
            BlockPos pos = foot.offset(node.at());
            there[i] = isOwn(level.getBlockState(pos));
            if (!there[i] && next < 0 && open(level, pos, node.from())) next = i;
        }
        if (next < 0) {
            rooty.setFertility(level, rootPos, 0); // full grown
            return true;
        }
        there[next] = true;
        dress(level, foot, shape, there);
        return true;
    }

    /** Corals have no leaves to live on: a bare branch is a healthy one. */
    @Override
    public boolean handleRot(LevelAccessor level, List<BlockPos> ends, BlockPos rootPos, BlockPos treePos, int fertility, SafeChunkBounds safeBounds) {
        return !TreeHelper.isBranch(level.getBlockState(treePos));
    }

    @Override
    public boolean rot(LevelAccessor level, BlockPos pos, int neighborCount, int radius, int fertility, RandomSource random, boolean rapid, boolean growLeaves) {
        return false;
    }

    @Override
    public boolean handleVoluntaryDrops(Level level, List<BlockPos> endPoints, BlockPos rootPos, BlockPos treePos, int fertility) {
        return true;
    }

    @Override
    public boolean handleDisease(Level level, TreePart baseTreePart, BlockPos treePos, RandomSource random, int fertility) {
        return false;
    }
}
