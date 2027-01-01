package com.ashfall.core.machine;

import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.HashMap;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.api.widget.IWidget;
import org.jetbrains.annotations.NotNull;
import com.ashfall.core.common.AutoSync;
import com.gregtechceu.gtceu.api.capability.IOpticalComputationProvider;
import com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableComputationContainer;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.DataBankMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.DataAccessHatchMachine;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;

import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Network Node: the Data Bank's structure and power use (it is a Data Bank underneath, so its data hatches take sticks,
 * orbs and modules the same way), but the data items store computation. Every Data Stick holds
 * {@link #STICK_CWU} CWU, a Data Orb {@link #ORB_CWU}, a Data Module {@link #MODULE_CWU}, in up to nine data hatches.
 * <p>
 * It is a computation source (a GT {@link IOpticalComputationProvider}) that, unlike the Network Switch, keeps what it
 * is given: computation reception hatches (optical or wireless) fill the store, up to {@link #FILL_RATE} CWU/t, from
 * whatever sits behind them; computation transmission hatches give it out again, up to {@link #OUT_RATE} CWU/t, from
 * the store. The stored amount is saved with the controller. It only works while the bank is powered. Taking items
 * out of the hatches lowers the capacity, and the store with it.
 */
public class NetworkNodeMachine extends DataBankMachine implements IOpticalComputationProvider, ITextPage {

    public static final long STICK_CWU = 1_000;
    public static final long ORB_CWU = 10_000;
    public static final long MODULE_CWU = 100_000;
    /** CWU/t the node takes in from its reception hatches / gives out through its transmission hatches. */
    public static final int FILL_RATE = 256;
    public static final int OUT_RATE = 1024;
    /** Ticks between two capacity counts. */
    private static final int COUNT_INTERVAL = 10;

    @SaveField
    @SyncToClient
    private long stored;
    @SyncToClient
    private long capacity;

    public NetworkNodeMachine(BlockEntityCreationInfo holder) {
        super(holder);
        AutoSync.attach(this);
    }

    public long getStored() {
        return stored;
    }

    public long getCapacity() {
        return capacity;
    }

    /** CWU of the data items in the data hatches. */
    private long countCapacity() {
        long total = 0;
        for (var part : getParts()) {
            if (!(part instanceof DataAccessHatchMachine hatch)) continue;
            for (int i = 0; i < hatch.importItems.getSlots(); i++) {
                total += valueOf(hatch.importItems.getStackInSlot(i));
            }
        }
        return total;
    }

    private static long valueOf(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"gtceu".equals(key.getNamespace())) return 0;
        return switch (key.getPath()) {
            case "data_stick" -> STICK_CWU * stack.getCount();
            case "data_orb" -> ORB_CWU * stack.getCount();
            case "data_module" -> MODULE_CWU * stack.getCount();
            default -> 0;
        };
    }

    @Override
    public void formStructure(@NotNull String name) {
        super.formStructure(name);
        if (!isFormed() || !name.equals(DEFAULT_STRUCTURE)) return;
        capacity = countCapacity();
        stored = Math.min(stored, capacity);
    }

    @Override
    public void invalidateStructure(String name) {
        super.invalidateStructure(name);
        if (!name.equals(DEFAULT_STRUCTURE)) return;
        // the stored computation stays with the controller: the items are still in the hatches
        capacity = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (!isFormed()) return;
        if (getOffsetTimer() % COUNT_INTERVAL == 0) {
            long counted = countCapacity();
            if (counted != capacity || stored > counted) {
                capacity = counted;
                stored = Math.min(stored, capacity);
                setChanged();
            }
        }
        if (!working() || stored >= capacity) return;
        // fill: from the reception hatches (not the transmission ones, which would ask this node itself)
        long before = stored;
        for (var handler : getCapabilitiesFlat(IO.IN, CWURecipeCapability.CAP)) {
            if (stored >= capacity) break;
            if (handler instanceof NotifiableComputationContainer container && !container.isTransmitter()) {
                int want = (int) Math.min(FILL_RATE, capacity - stored);
                Set<IOpticalComputationProvider> seen = new HashSet<>();
                seen.add(this);
                stored += Math.max(0, container.requestCWUt(want, false, seen, new HashMap<>()));
            }
        }
        if (stored != before) setChanged();
    }

    /** Powered and switched on. */
    private boolean working() {
        return isFormed() && isWorkingEnabled() && getRecipeLogic().isActive();
    }

    //////////////////////////////////////
    // ****** Computation source ******//
    //////////////////////////////////////

    @Override
    public int requestCWUt(int cwut, boolean simulate, Set<IOpticalComputationProvider> seen, Map<IOpticalComputationProvider, Object> simulation) {
        seen.add(this);
        if (!working() || cwut <= 0) return 0;
        // several hatches may ask in one simulation: what it gave the others is not there any more
        long taken = simulate && simulation.get(this) instanceof Long before ? before : 0;
        int give = (int) Math.max(0, Math.min(Math.min(cwut, OUT_RATE), stored - taken));
        if (simulate) simulation.put(this, taken + give);
        if (!simulate && give > 0) {
            stored -= give;
            setChanged();
        }
        return give;
    }

    @Override
    public int getMaxCWUt(Set<IOpticalComputationProvider> seen, Map<IOpticalComputationProvider, Object> simulation) {
        seen.add(this);
        return working() ? (int) Math.min(OUT_RATE, stored) : 0;
    }

    @Override
    public boolean canBridge(Set<IOpticalComputationProvider> seen, Map<IOpticalComputationProvider, Object> simulation) {
        seen.add(this);
        return true;
    }

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        List<IWidget> widgets = super.getWidgetsForDisplay(syncManager);
        widgets.add(textWidget("text", syncManager));
        return widgets;
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        if (!isFormed()) return;
        textList.add(Component.translatable("ashfall.network_node.stored", FormattingUtil.formatNumbers(stored),
                FormattingUtil.formatNumbers(capacity)).withStyle(ChatFormatting.AQUA));
        textList.add(Component.translatable("ashfall.network_node.rates", FILL_RATE, OUT_RATE)
                .withStyle(ChatFormatting.GRAY));
    }
}
