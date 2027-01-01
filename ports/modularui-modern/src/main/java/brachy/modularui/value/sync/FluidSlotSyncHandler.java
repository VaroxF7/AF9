package brachy.modularui.value.sync;

import brachy.modularui.utils.MouseData;
import brachy.modularui.utils.handlers.fluid.FluidTankHandler;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.SoundAction;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.StacksResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@Accessors(fluent = true, chain = true)
public class FluidSlotSyncHandler extends ValueSyncHandler<RegistryFriendlyByteBuf, FluidStack, FluidSlotSyncHandler> {

    public static final int UNKNOWN_TANK_INDEX = -1;

    public static final int SYNC_CLICK = 1;
    public static final int SYNC_SCROLL = 2;
    public static final int SYNC_CONTROLS_AMOUNT = 3;

    private @NotNull FluidStack cache = FluidStack.EMPTY;
    @Getter
    private final ResourceHandler<FluidResource> fluidTank;
    private final ResourceHandler<FluidResource> fluidHandler;
    @Accessors(fluent = false)
    @Getter
    private final int tankIndex;
    @Getter
    @Setter
    private boolean canFillSlot = true, canDrainSlot = true, phantom = false;
    @Getter
    private boolean controlsAmount = true;
    @Nullable
    private FluidStack lastStoredPhantomFluid;

    public FluidSlotSyncHandler(ResourceHandler<FluidResource> fluidTank) {
        this(fluidTank, 0, UNKNOWN_TANK_INDEX);
        allowC2S();
    }

    public FluidSlotSyncHandler(ResourceHandler<FluidResource> fluidHandler, int index) {
        this(fluidHandler, index, index);
        allowC2S();
    }

    private FluidSlotSyncHandler(ResourceHandler<FluidResource> fluidHandler, int effectiveIndex, int reportedIndex) {
        this.fluidTank = FluidTankHandler.getTankFluidHandler(fluidHandler, effectiveIndex);
        this.fluidHandler = this.fluidTank;
        this.tankIndex = reportedIndex;
    }

    public FluidStack getFluid() {
        return this.fluidTank.size() > 0 ? FluidUtil.getStack(this.fluidTank, 0) : FluidStack.EMPTY;
    }

    public int getCapacity() {
        return this.fluidTank.size() > 0 ? this.fluidTank.getCapacityAsInt(0, FluidResource.EMPTY) : 0;
    }

