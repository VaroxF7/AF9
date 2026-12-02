package com.af9.core.dynamic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * A blueprint (docs/dynamic-recipes.md section 2): {@code af9:blueprint_<kind>} carries the NBT of {@link BlueprintData};
 * {@code af9:blueprint_blank} is what crafting and the random machine outputs make, and resolves (right click here, or in a
 * machine in a later PR) into a grade 1 blueprint of a random family whose seed comes from the world, the place and the
 * time, so every world and every player gets different ones. Stacks only while they have no NBT (a blank), as Minecraft
 * does anyway.
 */
public class BlueprintItem extends Item {

    /** The family of this item, or null for the blank. */
    private final String kind;

    public BlueprintItem(Properties properties, String kind) {
        super(properties);
        this.kind = kind;
    }

    public String kind() {
        return kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind != null) return InteractionResultHolder.pass(stack);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        long seed = DynMath.mix(((ServerSeed.of(level)) * 31 + player.blockPosition().asLong()) * 31 + level.getGameTime()
                + player.getUUID().getLeastSignificantBits());
        ItemStack resolved = resolve(stack, seed);
        if (resolved == null) return InteractionResultHolder.pass(stack);
        if (stack.getCount() == 1) return InteractionResultHolder.sidedSuccess(resolved, false);
        stack.shrink(1);
        if (!player.getInventory().add(resolved)) player.drop(resolved, false);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    /** A blank blueprint resolved with a seed: a grade 1 blueprint of the family the seed picks; null if the items are missing. */
    public static ItemStack resolve(ItemStack blank, long seed) {
        String pick = BlueprintData.KINDS.get((int) Math.floorMod(DynMath.mix(seed), (long) BlueprintData.KINDS.size()));
        return make(pick, BlueprintData.MIN_GRADE, seed, "craft");
    }

    /** A new blueprint of a family; null when the family's item is not registered. */
    public static ItemStack make(String kind, int grade, long seed, String source) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("af9", "blueprint_" + kind));
        if (item == null || item == net.minecraft.world.item.Items.AIR) return null;
        ItemStack out = new ItemStack(item);
        BlueprintData.create(out, kind, grade, seed, source);
        return out;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = BlueprintData.of(stack);
        if (t == null) {
            tooltip.add(Component.translatable("item.af9.blueprint.unresolved"));
            return;
        }
        int grade = BlueprintData.grade(t);
        tooltip.add(Component.translatable("item.af9.blueprint.grade", grade, BlueprintData.gradeName(grade)));
        tooltip.add(Component.translatable("item.af9.blueprint.quality", BlueprintData.quality(t) / 10.0,
                BlueprintData.steps(t)));
        tooltip.add(Component.translatable("item.af9.blueprint.tier", BlueprintData.tierName(BlueprintData.tier(t))));
        tooltip.add(Component.translatable("item.af9.blueprint.seed", Long.toHexString(BlueprintData.seed(t)).toUpperCase()));
    }

    /** The seed of a world, 0 on the client. */
    private static final class ServerSeed {
        static long of(Level level) {
            return level instanceof net.minecraft.server.level.ServerLevel s ? s.getSeed() : 0L;
        }
    }
}
