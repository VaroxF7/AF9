package com.ashfall.terrain.entity;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.MobSpawnType;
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
        CompoundTag tag = stack.getOrCreateTag();
        tag.putFloat("CubeHealth", cube.getHealth());
        cube.block().ifPresent(b -> tag.put("CubeBlock", NbtUtils.writeBlockState(b)));
        if (cube.hasCustomName()) stack.setHoverName(cube.getCustomName());
        return stack;
    }

    private static Optional<BlockState> block(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains("CubeBlock") ? Optional.empty()
                : Optional.of(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("CubeBlock"))).filter(b -> !b.isAir());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        BlockPos clicked = context.getClickedPos();
        BlockPos at = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty() ? clicked : clicked.relative(context.getClickedFace());
        ItemStack stack = context.getItemInHand();
        SulfurCube cube = TerraCaveAnimals.SULFUR_CUBE.get().spawn(server, (ItemStack) null, null, at, MobSpawnType.BUCKET, true, false);
        if (cube == null) return InteractionResult.PASS;
        cube.setSize(SulfurCube.GROWN, true);
        cube.setPersistenceRequired();
        cube.setBlock(block(stack));
        if (stack.hasCustomHoverName()) cube.setCustomName(stack.getHoverName());
        if (stack.getTag() != null && stack.getTag().contains("CubeHealth")) cube.setHealth(stack.getTag().getFloat("CubeHealth"));
        level.playSound(null, at, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
        Player player = context.getPlayer();
        if (player != null && !player.getAbilities().instabuild) player.setItemInHand(context.getHand(), new ItemStack(Items.BUCKET));
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        block(stack).ifPresent(b -> lines.add(Component.translatable("item.ashfall_terrain.sulfur_cube_bucket.holds", b.getBlock().getName()).withStyle(net.minecraft.ChatFormatting.GRAY)));
    }
}
