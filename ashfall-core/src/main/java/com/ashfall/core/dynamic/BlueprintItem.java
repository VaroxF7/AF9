package com.ashfall.core.dynamic;

import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * A blueprint (docs/dynamic-recipes.md section 2): {@code ashfall:blueprint_<kind>} carries the NBT of {@link BlueprintData};
 * {@code ashfall:blueprint_blank} is what crafting and the random machine outputs make, and resolves (right click here, or in a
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
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind != null) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS.heldItemTransformedTo(stack);
        long seed = DynMath.mix(((ServerSeed.of(level)) * 31 + player.blockPosition().asLong()) * 31 + level.getGameTime()
                + player.getUUID().getLeastSignificantBits());
        ItemStack resolved = resolve(stack, seed);
        if (resolved == null) return InteractionResult.PASS;
        if (stack.getCount() == 1) return InteractionResult.SUCCESS.heldItemTransformedTo(resolved);
        stack.shrink(1);
        if (!player.getInventory().add(resolved)) player.drop(resolved, false, Prediction.SERVER_ONLY);
        return InteractionResult.SUCCESS.heldItemTransformedTo(stack);
    }

    /** A blank blueprint resolved with a seed: a grade 1 blueprint of the family the seed picks; null if the items are missing. */
    public static ItemStack resolve(ItemStack blank, long seed) {
        String pick = BlueprintData.KINDS.get((int) Math.floorMod(DynMath.mix(seed), (long) BlueprintData.KINDS.size()));
        return make(pick, BlueprintData.MIN_GRADE, seed, "craft");
    }

    /** A new blueprint of a family; null when the family's item is not registered. */
    public static ItemStack make(String kind, int grade, long seed, String source) {
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("ashfall", "blueprint_" + kind));
        if (item == null || item == net.minecraft.world.item.Items.AIR) return null;
        ItemStack out = new ItemStack(item);
        BlueprintData.create(out, kind, grade, seed, source);
        return out;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = BlueprintData.of(stack);
        if (t == null) {
            tooltip.accept(Component.translatable("item.ashfall.blueprint.unresolved"));
            return;
        }
        int grade = BlueprintData.grade(t);
        tooltip.accept(Component.translatable("item.ashfall.blueprint.grade", grade, BlueprintData.gradeName(grade)));
        tooltip.accept(Component.translatable("item.ashfall.blueprint.quality", BlueprintData.quality(t) / 10.0,
                BlueprintData.steps(t)));
        tooltip.accept(Component.translatable("item.ashfall.blueprint.tier", BlueprintData.tierName(BlueprintData.tier(t))));
        tooltip.accept(Component.translatable("item.ashfall.blueprint.seed", Long.toHexString(BlueprintData.seed(t)).toUpperCase()));
    }

    /** The seed of a world, 0 on the client. */
    private static final class ServerSeed {
        static long of(Level level) {
            return level instanceof net.minecraft.server.level.ServerLevel s ? s.getSeed() : 0L;
        }
    }
}
