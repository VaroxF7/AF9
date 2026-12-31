package com.ashfall.terrain.entity;

import java.util.Optional;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A grown Sulfur Cube in a bucket, with its name, its health and the block it holds. */
public class SulfurCubeBucketItem extends Item {
    public SulfurCubeBucketItem(Properties properties) {
        super(properties);
    }

    static ItemStack of(SulfurCube cube) {
        ItemStack stack = new ItemStack(TerraCaveAnimals.SULFUR_CUBE_BUCKET.get());
        CustomData.update(DataComponents.BUCKET_ENTITY_DATA, stack, tag -> {
            tag.putFloat("CubeHealth", cube.getHealth());
            cube.block().ifPresent(b -> tag.put("CubeBlock", NbtUtils.writeBlockState(b)));
        });
        if (cube.hasCustomName()) stack.set(DataComponents.CUSTOM_NAME, cube.getCustomName());
        return stack;
    }

    private static Optional<BlockState> block(ItemStack stack) {
        return tag(stack).getCompound("CubeBlock").map(tag -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag)).filter(b -> !b.isAir());
    }

    private static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag();
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        BlockPos clicked = context.getClickedPos();
        BlockPos at = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty() ? clicked : clicked.relative(context.getClickedFace());
        ItemStack stack = context.getItemInHand();
        SulfurCube cube = TerraCaveAnimals.SULFUR_CUBE.get().spawn(server, null, at, EntitySpawnReason.BUCKET, true, false);
        if (cube == null) return InteractionResult.PASS;
        cube.setSize(SulfurCube.GROWN, true);
        cube.setPersistenceRequired();
        cube.setBlock(block(stack));
        if (stack.has(DataComponents.CUSTOM_NAME)) cube.setCustomName(stack.get(DataComponents.CUSTOM_NAME));
        tag(stack).getFloat("CubeHealth").ifPresent(cube::setHealth);
        level.playSound(null, at, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
        Player player = context.getPlayer();
        if (player != null && !player.getAbilities().instabuild) player.setItemInHand(context.getHand(), new ItemStack(Items.BUCKET));
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        block(stack).ifPresent(b -> lines.accept(Component.translatable("item.ashfall_terrain.sulfur_cube_bucket.holds", b.getBlock().getName()).withStyle(net.minecraft.ChatFormatting.GRAY)));
    }
}
