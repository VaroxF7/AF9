package brachy.modularui.core.mixins.client;

import brachy.modularui.api.IMuiScreen;
import brachy.modularui.screen.IClickableContainerScreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin implements IClickableContainerScreen {

    @Shadow
    @Final
    protected AbstractContainerMenu menu;
    @Shadow
    private ItemStack lastQuickMoved;

    @Unique
    private Slot modularui$clickedSlot;
    @Unique
    private Slot modularui$hoveredSlot;
    @Unique
    private Map<Slot, SlotWidget> modularui$slotWidgets;

    @Shadow
    protected abstract @Nullable SlotWidget getHoveredSlot();

    @Shadow
    protected abstract void slotClicked(@Nullable SlotWidget slotWidget, int slotId, int buttonNum,
                                        ContainerInput containerInput);

    /**
     * Mixin into ModularUI screen wrapper to return the true hovered slot.
     * Vanilla only ever asks for the slot at the current mouse position.
     * That's why we can just return the current hovered slot.
     */
    @Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
    private void modularui$getSlot(CallbackInfoReturnable<SlotWidget> cir) {
        if (this.modularui$clickedSlot != null) {
            cir.setReturnValue(modularui$getSlotWidget(this.modularui$clickedSlot));
        } else if (this instanceof IMuiScreen) {
            cir.setReturnValue(this.modularui$hoveredSlot == null ? null :
                    modularui$getSlotWidget(this.modularui$hoveredSlot));
        }
    }

    /**
     * ModularUI has its own slot widgets, the vanilla ones would catch input at wrong positions.
     */
    @Inject(method = "updateSlotWidgets", at = @At("HEAD"), cancellable = true)
    private void modularui$noVanillaSlotWidgets(CallbackInfo ci) {
        if (this instanceof IMuiScreen) ci.cancel();
    }

    /**
     * Shift + double click moves all similar stacks. Vanilla searches these in its own slot widgets,
     * which don't exist in ModularUI screens.
     */
    @Inject(method = "handleDoublePress", at = @At("HEAD"), cancellable = true)
    private void modularui$handleDoublePress(@Nullable SlotWidget slotWidget, boolean isDoublePress,
                                             boolean hasShiftDown, int button, CallbackInfoReturnable<Boolean> cir) {
        if (!(this instanceof IMuiScreen) || slotWidget == null || !isDoublePress || !hasShiftDown || button != 0 ||
                this.lastQuickMoved.isEmpty() ||
                !this.menu.canTakeItemForPickAll(ItemStack.EMPTY, slotWidget.slot())) {
            return;
        }
        for (Slot target : List.copyOf(this.menu.slots)) {
            if (target.mayPickup(Minecraft.getInstance().player) && target.hasItem() &&
                    target.isSameInventory(slotWidget.slot()) &&
                    AbstractContainerMenu.canItemQuickReplace(target, this.lastQuickMoved, true)) {
                slotClicked(modularui$getSlotWidget(target), target.index, button, ContainerInput.QUICK_MOVE);
            }
        }
        cir.setReturnValue(true);
    }

    @Override
    public void modularui$setClickedSlot(@Nullable Slot slot) {
        this.modularui$clickedSlot = slot;
    }

    @Override
    public @Nullable Slot modularui$getClickedSlot() {
        return this.modularui$clickedSlot;
    }

    @Override
    public void modularui$setHoveredSlot(@Nullable Slot slot) {
        this.modularui$hoveredSlot = slot;
    }

    @Override
    public @Nullable Slot modularui$getHoveredSlot() {
        if (this instanceof IMuiScreen) return this.modularui$hoveredSlot;
        SlotWidget widget = getHoveredSlot();
        return widget == null ? null : widget.slot();
    }

    @Override
    public SlotWidget modularui$getSlotWidget(Slot slot) {
        if (this.modularui$slotWidgets == null) this.modularui$slotWidgets = new IdentityHashMap<>();
        return this.modularui$slotWidgets.computeIfAbsent(slot, s -> {
            Minecraft mc = Minecraft.getInstance();
            return new SlotWidget(s, mc, 0, 0, 0, SlotWidget.defaultTooltip(mc));
        });
    }
}
