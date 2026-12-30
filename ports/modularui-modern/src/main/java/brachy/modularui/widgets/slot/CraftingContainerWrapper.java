package brachy.modularui.widgets.slot;

import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A crafting inventory that wraps a {@link ResourceHandler} of {@link ItemResource}.
 */
public class CraftingContainerWrapper extends TransientCraftingContainer {

    @Getter
    private final ResourceHandler<ItemResource> delegate;
    private final IndexModifier<ItemResource> modifier;
    private final ModularCraftingSlot slot;
    private final int size;
    @Getter
    private final int startIndex;

    public CraftingContainerWrapper(ModularCraftingSlot slot, int width, int height,
                                    ItemStacksResourceHandler delegate, int startIndex) {
        this(slot, width, height, delegate, delegate::set, startIndex);
    }

    public CraftingContainerWrapper(ModularCraftingSlot slot, int width, int height,
                                    ResourceHandler<ItemResource> delegate, IndexModifier<ItemResource> modifier,
                                    int startIndex) {
        super(slot.getSyncHandler().getSyncManager().getContainer(), width, height);
        this.slot = slot;
        this.size = width * height;
        this.delegate = delegate;
        this.modifier = modifier;
        this.startIndex = startIndex;

        if (startIndex + this.size > delegate.size()) {
            throw new IllegalArgumentException("Inventory does not have enough slots for given size. Requires " +
                    (startIndex + this.size) + " slots, but only has " + delegate.size() + " slots!");
        }
    }

    @Override
    public int getContainerSize() {
        return this.size;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < this.size; i++) {
            if (!getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public @NotNull ItemStack getItem(int slot) {
        if (slot < 0 || slot >= this.size) return ItemStack.EMPTY;
        return ItemUtil.getStack(this.delegate, slot + this.startIndex);
    }

    @Override
    public void setItem(int slot, @NotNull ItemStack stack) {
        if (slot < 0 || slot >= this.size) return;
        this.setSlot(slot, stack, true);
    }

    public void setSlot(int slot, @NotNull ItemStack stack, boolean notify) {
        this.modifier.set(slot + this.startIndex, ItemResource.of(stack), stack.getCount());
        if (notify) this.notifyContainer();
    }

    @Override
    public @NotNull ItemStack removeItem(int slot, int amount) {
        if (slot < 0 || slot >= this.size || amount <= 0) return ItemStack.EMPTY;
        int idx = slot + this.startIndex;
        ItemResource resource = this.delegate.getResource(idx);
        if (resource.isEmpty()) return ItemStack.EMPTY;

        try (var tx = Transaction.openRoot()) {
            int extracted = this.delegate.extract(idx, resource, amount, tx);
            if (extracted > 0) {
                tx.commit();
                this.notifyContainer();
                return resource.toStack(extracted);
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public @NotNull ItemStack removeItemNoUpdate(int slot) {
        if (slot < 0 || slot >= this.size) return ItemStack.EMPTY;

        ItemStack stack = getItem(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        this.setSlot(slot, ItemStack.EMPTY, false);
        return stack;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < this.size; i++) {
            this.setSlot(i, ItemStack.EMPTY, false);
        }
    }

    @Override
    public @NotNull List<ItemStack> getItems() {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < this.size; i++) {
            items.add(this.getItem(i));
        }
        return items;
    }

    @Override
    public void fillStackedContents(@NotNull StackedItemContents contents) {
        for (int i = 0; i < this.size; i++) {
            contents.accountSimpleStack(this.getItem(i));
        }
    }

    public void notifyContainer() {
        this.slot.setChanged();
    }
}
