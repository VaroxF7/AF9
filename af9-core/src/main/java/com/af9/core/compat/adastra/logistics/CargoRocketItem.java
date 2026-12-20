package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Config;
import com.af9.core.compat.adastra.logistics.client.CargoRocketRenderer;

import earth.terrarium.adastra.common.blocks.LaunchPadBlock;
import earth.terrarium.adastra.common.blocks.properties.LaunchPadPartProperty;
import earth.terrarium.adastra.common.tags.ModBlockTags;
import earth.terrarium.botarium.common.fluid.FluidApi;
import earth.terrarium.botarium.common.fluid.FluidConstants;
import earth.terrarium.botarium.common.fluid.base.BotariumFluidItem;
import earth.terrarium.botarium.common.fluid.base.FluidContainer;
import earth.terrarium.botarium.common.fluid.base.FluidHolder;
import earth.terrarium.botarium.common.fluid.impl.SimpleFluidContainer;
import earth.terrarium.botarium.common.fluid.impl.WrappedItemFluidContainer;
import earth.terrarium.botarium.common.item.ItemStackHolder;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Cargo Rocket as an item: used on the middle of a launch pad it puts the rocket there, with the fuel the item
 * carries (up to the rocket's tank; Ad Astra's rocket items hold 3000 millibuckets). Follows Ad Astra's {@code RocketItem}
 * and {@code VehicleItem} (MIT, Copyright (c) Terrarium).
 */
public class CargoRocketItem extends Item implements BotariumFluidItem<WrappedItemFluidContainer> {

    public CargoRocketItem(Properties properties) {
        super(properties);
    }

    @Override
    public WrappedItemFluidContainer getFluidContainer(ItemStack holder) {
        return new WrappedItemFluidContainer(holder, new SimpleFluidContainer(
                FluidConstants.fromMillibuckets(AF9Config.CARGO_ROCKET_FUEL.get()), 1,
                (tank, fluid) -> fluid.is(CargoRocket.tagForTier(AF9Config.CARGO_ROCKET_TIER.get()))));
    }

    @Override
    public @NotNull InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide()) return InteractionResult.PASS;
        var pos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        BlockState state = level.getBlockState(pos);
        if (!state.is(ModBlockTags.LAUNCH_PADS)) return InteractionResult.PASS;
        // any block of the pad will do: the rocket stands in the middle of the pad (of the big pad, when it is one)
        var standing = LaunchPads.standingPlace(level, pos);
        if (standing == null) return InteractionResult.PASS;
        pos = standing;
        // a pad holds one rocket
        if (!level.getEntitiesOfClass(CargoRocket.class, LaunchPads.above(pos)).isEmpty()) return InteractionResult.FAIL;
        Entity rocket = AdAstraLogistics.CARGO_ROCKET.get().create(level);
        if (!(rocket instanceof CargoRocket cargo)) return InteractionResult.PASS;
        cargo.setPos(pos.getX() + 0.5, pos.getY() + 0.125F, pos.getZ() + 0.5);
        // room for the foot of the rocket (the first three blocks): what is higher up is the pilot's business, as in Ad Astra
        double half = AdAstraLogistics.WIDTH / 2.0;
        net.minecraft.world.phys.AABB foot = new net.minecraft.world.phys.AABB(cargo.getX() - half, cargo.getY(), cargo.getZ() - half,
                cargo.getX() + half, cargo.getY() + 3.0, cargo.getZ() + half);
        if (!level.noCollision(cargo, foot)) {
            if (context.getPlayer() != null) context.getPlayer().displayClientMessage(Component.translatable("item.af9.cargo_rocket.no_room"), true);
            return InteractionResult.FAIL;
        }
        level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 1, 1);
        cargo.setYRot(context.getHorizontalDirection().getOpposite().toYRot());
        level.addFreshEntity(cargo);
        FluidContainer fromItem = FluidContainer.of(new ItemStackHolder(stack));
        if (fromItem != null) {
            FluidHolder fuel = fromItem.getFirstFluid();
            if (!fuel.isEmpty()) FluidApi.moveFluid(fromItem, cargo.fuelContainer(), fuel, false);
        }
        stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isBarVisible(@NotNull ItemStack stack) {
        return !getFluidContainer(stack).getFirstFluid().isEmpty();
    }

    @Override
    public int getBarWidth(@NotNull ItemStack stack) {
        WrappedItemFluidContainer container = getFluidContainer(stack);
        return (int) ((double) container.getFirstFluid().getFluidAmount() / container.getTankCapacity(0) * 13);
    }

    @Override
    public int getBarColor(@NotNull ItemStack stack) {
        return 0xDE7024;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        long millibuckets = FluidConstants.toMillibuckets(getFluidContainer(stack).getFirstFluid().getFluidAmount());
        tooltip.add(Component.translatable("item.af9.cargo_rocket.fuel", millibuckets, AF9Config.CARGO_ROCKET_FUEL.get())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.af9.cargo_rocket.info").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new CargoRocketRenderer.ItemRenderer();
                return renderer;
            }
        });
    }
}
