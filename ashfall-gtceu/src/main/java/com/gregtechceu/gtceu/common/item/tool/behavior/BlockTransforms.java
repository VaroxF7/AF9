package com.gregtechceu.gtceu.common.item.tool.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.BlockTransformer.BlockTransformData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.DataMapHooks;

import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Looks up what the vanilla axe, shovel and hoe turn a block into, so that tools with an area of effect can do the same
 * for more than one block.
 */
public enum BlockTransforms {

    STRIP(BlockTransformers.AXE, data -> data.particle() == BlockTransformer.TransformParticle.NONE),
    SCRAPE(BlockTransformers.AXE, data -> data.particle() == BlockTransformer.TransformParticle.SCRAPE),
    WAX_OFF(BlockTransformers.AXE, data -> data.particle() == BlockTransformer.TransformParticle.WAX_OFF),
    FLATTEN(BlockTransformers.SHOVEL, data -> true),
    TILL(BlockTransformers.HOE, data -> true);

    private final ResourceKey<BlockTransformer> transformer;
    private final Predicate<BlockTransformData> filter;

    BlockTransforms(ResourceKey<BlockTransformer> transformer, Predicate<BlockTransformData> filter) {
        this.transformer = transformer;
        this.filter = filter;
    }

    public boolean canTransform(UseOnContext context) {
        return find(context) != null;
    }

    /**
     * @param dropLoot whether to drop what this transformation knocks out of the block
     * @return what the clicked block turns into, {@code null} if it stays the same.
     */
    public @Nullable BlockState transform(UseOnContext context, boolean dropLoot) {
        Result result = find(context);
        if (result == null) return null;

        if (dropLoot && result.data.loot().isPresent() && context.getLevel() instanceof ServerLevel level) {
            BlockPos pos = context.getClickedPos();
            Direction side = context.getClickedFace();
            Block.dropFromBlockInteractLootTable(level, result.data.loot().get(), pos, level.getBlockState(pos),
                    level.getBlockEntity(pos), context.getItemInHand(), context.getPlayer(),
                    (lvl, stack) -> result.data.dropStrategy().pop(lvl, pos, side, stack));
        }
        return result.state;
    }

    private @Nullable Result find(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Holder<BlockTransformer> holder = level.registryAccess().lookupOrThrow(Registries.BLOCK_TRANSFORMER)
                .get(this.transformer).orElse(null);
        if (holder == null) return null;

        for (BlockTransformData data : DataMapHooks.appendDatamapTransformers(holder, holder.value().transforms())) {
            if (!this.filter.test(data) || data.disallowedFaces().contains(context.getClickedFace())) continue;
            BlockState newState = data.blockStateProvider().value().getOptionalState(level, level.getRandom(), pos);
            if (newState != null && newState != level.getBlockState(pos)) {
                return new Result(data, newState);
            }
        }
        return null;
    }

    private record Result(BlockTransformData data, BlockState state) {}
}
