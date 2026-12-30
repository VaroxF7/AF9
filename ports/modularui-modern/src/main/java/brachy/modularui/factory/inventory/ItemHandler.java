package brachy.modularui.factory.inventory;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemUtil;

/**
 * An {@link InventoryType} implementation for {@link ItemStacksResourceHandler}.
 */
public abstract class ItemHandler extends InventoryType<Void> {

    public ItemHandler(String id) {
        super(id);
    }

    public abstract ItemStacksResourceHandler getInventory(Player player);

    @Override
    public ItemStack getStackInSlot(Player player, Void context, int index) {
        return ItemUtil.getStack(getInventory(player), index);
    }

    @Override
    public void setStackInSlot(Player player, Void context, int index, ItemStack stack) {
        getInventory(player).set(index, ItemResource.of(stack), stack.getCount());
    }

    public int getSlotCount(Player player) {
        return getInventory(player).size();
    }

    @Override
    public boolean visitAll(Player player, InventoryVisitor<Void> visitor) {
        for (int i = 0, n = getSlotCount(player); i < n; ++i) {
            ItemStack stackInSlot = getStackInSlot(player, null, i);
            if (visitor.visit(this, null, i, stackInSlot)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void writeContext(FriendlyByteBuf byteBuf, Void context) {}

    @Override
    public Void readContext(FriendlyByteBuf byteBuf) {
        return null;
    }
}
