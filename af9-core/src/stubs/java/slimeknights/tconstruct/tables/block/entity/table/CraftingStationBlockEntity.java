package slimeknights.tconstruct.tables.block.entity.table;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Compile-time stand-in for Tinkers' Construct's class (not shipped). */
public abstract class CraftingStationBlockEntity {

    public abstract ItemStack getResultForPlayer(Player player);

    public abstract void takeResult(Player player, ItemStack result, int amount);
}
