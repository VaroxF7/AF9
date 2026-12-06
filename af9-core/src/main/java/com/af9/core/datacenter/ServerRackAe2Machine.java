package com.af9.core.datacenter;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.integration.ae2.machine.feature.IGridConnectedMachine;
import com.gregtechceu.gtceu.integration.ae2.machine.trait.GridNodeHolder;

import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IManagedGridNode;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.ISaveProvider;
import appeng.api.storage.cells.StorageCell;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The server rack where AE2 is installed: it replaces the ME Drive. The rack is an AE2 grid node (GregTech's own grid node holder,
 * as the ME hatches have) that provides the storage of its <b>Storage Bay Modules</b>:
 * <ul>
 * <li>A bay's cells ({@link RackModuleType#CELL_SLOTS}, set in the module's screen) are mounted into the network while the bay
 * runs: the module is switched on, the rack has power and is not overheated.</li>
 * <li>A rack joins the AE2 network only with a running <b>Network Module</b>: one serves up to
 * {@link RackModuleType#STORAGE_PER_NETWORK} Storage Bays of its tall rack (a tall rack takes 5 Storage Bays, so 5 + 1 fill its
 * six bays). Without one, none of its storage is mounted.</li>
 * <li>Each running Storage Bay and Network Module uses 1 computing unit (CU) of the rack network, its port: without the CU
 * ({@link #cuSatisfied}) the storage is not mounted.</li>
 * <li>A tall rack is one participant: only its lower half is the grid node (cables connect to it), and it mounts the cells of both
 * halves. The front, where the modules are, never connects to a cable (like the power and fluid inputs).</li>
 * </ul>
 * Not tested in the game yet.
 */
public class ServerRackAe2Machine extends ServerRackMachine implements IGridConnectedMachine, IStorageProvider, ISaveProvider {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(ServerRackAe2Machine.class,
            ServerRackMachine.MANAGED_FIELD_HOLDER);

    private final GridNodeHolder nodeHolder;
    /** Whether the rack's node is on a powered network (for the screen). */
    @DescSynced
    private boolean online;
    /** Server: what was mounted last (to ask AE2 to remount only when it changes). */
    private int mountSignature = Integer.MIN_VALUE;
    private boolean cellsChanged;

    public ServerRackAe2Machine(IMachineBlockEntity holder) {
        super(holder);
        this.nodeHolder = new GridNodeHolder(this);
        this.nodeHolder.getMainNode().addService(IStorageProvider.class, this);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    // ---- grid node ---------------------------------------------------------------------------------------------------

    @Override
    public IManagedGridNode getMainNode() {
        return nodeHolder.getMainNode();
    }

    @Override
    public boolean isOnline() {
        return online;
    }

    @Override
    public boolean meOnline() {
        return primaryOnline();
    }

    /** Whether the node of this rack's tall rack (the lower half) is on a powered network. */
    private boolean primaryOnline() {
        return primary().online;
    }

    /** Client and server: the lower half holds the node; whether this bay is among the mounted ones (worked out from the synced state). */
    @Override
    public boolean meMounted(int slot) {
        if (!primaryOnline() || !cuSatisfied()) return false;
        int allowed = runningNetworkModules() * RackModuleType.STORAGE_PER_NETWORK;
        int count = 0;
        for (ServerRackMachine half : halves()) {
            for (int bay = 0; bay < half.slots; bay++) {
                if (half.moduleAt(bay) == RackModuleType.STORAGE && half.isRunning(bay)) {
                    if (half == this && bay == slot) return count < allowed;
                    count++;
                }
            }
        }
        return false;
    }

    @Override
    public void setOnline(boolean online) {
        if (this.online != online) {
            this.online = online;
            markDirty();
        }
    }

    @Override
    public void saveChanges() {
        onChanged();
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        IGridConnectedMachine.super.onMainNodeStateChanged(reason);
        onStorageChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        updateExposure();
    }

    @Override
    public void setFrontFacing(Direction facing) {
        super.setFrontFacing(facing);
        updateExposure();
    }

    @Override
    public void refreshStack() {
        super.refreshStack();
        updateExposure();
        onStorageChanged();
    }

    /** The node is exposed on every side but the front, and only on the lower half (or a single rack) of a tall rack. */
    private void updateExposure() {
        if (isRemote()) return;
        EnumSet<Direction> sides = EnumSet.noneOf(Direction.class);
        if (stack() != Stack.UPPER) {
            sides = EnumSet.allOf(Direction.class);
            sides.remove(getFrontFacing());
        }
        getMainNode().setExposedOnSides(sides);
    }

    // ---- storage -------------------------------------------------------------------------------------------------------

    @Override
    public boolean acceptsCell(ItemStack stack) {
        return !stack.isEmpty() && StorageCells.isCellHandled(stack);
    }

    /**
     * AE2 runs on computing units here, not on AE power: every member of the grid (every block with a node, this rack included)
     * costs exactly 1 CU, and the CU come from the Computing Modules of the racks in the grid, less what their hosting uses.
     * Short of CU the racks of the grid give no storage to it.
     */
    @Override
    public boolean cuSatisfied() {
        if (!super.cuSatisfied()) return false;
        var grid = getMainNode().getGrid();
        return grid == null || gridPowered(grid);
    }

    /**
     * Whether a grid has what it runs on: at least one server rack in it, and CU for every member. Without a rack, or short of CU,
     * the grid is unpowered (its devices, the ME Controller too, are offline). See {@code EnergyServiceMixin}, which makes this
     * the grid's power state.
     */
    public static boolean gridPowered(appeng.api.networking.IGrid grid) {
        int racks = 0, have = 0;
        java.util.Set<ServerRackMachine> seen = new java.util.HashSet<>();
        for (var node : grid.getNodes()) {
            if (node.getOwner() instanceof ServerRackMachine rack) {
                racks++;
                for (ServerRackMachine half : rack.halves()) {
                    if (seen.add(half)) have += half.cuTotal() - half.cuUsed();
                }
            }
        }
        return racks > 0 && have >= grid.size();
    }

    /** The rack that holds the grid node of this one's tall rack: the lower half, or the rack itself. */
    private ServerRackAe2Machine primary() {
        if (stack() == Stack.UPPER && partner() instanceof ServerRackAe2Machine lower) return lower;
        return this;
    }

    @Override
    protected void onCellsChanged() {
        primary().cellsChanged = true;
        super.onCellsChanged();
    }

    /** The racks' bays that give their cells to the network now: (rack, bay), the upper half first, at most 5 for each Network Module. */
    private List<Object[]> mountedBays() {
        List<Object[]> out = new ArrayList<>();
        if (stack() == Stack.UPPER || !getMainNode().isOnline() || !cuSatisfied()) return out;
        int allowed = runningNetworkModules() * RackModuleType.STORAGE_PER_NETWORK;
        for (ServerRackMachine half : halves()) {
            for (int bay = 0; bay < half.slots && out.size() < allowed; bay++) {
                if (half.moduleAt(bay) == RackModuleType.STORAGE && half.isRunning(bay)) out.add(new Object[] { half, bay });
            }
        }
        return out;
    }

    @Override
    public void mountInventories(IStorageMounts mounts) {
        double drain = 0;
        for (Object[] entry : mountedBays()) {
            ServerRackMachine half = (ServerRackMachine) entry[0];
            int bay = (Integer) entry[1];
            for (int i = 0; i < RackModuleType.CELL_SLOTS; i++) {
                ItemStack stack = half.cells.getStackInSlot(bay * RackModuleType.CELL_SLOTS + i);
                if (stack.isEmpty() || !StorageCells.isCellHandled(stack)) continue;
                StorageCell cell = StorageCells.getCellInventory(stack, half::onChanged);
                if (cell == null) continue;
                mounts.mount(cell, 0);
                drain += cell.getIdleDrain();
            }
        }
        // the rack itself (its computing is on GT power); the cells' idle drain is the AE network's
        getMainNode().setIdlePowerUsage(1.0 + drain);
    }

    @Override
    protected void onStorageChanged() {
        if (nodeHolder == null || isRemote()) return;
        primary().remountIfChanged();
    }

    private void remountIfChanged() {
        int signature = 17;
        for (Object[] entry : mountedBays()) {
            signature = signature * 31 + System.identityHashCode(entry[0]) * 7 + (Integer) entry[1];
        }
        signature = signature * 31 + (getMainNode().isOnline() ? 1 : 0);
        signature = signature * 31 + (cuSatisfied() ? 1 : 0);
        if (signature != mountSignature || cellsChanged) {
            mountSignature = signature;
            cellsChanged = false;
            IStorageProvider.requestUpdate(getMainNode());
        }
    }
}
