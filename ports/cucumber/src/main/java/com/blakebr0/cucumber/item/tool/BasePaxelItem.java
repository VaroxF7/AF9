package com.blakebr0.cucumber.item.tool;

import com.blakebr0.cucumber.item.BaseItem;
import com.blakebr0.cucumber.lib.ModTags;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.CampfireBlock;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.function.Function;

public class BasePaxelItem extends BaseItem {
    public BasePaxelItem(Identifier id, ToolMaterial material) {
        this(id, material, Function.identity());
    }

    public BasePaxelItem(Identifier id, ToolMaterial material, Function<Properties, Properties> properties) {
        super(id, properties.compose(p -> p
                .setId(ResourceKey.create(Registries.ITEM, id))
                .tool(material, ModTags.MINEABLE_WITH_PAXEL, 4.0F, -3.2F, 5.0F)
                .durability((int) (material.durability() * 1.5))
        ));
    }

    @Override
    public boolean canPerformAction(ItemInstance stack, ItemAbility ability) {
        return ability == ItemAbilities.AXE_DIG
                || ability == ItemAbilities.PICKAXE_DIG
                || ability == ItemAbilities.SHOVEL_DIG
                || ability == ItemAbilities.SHOVEL_DOUSE;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var transformers = context.getLevel().registryAccess().lookup(Registries.BLOCK_TRANSFORMER);
        if (transformers.isPresent()) {
            var axe = transformers.get().get(BlockTransformers.AXE);
            if (axe.isPresent()) {
                var result = axe.get().value().transformBlock(context, axe.get());
                if (result != InteractionResult.PASS) {
                    return result;
                }
            }

            var shovel = transformers.get().get(BlockTransformers.SHOVEL);
            if (shovel.isPresent()) {
                var result = shovel.get().value().transformBlock(context, shovel.get());
                if (result != InteractionResult.PASS) {
                    return result;
                }
            }
        }

        return tryDowseCampfire(context);
    }

    private static InteractionResult tryDowseCampfire(UseOnContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var player = context.getPlayer();
        var stack = context.getItemInHand();
        var state = level.getBlockState(pos);

        if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
            if (!level.isClientSide()) {
                level.levelEvent(null, 1009, pos, 0);
            }

            CampfireBlock.douse(player, level, pos, state);

            if (!level.isClientSide()) {
                level.setBlock(pos, state.setValue(CampfireBlock.LIT, Boolean.FALSE), 11);

                if (player != null) {
                    stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
                }
            }

            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }
}