    @Nullable
    @Override
    public FluidStack getValue() {
        return this.cache;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void setValue(@NotNull FluidStack value, boolean setSource, boolean sync) {
        this.cache = value.copy();
        if (setSource && this.fluidTank.size() > 0) {
            if (this.fluidTank instanceof StacksResourceHandler<?, ?> stacksHandler) {
                ((StacksResourceHandler<FluidStack, FluidResource>) stacksHandler).set(0, FluidResource.of(value),
                        value.getAmount());
            } else if (this.fluidTank instanceof IndexModifier<?> modifier) {
                ((IndexModifier<FluidResource>) modifier).set(0, FluidResource.of(value), value.getAmount());
            } else {
                try (var tx = Transaction.openRoot()) {
                    FluidResource existing = this.fluidTank.getResource(0);
                    int existingAmt = this.fluidTank.getAmountAsInt(0);
                    if (!existing.isEmpty() && existingAmt > 0) {
                        this.fluidTank.extract(0, existing, existingAmt, tx);
                    }
                    if (!value.isEmpty()) {
                        this.fluidTank.insert(0, FluidResource.of(value), value.getAmount(), tx);
                    }
                    tx.commit();
                }
            }
        }
        onValueChanged();
        if (sync) sync();
    }

    public boolean needsSync() {
        FluidStack current = getFluid();
        if (current == this.cache) return false;
        if (current.isEmpty() && this.cache.isEmpty()) return false;
        return !FluidStack.matches(current, this.cache);
    }

    @Override
    public boolean updateCacheFromSource(boolean isFirstSync) {
        if (isFirstSync || needsSync()) {
            setValue(getFluid(), false, false);
            return true;
        }
        return false;
    }

    @Override
    public Class<FluidStack> getValueType() {
        return FluidStack.class;
    }

    @Override
    public void notifyUpdate() {
        setValue(getFluid(), false, true);
    }

    @Override
    public void write(RegistryFriendlyByteBuf buffer) {
        FluidStack.OPTIONAL_STREAM_CODEC.encode(buffer, this.cache);
    }

    @Override
    public void read(RegistryFriendlyByteBuf buffer) {
        setValue(FluidStack.OPTIONAL_STREAM_CODEC.decode(buffer), true, false);
    }

    @Override
    public void readOnClient(int id, RegistryFriendlyByteBuf buf) {
        if (id == SYNC_VALUE) {
            read(buf);
        } else if (id == SYNC_CONTROLS_AMOUNT) {
            this.controlsAmount = buf.readBoolean();
        }
    }

    @Override
    public void readOnServer(int id, RegistryFriendlyByteBuf buf) {
        if (id == SYNC_VALUE) {
            if (this.phantom) {
                read(buf);
            }
        } else if (id == SYNC_CLICK) {
            if (this.phantom) {
                tryClickPhantom(MouseData.readPacket(buf));
            } else {
                tryClickContainer(MouseData.readPacket(buf));
            }
        } else if (id == SYNC_SCROLL) {
            if (this.phantom) {
                tryScrollPhantom(MouseData.readPacket(buf));
            } else {
                tryScroll(MouseData.readPacket(buf));
            }
        } else if (id == SYNC_CONTROLS_AMOUNT) {
            this.controlsAmount = buf.readBoolean();
        }
    }

    private void tryClickContainer(MouseData mouseData) {
        Player player = getSyncManager().getPlayer();
        ItemStack currentStack = player.containerMenu.getCarried();
        if (currentStack.isEmpty()) return;
        ItemAccess cursorAccess = ItemAccess.forPlayerCursor(player, player.containerMenu);
        if (cursorAccess.getCapability(Capabilities.Fluid.ITEM) == null) {
            return;
        }

        int maxAttempts = mouseData.shift() ? currentStack.getCount() : 1;
        if (mouseData.isLeftMouseButton()) {
            if (!this.canFillSlot || !fillSlot(player, maxAttempts, Integer.MAX_VALUE, true)) {
                if (this.canDrainSlot) drainSlot(player, maxAttempts, Integer.MAX_VALUE, true);
            }
        } else if (mouseData.isRightMouseButton() && this.canDrainSlot) {
            drainSlot(player, maxAttempts, Integer.MAX_VALUE, true);
        }
    }

    private boolean fillSlot(Player player, int maxAttempts, int maxAmount, boolean playSound) {
        if (maxAmount <= 0) return false;
        boolean performedTransfer = false;
        for (int i = 0; i < maxAttempts; i++) {
            ItemAccess access = ItemAccess.forPlayerCursor(player, player.containerMenu).oneByOne();
            ResourceHandler<FluidResource> itemFluid = access.getCapability(Capabilities.Fluid.ITEM);
            if (itemFluid == null) break;
            try (var tx = Transaction.openRoot()) {
                var moved = ResourceHandlerUtil.moveFirst(itemFluid, this.fluidHandler, r -> true, maxAmount, tx);
                if (moved == null || moved.amount() <= 0) {
                    break;
                }
                tx.commit();
                performedTransfer = true;
            }
            if (player.containerMenu.getCarried().isEmpty()) {
                break;
            }
        }
        FluidStack fluid = getFluid();
        if (performedTransfer && !fluid.isEmpty() && playSound) {
            playSound(player, fluid, SoundActions.BUCKET_EMPTY);
        }
        return performedTransfer;
    }

    private boolean drainSlot(Player player, int maxAttempts, int maxAmount, boolean playSound) {
        FluidStack currentFluid = getFluid();
        if (currentFluid.isEmpty() || maxAmount <= 0) return false;
        boolean performedTransfer = false;
        for (int i = 0; i < maxAttempts; i++) {
            ItemAccess access = ItemAccess.forPlayerCursor(player, player.containerMenu).oneByOne();
            ResourceHandler<FluidResource> itemFluid = access.getCapability(Capabilities.Fluid.ITEM);
            if (itemFluid == null) break;
            try (var tx = Transaction.openRoot()) {
                var moved = ResourceHandlerUtil.moveFirst(this.fluidHandler, itemFluid, r -> true, maxAmount, tx);
                if (moved == null || moved.amount() <= 0) {
                    break;
                }
                tx.commit();
                performedTransfer = true;
            }
            if (player.containerMenu.getCarried().isEmpty()) {
                break;
            }
        }
        if (performedTransfer && playSound) {
            playFillSound(player, currentFluid);
        }
        return performedTransfer;
    }

    private int fillTank(FluidStack toFill) {
        if (toFill.isEmpty() || this.fluidTank.size() == 0) return 0;
        try (var tx = Transaction.openRoot()) {
            int inserted = this.fluidTank.insert(0, FluidResource.of(toFill), toFill.getAmount(), tx);
            if (inserted > 0) tx.commit();
            return inserted;
        }
    }

    private int drainTank(int maxDrain) {
        if (maxDrain <= 0 || this.fluidTank.size() == 0) return 0;
        FluidResource existing = this.fluidTank.getResource(0);
        if (existing.isEmpty()) return 0;
        try (var tx = Transaction.openRoot()) {
            int extracted = this.fluidTank.extract(0, existing, maxDrain, tx);
            if (extracted > 0) tx.commit();
            return extracted;
        }
    }

    public void tryClickPhantom(MouseData mouseData) {
        Player player = getSyncManager().getPlayer();
        ItemStack currentStack = player.containerMenu.getCarried();
        FluidStack currentFluid = getFluid();
        FluidStack cellFluid = currentStack.isEmpty() ? FluidStack.EMPTY : FluidUtil.getFirstStackContained(currentStack);

        if (mouseData.isLeftMouseButton()) {
            if (this.canFillSlot) {
                if (!cellFluid.isEmpty()) {
                    if (FluidStack.isSameFluidSameComponents(cellFluid, currentFluid)) {
                        if (this.controlsAmount) {
                            fillTank(cellFluid);
                        }
                        return;
                    }
                    FluidStack copy = cellFluid.copy();
                    if (!this.controlsAmount) copy.setAmount(1);
                    setValue(copy, true, true);
                    this.lastStoredPhantomFluid = copy.copy();
                    playFillSound(player, copy);
                    return;
                }
                if (!currentFluid.isEmpty()) {
                    if (this.controlsAmount) {
                        FluidStack toFill = currentFluid.copy();
                        toFill.setAmount(FluidInstance.BUCKET_VOLUME);
                        fillTank(toFill);
                    }
                } else if (this.lastStoredPhantomFluid != null) {
                    FluidStack toFill = this.lastStoredPhantomFluid.copy();
                    toFill.setAmount(this.controlsAmount ? FluidInstance.BUCKET_VOLUME : 1);
                    fillTank(toFill);
                    playFillSound(player, toFill);
                }
                return;
            }
            if (this.canDrainSlot) {
                drainSlotPhantom(mouseData.shift(), player, currentFluid, cellFluid);
            }
            return;
        }
        if (mouseData.isRightMouseButton() && this.canDrainSlot) {
            drainSlotPhantom(mouseData.shift(), player, currentFluid, cellFluid);
        }
    }

    private void drainSlotPhantom(boolean shift, Player player, FluidStack currentFluid, FluidStack cellFluid) {
        currentFluid = currentFluid.copy();
        if (this.controlsAmount && !shift) {
            if (!cellFluid.isEmpty() && FluidStack.isSameFluidSameComponents(cellFluid, currentFluid)) {
                drainTank(cellFluid.getAmount());
                if (getFluid().isEmpty()) {
                    playSound(player, currentFluid, SoundActions.BUCKET_EMPTY);
                }
                return;
            }
            drainTank(FluidInstance.BUCKET_VOLUME);
        } else {
            drainTank(Integer.MAX_VALUE);
        }
        if (getFluid().isEmpty()) {
            playSound(player, currentFluid, SoundActions.BUCKET_EMPTY);
        }
    }

    public void tryScroll(MouseData mouseData) {
        Player player = getSyncManager().getPlayer();
        ItemStack currentStack = player.containerMenu.getCarried();
        if (currentStack.getCount() != 1) return;
        ItemAccess access = ItemAccess.forPlayerCursor(player, player.containerMenu);
        if (access.getCapability(Capabilities.Fluid.ITEM) == null) return;

        int amount = 1;
        if (mouseData.shift()) amount *= 10;
        if (mouseData.ctrl()) amount *= 100;
        if (mouseData.alt()) amount *= 1000;

        if (mouseData.isScrollUp()) {
            fillSlot(player, 1, amount, false);
        } else if (mouseData.isScrollDown()) {
            drainSlot(player, 1, amount, false);
        }
    }

    public void tryScrollPhantom(MouseData mouseData) {
        FluidStack currentFluid = getFluid();
        int amount = mouseData.mouseButton();
        if (mouseData.shift()) amount *= 10;
        if (mouseData.ctrl()) amount *= 100;
        if (mouseData.alt()) amount *= 1000;
        if (currentFluid.isEmpty()) {
            if (amount > 0 && this.lastStoredPhantomFluid != null) {
                FluidStack toFill = this.lastStoredPhantomFluid.copy();
                toFill.setAmount(this.controlsAmount ? amount : 1);
                fillTank(toFill);
                playSound(getSyncManager().getPlayer(), toFill, SoundActions.BUCKET_EMPTY);
            }
            return;
        }
        if (amount > 0 && this.controlsAmount) {
            FluidStack toFill = currentFluid.copy();
            toFill.setAmount(amount);
            fillTank(toFill);
        } else if (amount < 0) {
            currentFluid = currentFluid.copy();
            drainTank(-amount);
            if (getFluid().isEmpty()) {
                playSound(getSyncManager().getPlayer(), currentFluid, SoundActions.BUCKET_EMPTY);
            }
        }
    }

    public void playFillSound(Player player, FluidStack fluid) {
        SoundEvent sound = fluid.getFluid().getPickupSound().orElse(SoundEvents.BUCKET_FILL);
        player.level().playSound(getSyncManager().isClient() ? player : null, player.getX(), player.getY() + 0.5,
                player.getZ(), sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    public void playSound(Player player, FluidStack fluid, SoundAction action) {
        SoundEvent sound = fluid.getFluid().getSound(action);
        if (sound == null) return;
        player.level().playSound(getSyncManager().isClient() ? player : null, player.getX(), player.getY() + 0.5,
                player.getZ(), sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    public FluidSlotSyncHandler controlsAmount(boolean controlsAmount) {
        this.controlsAmount = controlsAmount;
        if (isValid()) {
            sync(SYNC_CONTROLS_AMOUNT, buffer -> buffer.writeBoolean(controlsAmount));
        }
        return this;
    }
}
