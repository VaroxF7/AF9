package brachy.modularui.widgets.slot;

import brachy.modularui.core.mixins.common.SlotAccessor;
import brachy.modularui.value.sync.ItemSlotSyncHandler;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.PlayerInventoryWrapper;
import net.neoforged.neoforge.transfer.item.ResourceHandlerSlot;

import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * The base class for slots in a modular ui.
 * It represents an interface between a player (via gui) and a slot in a {@link ResourceHandler} that exists
 * on server and client.
 */
public class ModularSlot extends ResourceHandlerSlot {

    public static final Comparator<ModularSlot> SHIFT_CLICK_PRIORITY = Comparator.comparingInt(
            slot -> Objects.requireNonNull(slot.getSlotGroup()).getShiftClickPriority());

    @Getter
    private final IndexModifier<ItemResource> slotModifier;
    @Getter
    @Setter(onMethod_ = { @ApiStatus.Internal })
    private boolean enabled = true;
    @Getter
    private boolean canTake = true, canPut = true, canDragInto = true;
    @Getter
    private Predicate<ItemStack> filter = stack -> true;
    private IOnSlotChanged changeListener = IOnSlotChanged.DEFAULT;
    @Getter
    private boolean ignoreMaxStackSize = false;
    @Getter
    private @Nullable String slotGroupName = null;
    @Getter
    private @Nullable SlotGroup slotGroup = null;
    @Getter
    private boolean phantom = false;

    private ItemSlotSyncHandler syncHandler = null;

    public static ModularSlot playerSlot(PlayerInventoryWrapper inv, int index, Player player) {
        return new ModularSlot(inv, index, player);
    }

    public static ModularSlot playerOffhandSlot(Player player) {
        return new ModularSlot(PlayerInventoryWrapper.of(player), Inventory.SLOT_OFFHAND, player);
    }

    /**
     * Creates a ModularSlot backed by an {@link ItemStacksResourceHandler}.
     */
    public ModularSlot(ItemStacksResourceHandler itemHandler, int index) {
        this(itemHandler, itemHandler::set, index);
    }

    /**
     * Creates a ModularSlot backed by a {@link ResourceHandler} whose contents can also be set directly.
     */
    public <H extends ResourceHandler<ItemResource> & IndexModifier<ItemResource>> ModularSlot(H itemHandler, int index) {
        this(itemHandler, itemHandler, index);
    }

    /**
     * Creates a ModularSlot backed by a {@link ResourceHandler} and {@link IndexModifier}.
     */
    public ModularSlot(ResourceHandler<ItemResource> itemHandler, IndexModifier<ItemResource> slotModifier, int index) {
        super(itemHandler, slotModifier, index, Integer.MIN_VALUE, Integer.MIN_VALUE, Slot.Section.CONTAINER);
        this.slotModifier = slotModifier;
        validateIndex(itemHandler, index);
        if (isPlayerInvWrapper(itemHandler)) {
            throw new IllegalArgumentException("This constructor must NOT use player inventory wrapper.");
        }
    }

    protected ModularSlot(PlayerInventoryWrapper itemHandler, int index, Player player) {
        super(itemHandler,
                (slotIdx, resource, amount) -> player.getInventory().setItem(slotIdx, resource.toStack(amount)),
                index, Integer.MIN_VALUE, Integer.MIN_VALUE,
                index < 9 ? Slot.Section.HOTBAR : (index < 36 ? Slot.Section.INVENTORY : Slot.Section.EQUIPMENT));
        this.slotModifier = (slotIdx, resource, amount) -> player.getInventory().setItem(slotIdx, resource.toStack(amount));
        validateIndex(itemHandler, index);
        ((SlotAccessor) this).setContainer(player.getInventory());
    }

    @ApiStatus.Internal
    public void initialize(ItemSlotSyncHandler syncManager, boolean phantom) {
        this.syncHandler = syncManager;
        this.phantom = phantom;
    }

    @ApiStatus.Internal
    public void dispose() {
        this.syncHandler = null;
        this.phantom = false;
    }

    public boolean isInitialized() {
        return this.syncHandler != null;
    }

    public @NotNull ResourceHandler<ItemResource> getItemHandler() {
        return getResourceHandler();
    }

    @Override
    public boolean mayPlace(@NotNull ItemStack stack) {
        return this.canPut && !stack.isEmpty() && this.filter.test(stack) && super.mayPlace(stack);
    }

    @Override
    public boolean mayPickup(Player playerIn) {
        return this.canTake && super.mayPickup(playerIn);
    }

