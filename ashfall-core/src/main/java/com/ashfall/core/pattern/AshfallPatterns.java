package com.ashfall.core.pattern;

import org.jspecify.annotations.Nullable;
import com.gregtechceu.gtceu.api.multiblock.predicates.PredicateBuilder;
import com.gregtechceu.gtceu.api.multiblock.error.PartAbilityError;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.util.BlockInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/** Helpers round GregTech's patterns: what stands in a formed structure. */
public final class AshfallPatterns {

    private AshfallPatterns() {}

    /** The block of the supplier; patterns are built after the registries are filled. */
    public static MultiPredicate blocks(Supplier<Block> block) {
        return Predicates.blocks(block.get());
    }

    /**
     * The parts of an ability that are not parts of another one. The previews show ZPM parts and better ones (GregTech
     * begins at ULV, and a big machine built that way could not run); any tier is allowed.
     */
    public static MultiPredicate zpmFirst(PartAbility ability, @Nullable PartAbility except) {
        List<Block> blocks = ability.getAllBlocks().stream()
                .filter(block -> except == null || !except.isApplicable(block)).toList();
        List<Block> shown = blocks.stream().filter(block -> !(block instanceof MetaMachineBlock machine) ||
                machine.getDefinition().getTier() >= GTValues.ZPM).toList();
        return new PredicateBuilder(ability.getName())
                .predicate(ctx -> ability.isApplicable(ctx.state().getBlock()) &&
                        (except == null || !except.isApplicable(ctx.state().getBlock())))
                .errorFunction(ctx -> new PartAbilityError(ctx.pos(), ability))
                .blocks(shown.isEmpty() ? blocks : shown)
                .contents(builder -> builder.append(ability.getName()))
                .toMultiPredicate();
    }

    /** Every block the structure took in when it was last checked, with its place. */
    public static void forEach(MultiblockControllerMachine controller, Cell action) {
        for (Long2ObjectMap.Entry<BlockInfo> entry : controller.getDefaultPatternState().getCache().long2ObjectEntrySet()) {
            action.accept(BlockPos.of(entry.getLongKey()), entry.getValue());
        }
    }

    @FunctionalInterface
    public interface Cell {

        void accept(BlockPos pos, BlockInfo block);
    }

    /** Where a block stands in the structure, in the order of the places (the same on every check). */
    public static List<BlockPos> positionsOf(MultiblockControllerMachine controller, Block block) {
        List<BlockPos> found = new ArrayList<>();
        forEach(controller, (pos, info) -> {
            if (info.getBlockState().is(block)) found.add(pos);
        });
        found.sort(Comparator.naturalOrder());
        return found;
    }
}