    public boolean canDragIntoSlot() {
        return this.canDragInto;
    }

    @Override
    public int getMaxStackSize(@NotNull ItemStack stack) {
        return this.ignoreMaxStackSize ? getMaxStackSize() : super.getMaxStackSize(stack);
    }

    @Override
    protected void setStackCopy(ItemStack stack) {
        super.setStackCopy(stack);
        if (this.syncHandler != null) {
            this.syncHandler.checkUpdate();
        }
    }

    public void onSlotChangedReal(ItemStack oldStack, ItemStack newStack, boolean client, boolean init) {
        if (this.slotGroup != null) {
            this.slotGroup.slotChanged(this);
        }
        this.changeListener.onChange(oldStack, newStack, client, init);
        if (!init && isInitialized()) {
            getSyncHandler().getSyncManager().getContainer().onSlotChanged(this, oldStack, newStack);
        }
    }

    public void onCraftShiftClick(Player playerIn, ItemStack itemStack) {}

    @Override
    public boolean isActive() {
        return this.isEnabled();
    }

    public @NotNull ItemSlotSyncHandler getSyncHandler() {
        if (this.syncHandler == null) {
            throw new IllegalStateException("ModularSlot is not yet initialized");
        }
        return this.syncHandler;
    }

    protected Player getPlayer() {
        return getSyncHandler().getSyncManager().getPlayer();
    }

    @Override
    public boolean isSameInventory(@NotNull Slot other) {
        return other instanceof ResourceHandlerSlot slotItemHandler &&
                slotItemHandler.getResourceHandler() == this.getResourceHandler();
    }

    public ModularSlot filter(Predicate<ItemStack> filter) {
        this.filter = filter != null ? filter : stack -> true;
        return this;
    }

    public ModularSlot changeListener(IOnSlotChanged changeListener) {
        this.changeListener = changeListener != null ? changeListener : IOnSlotChanged.DEFAULT;
        return this;
    }

    public ModularSlot accessibility(boolean canPut, boolean canTake) {
        this.canPut = canPut;
        this.canTake = canTake;
        return this;
    }

    public ModularSlot canPut(boolean canPut) {
        this.canPut = canPut;
        return this;
    }

    public ModularSlot canTake(boolean canTake) {
        this.canTake = canTake;
        return this;
    }

    public ModularSlot canDragInto(boolean canDragInto) {
        this.canDragInto = canDragInto;
        return this;
    }

    @ApiStatus.Experimental
    public ModularSlot ignoreMaxStackSize(boolean ignoreMaxStackSize) {
        this.ignoreMaxStackSize = ignoreMaxStackSize;
        return this;
    }

    public ModularSlot slotGroup(String slotGroup) {
        this.slotGroupName = slotGroup;
        return this;
    }

    public ModularSlot slotGroup(SlotGroup slotGroup) {
        if (this.slotGroup == slotGroup) return this;
        if (this.slotGroup != null) {
            this.slotGroup.removeSlot(this);
        }
        this.slotGroup = slotGroup;
        if (this.slotGroup != null) {
            this.slotGroup.addSlot(this);
        }
        return this;
    }

    public ModularSlot singletonSlotGroup(int shiftClickPriority) {
        this.slotGroupName = null;
        return slotGroup(SlotGroup.singleton(toString(), shiftClickPriority));
    }

    public ModularSlot singletonSlotGroup() {
        return singletonSlotGroup(SlotGroup.STORAGE_SLOT_PRIO);
    }

    public static boolean isPlayerSlot(Slot slot) {
        return slot.container instanceof Inventory ||
                (slot instanceof ResourceHandlerSlot rhs && rhs.getResourceHandler() instanceof PlayerInventoryWrapper);
    }

    public static Player getPlayerFromInventorySlot(Slot slot) {
        return slot.container instanceof Inventory inv ? inv.player : null;
    }

    public static boolean isPlayerInvWrapper(ResourceHandler<ItemResource> itemHandler) {
        return itemHandler instanceof PlayerInventoryWrapper;
    }

    private static void validateIndex(ResourceHandler<ItemResource> itemHandler, int index) {
        if (index < 0 || index >= itemHandler.size()) {
            throw new IllegalArgumentException("Tried to create a slot with invalid index " + index +
                    ". Valid index range is [0," + itemHandler.size() + ")");
        }
    }

    public static boolean onlyAmountChanged(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b) && a.getCount() != b.getCount();
    }
}
