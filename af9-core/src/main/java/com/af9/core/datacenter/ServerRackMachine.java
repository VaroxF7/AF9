package com.af9.core.datacenter;

import com.af9.core.AF9Core;
import com.af9.core.network.AF9Network;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.client.model.machine.MachineRenderState;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IInteractedMachine;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.feature.IUIMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.transfer.item.CustomItemStackHandler;

import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Server Rack: a GregTech machine ({@code gtceu:server_rack}, one block, three bays) with bays for
 * {@link RackModuleType modules}.
 * <ul>
 * <li><b>Modules</b> slide in on right-click ({@link #onUse}); an empty hand on an installed module opens that module's
 * screen, on the rest of the rack the rack's screen; sneaking with an empty hand slides the module out again.</li>
 * <li><b>Heat</b>: every running module gives off heat ({@link RackModuleType#heat}, doubled overclocked). The rack cools
 * on <b>Cooling Fluid</b> (a GregTech fluid: pipes and pumps fill the rack's tank) and turns
 * it into <b>Hot Cooling Fluid</b> in its output tank ({@link #thermalStep}). Without cooling it heats up and shuts its
 * modules down at {@link #OVERHEAT} °C until it is back under {@link #RECOVER} °C.</li>
 * <li><b>Computing units</b> (CU): Computing Modules provide them, the other modules use them (a Storage Bay or a Network
 * Module 1 each: its port in the AE2 network). Racks that touch share one pool, the network ({@link #network}).</li>
 * <li><b>Power</b>: the rack takes GTCEu EU ({@link #energy}, {@link #POWER_TIER}) from every side but the front. A module is
 * <b>offline</b> after it slid in; the player switches it on, and it runs while the rack has the power for all running modules
 * ({@link #isRunning}).</li>
 * <li><b>Storage</b>: a Storage Bay Module holds {@link RackModuleType#CELL_SLOTS} AE2 cells ({@link #cells}); the AE2 side
 * (the grid node, mounting the cells) is {@code ServerRackAe2Machine}.</li>
 * <li><b>Tall rack</b>: two racks placed on top of each other (facing the same way) become one Tall Server Rack, the
 * multiblock state {@link Stack}: the two halves are drawn as one cabinet and one screen shows all six bays
 * ({@link #halves}). The modules sit in their own bays, but power, coolant, hot fluid, heat and temperature are one for the whole tall rack (the lower half runs them for both).</li>
 * </ul>
 * Spec: docs/datacenter.md. Not tested in the game yet.
 */
public class ServerRackMachine extends MetaMachine implements IUIMachine, IInteractedMachine, IMachineLife {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            ServerRackMachine.class, MetaMachine.MANAGED_FIELD_HOLDER);

    public static final int SLOTS = 3;
    /** The rack's power tier (UV voltage, 16 A: the IV and UV Co-processing Modules draw 4 A of their tier), and how many ticks of its biggest draw its buffer holds. */
    public static final int POWER_TIER = GTValues.UV;
    private static final long POWER_AMPS = 16, BUFFER_TICKS = 40;
    public static final int COOLANT_CAPACITY = 20_000;
    public static final float AMBIENT = 20F;
    /** Temperatures (°C): the modules stop above OVERHEAT and start again below RECOVER. */
    public static final int OVERHEAT = 100, RECOVER = 60;
    /** From this temperature the Computing Modules slowly lose output, down to 0 % at OVERHEAT (then the rack is off). */
    public static final int DEGRADE_FROM = 70;
    /** Cooling Fluid a heat unit takes a second (mB). */
    /** Coolant a CU of the network's use takes: 100 mB a tick (2000 a second), shared out between the racks of the network. */
    public static final int COOLANT_PER_CU_TICK = 100;
    /** Degrees above the ambient temperature a heat unit gives with no cooling at all, and the share of that left under full cooling. */
    private static final float HEAT_PER_UNIT = 4F, COOLED_LEFT = 0.15F;
    /** Most racks of one network. */
    private static final int NETWORK_LIMIT = 64;

    /** Where a rack stands in a tall rack: alone, or the lower / upper half of two stacked racks (the model's property). */
    public enum Stack implements StringRepresentable {
        SINGLE("single"), LOWER("lower"), UPPER("upper");

        private final String name;

        Stack(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** The render-state property that picks the rack's block model ({@code server_rack}, {@code _lower}, {@code _upper}). */
    public static final EnumProperty<Stack> STACK = EnumProperty.create("stack", Stack.class);

    /** Whether this rack touches a rack of the same facing at its left / right (model sides: west / east of the north-facing model). */
    public static final BooleanProperty CONNECT_W = BooleanProperty.create("connect_w"),
            CONNECT_E = BooleanProperty.create("connect_e");

    public final int slots = SLOTS;

    /** Four bits a bay (bay 0 is the top one): the module's {@link RackModuleType#code}, 0 for an empty bay. */
    @Persisted
    @DescSynced
    private int layout;
    /** Bit i: bay i is switched on; bit 8 + i: bay i is overclocked; bit 16 + i: the Hosting Module in bay i is in its 2nd mode (placeholder). */
    @Persisted
    @DescSynced
    private int flags;
    @Persisted
    @DescSynced
    private int heatTenths = (int) (AMBIENT * 10);
    @Persisted
    @DescSynced
    private boolean overheated;
    /** Percent of its output the Computing Modules still give (heat degradation). */
    @DescSynced
    private int efficiency = 100;
    /** Whether the running modules got their power last tick, and what they draw (EU/t), for the screen. */
    @DescSynced
    private boolean powered;
    @DescSynced
    private int eutDraw;

    /** Computing units of this rack, and of its network (provided / used). */
    @DescSynced
    private int cuTotal, cuUsed, netTotal, netUsed;
    /** Heat units a second now, and the fluids' content (mB), for the screen and the tooltip. */
    @DescSynced
    private int load, coolantMb, hotMb, coolantUse;
    private boolean hotWarned;

    /** The rack's power: GTCEu EU in, from any side but the front. */
    @Persisted
    public final NotifiableEnergyContainer energy;
    /** The cells of the Storage Bays: {@link RackModuleType#CELL_SLOTS} for each bay (bay b: slots b * 10 to b * 10 + 9). */
    @Persisted
    @DescSynced
    public final CustomItemStackHandler cells;

    @Persisted
    public final NotifiableFluidTank coolant;
    @Persisted
    public final NotifiableFluidTank hot;

    private TickableSubscription tickSub;

    // client only: the slide-in animation (game time each bay got its module, what the layout was last seen as)
    private final long[] slideStart = new long[8];
    private int seenLayout = -1;

    public ServerRackMachine(IMachineBlockEntity holder) {
        super(holder);
        this.coolant = new NotifiableFluidTank(this, 1, COOLANT_CAPACITY, IO.IN).setFilter(Datacenter::isCoolant);
        this.hot = new NotifiableFluidTank(this, 1, COOLANT_CAPACITY, IO.OUT).setFilter(Datacenter::isHotCoolingFluid);
        long voltage = GTValues.V[POWER_TIER];
        this.energy = NotifiableEnergyContainer.receiverContainer(this, voltage * POWER_AMPS * BUFFER_TICKS, voltage, POWER_AMPS);
        this.cells = new CustomItemStackHandler(SLOTS * RackModuleType.CELL_SLOTS) {

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                // only a bay that holds a Storage Bay Module takes cells (a shift-click must not drop them into another bay's slots)
                return moduleAt(slot / RackModuleType.CELL_SLOTS) == RackModuleType.STORAGE && acceptsCell(stack);
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            public void onContentsChanged(int slot) {
                super.onContentsChanged(slot);
                ServerRackMachine.this.onChanged();
                onCellsChanged();
            }
        };
        // inputs (power, cooling fluid) on every side but the front: back, sides, top and bottom
        java.util.function.Predicate<Direction> notFront = side -> side == null || side != getFrontFacing();
        this.energy.setSideInputCondition(notFront::test);
        this.energy.setCapabilityValidator(notFront);
        this.coolant.setCapabilityValidator(notFront);
        this.hot.setCapabilityValidator(notFront);
    }

    // ---- hooks of the AE2 side (ServerRackAe2Machine) ------------------------------------------------------------

    /** Whether a stack may go into a cell slot of a Storage Bay (an AE2 storage cell). Without AE2 nothing does. */
    public boolean acceptsCell(ItemStack stack) {
        return false;
    }

    /** Whether the rack is on a powered AE2 network (false without AE2). */
    public boolean meOnline() {
        return false;
    }

    /** Whether the Storage Bay in this bay gives its cells to the AE2 network now (false without AE2). */
    public boolean meMounted(int slot) {
        return false;
    }

    /** A cell went in or out of a Storage Bay (or its contents changed): the AE2 side remounts. */
    protected void onCellsChanged() {
        onStorageChanged();
    }

    /** The storage changed (a module, a cell, power, heat, computing units): the AE2 side remounts. Server and client. */
    protected void onStorageChanged() {}

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    // ---- bays ------------------------------------------------------------------------------------------------

    // ---- the tall rack: two racks on top of each other ---------------------------------------------------------

    private boolean stacksWith(Level level, BlockPos at) {
        return MetaMachine.getMachine(level, at) instanceof ServerRackMachine other &&
                other.getFrontFacing() == getFrontFacing();
    }

    /**
     * Where this rack stands in a tall rack. Racks of one column that face the same way pair up from the bottom: the 1st and 2nd
     * make a tall rack, the 3rd and 4th the next one, a rack left over stands alone. Worked out from the blocks, so the client
     * has the same answer as the server.
     */
    public Stack stack() {
        Level level = getLevel();
        if (level == null) return Stack.SINGLE;
        int below = 0;
        BlockPos at = getPos().below();
        while (below < 64 && stacksWith(level, at)) {
            below++;
            at = at.below();
        }
        if (below % 2 == 1) return Stack.UPPER;
        return stacksWith(level, getPos().above()) ? Stack.LOWER : Stack.SINGLE;
    }

    public boolean isTall() {
        return stack() != Stack.SINGLE;
    }

    /** The other half of the tall rack this one belongs to, if it does. */
    public @Nullable ServerRackMachine partner() {
        Level level = getLevel();
        Stack stack = stack();
        if (level == null || stack == Stack.SINGLE) return null;
        return MetaMachine.getMachine(level, stack == Stack.LOWER ? getPos().above() : getPos().below()) instanceof
                ServerRackMachine other ? other : null;
    }

    /** The racks of this one's tall rack, upper one first (just this rack when it stands alone). */
    public List<ServerRackMachine> halves() {
        ServerRackMachine other = partner();
        if (other == null) return List.of(this);
        return stack() == Stack.LOWER ? List.of(other, this) : List.of(this, other);
    }

    /** Server: sets the block model to this rack's place in a tall rack and to the racks it touches at its sides (connected textures). */
    public void refreshStack() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        MachineRenderState state = getRenderState();
        Stack now = stack();
        // model side east of the north-facing model is the facing's clockwise side
        boolean east = stacksWith(level, getPos().relative(getFrontFacing().getClockWise()));
        boolean west = stacksWith(level, getPos().relative(getFrontFacing().getCounterClockWise()));
        MachineRenderState next = state.setValue(STACK, now).setValue(CONNECT_E, east).setValue(CONNECT_W, west);
        if (next != state) setRenderState(next);
    }

    /** Server: re-pairs the whole column of racks this one is in (a rack placed or removed shifts the pairs above it). */
    public void refreshColumn() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        BlockPos at = getPos();
        int guard = 0;
        while (guard++ < 64 && MetaMachine.getMachine(level, at.below()) instanceof ServerRackMachine) at = at.below();
        guard = 0;
        while (guard++ < 128 && MetaMachine.getMachine(level, at) instanceof ServerRackMachine rack) {
            rack.refreshStack();
            at = at.above();
        }
    }

    @Override
    public void onNeighborChanged(Block block, BlockPos fromPos, boolean isMoving) {
        super.onNeighborChanged(block, fromPos, isMoving);
        if (fromPos.getX() == getPos().getX() && fromPos.getZ() == getPos().getZ() &&
                Math.abs(fromPos.getY() - getPos().getY()) == 1) {
            refreshColumn();
        } else if (fromPos.getY() == getPos().getY()) {
            refreshStack();
        }
    }

    public @Nullable RackModuleType moduleAt(int slot) {
        if (slot < 0 || slot >= slots) return null;
        return RackModuleType.ofCode((layout >> (4 * slot)) & 0xF);
    }

    public boolean isEnabled(int slot) {
        return (flags & (1 << slot)) != 0;
    }

    public boolean isOverclocked(int slot) {
        return ocLevel(slot) > 0;
    }

    /** The overclock level of the bay's module (0 = off); stored in bits 20 + 3 * slot, the old single overclock bit counts as level 1. */
    public int ocLevel(int slot) {
        RackModuleType type = moduleAt(slot);
        if (type == null) return 0;
        int level = (flags >> (20 + 3 * slot)) & 7;
        if (level == 0 && (flags & (1 << (8 + slot))) != 0) level = 1;
        return Math.min(level, type.maxOc());
    }

    /** Computing: the share of its output the rack still gives at this temperature (100 below {@link #DEGRADE_FROM}, 0 at {@link #OVERHEAT}), in percent. */
    public int computingPercent() {
        return efficiency;
    }

    private static int efficiencyAt(float temp, boolean over) {
        if (over || temp >= OVERHEAT) return 0;
        if (temp <= DEGRADE_FROM) return 100;
        return Math.round(100F * (OVERHEAT - temp) / (OVERHEAT - DEGRADE_FROM));
    }

    /** The Hosting Module's mode in the bay: 0 Crafting Calculation (an AE2 crafting CPU), 1 placeholder. */
    public int hostingMode(int slot) {
        return (flags & (1 << (16 + slot))) != 0 ? 1 : 0;
    }

    /** Whether the bay holds a Hosting Module in Crafting Calculation Mode (running or not). */
    public boolean isCraftingModule(int slot) {
        return moduleAt(slot) == RackModuleType.HOSTING && hostingMode(slot) == 0;
    }

    /** Switch the Hosting Module's mode (server). */
    public void setHostingMode(int slot, int mode) {
        if (moduleAt(slot) != RackModuleType.HOSTING) return;
        flags = mode == 0 ? flags & ~(1 << (16 + slot)) : flags | (1 << (16 + slot));
        markDirty();
        onStorageChanged();
    }

    public boolean isOverheated() {
        return overheated;
    }

    /** Whether the module in the bay is doing its work now. */
    public boolean isRunning(int slot) {
        return moduleAt(slot) != null && isEnabled(slot) && !overheated && powered;
    }

    public boolean hasPower() {
        return powered;
    }

    /** What the switched-on modules draw, EU/t (what the screen shows; 0 with none on). */
    public int powerDraw() {
        return eutDraw;
    }

    /** Whether the bay's module is switched on (and the rack not overheated), power or not. */
    public boolean wantsToRun(int slot) {
        return moduleAt(slot) != null && isEnabled(slot) && !overheated;
    }

    /** Heat of the bay's module, heat units a second (0 when off). */
    public int slotHeat(int slot) {
        RackModuleType type = moduleAt(slot);
        return type == null || !isRunning(slot) ? 0 : type.heat * type.heatFactor(ocLevel(slot));
    }

    private void setModule(int slot, @Nullable RackModuleType type) {
        layout = (layout & ~(0xF << (4 * slot))) | ((type == null ? 0 : type.code()) << (4 * slot));
        // a module is offline after it is installed: the player switches it on
        flags = flags & ~((1 << slot) | (1 << (8 + slot)) | (1 << (16 + slot)) | (7 << (20 + 3 * slot)));
        markDirty();
        onStorageChanged();
    }

    /** Switch a bay on or off (server). */
    public void setEnabled(int slot, boolean on) {
        if (moduleAt(slot) == null) return;
        flags = on ? flags | (1 << slot) : flags & ~(1 << slot);
        markDirty();
        onStorageChanged();
    }

    /** Set the overclock level of a bay (server, clamped to what the module can). */
    public void setOcLevel(int slot, int level) {
        RackModuleType type = moduleAt(slot);
        if (type == null) return;
        level = Mth.clamp(level, 0, type.maxOc());
        flags &= ~((1 << (8 + slot)) | (7 << (20 + 3 * slot)));
        if (level > 0) flags |= (1 << (8 + slot)) | (level << (20 + 3 * slot));
        markDirty();
        onStorageChanged();
    }

    /** Takes the cells out of a bay (they go to the player, or fall out of the rack). */
    private List<ItemStack> drainCells(int slot) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < RackModuleType.CELL_SLOTS; i++) {
            int at = slot * RackModuleType.CELL_SLOTS + i;
            ItemStack stack = cells.getStackInSlot(at);
            if (stack.isEmpty()) continue;
            out.add(stack.copy());
            cells.setStackInSlot(at, ItemStack.EMPTY);
        }
        return out;
    }

    /** The cells in this rack's Storage Bays (each costs 1 CU of its network). */
    public int cellCount() {
        int count = 0;
        for (int bay = 0; bay < slots; bay++) {
            if (moduleAt(bay) != RackModuleType.STORAGE) continue;
            for (int i = 0; i < RackModuleType.CELL_SLOTS; i++) {
                if (!cells.getStackInSlot(bay * RackModuleType.CELL_SLOTS + i).isEmpty()) count++;
            }
        }
        return count;
    }

    /** The Storage Bays of this rack's tall rack (both halves) with a module in them. */
    public int storageBays() {
        int count = 0;
        for (ServerRackMachine half : halves()) {
            for (int i = 0; i < half.slots; i++) if (half.moduleAt(i) == RackModuleType.STORAGE) count++;
        }
        return count;
    }

    /** The Network Modules of this rack's tall rack that run (switched on, powered, not overheated). */
    public int runningNetworkModules() {
        int count = 0;
        for (ServerRackMachine half : halves()) {
            for (int i = 0; i < half.slots; i++) if (half.moduleAt(i) == RackModuleType.NETWORK && half.isRunning(i)) count++;
        }
        return count;
    }

    private int firstFree() {
        for (int i = 0; i < slots; i++) if (moduleAt(i) == null) return i;
        return -1;
    }

    // ---- readings --------------------------------------------------------------------------------------------

    public float temperature() {
        return heatTenths / 10F;
    }

    public int cuTotal() {
        return cuTotal;
    }

    public int cuUsed() {
        return cuUsed;
    }

    public int networkTotal() {
        return netTotal;
    }

    public int networkUsed() {
        return netUsed;
    }

    /** Racks (tall racks once) that share the network's CU use. */
    public int networkRacks() {
        int n = 0;
        for (ServerRackMachine rack : network()) if (rack.stack() != Stack.UPPER) n++;
        return Math.max(1, n);
    }

    public int load() {
        return load;
    }

    public int coolantMb() {
        return coolantMb;
    }

    /** Coolant used in the last second (mB), for the screen. */
    public int coolantUse() {
        return coolantUse;
    }

    public int hotMb() {
        return hotMb;
    }

    // ---- interaction -----------------------------------------------------------------------------------------

    /** The bay a click on the rack's front landed on (0 is the top one), -1 if it was not the front. */
    public int slotAt(BlockHitResult hit) {
        if (hit.getDirection() != getFrontFacing()) return -1;
        double y = hit.getLocation().y - getPos().getY();
        double fraction = Mth.clamp(y, 0, 0.9999);
        return Mth.clamp((int) ((1 - fraction) * slots), 0, slots - 1);
    }

    @Override
    public InteractionResult onUse(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                   BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof RackModuleItem item) {
            if (!(level instanceof ServerLevel) || !(player instanceof ServerPlayer)) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            ServerRackMachine target = this;
            int slot = slotAt(hit);
            if (slot < 0 || moduleAt(slot) != null) {
                slot = firstFree();
                ServerRackMachine other = partner();
                if (slot < 0 && other != null) {
                    // this half is full: the tall rack's other half takes it
                    target = other;
                    slot = other.firstFree();
                }
            }
            if (slot < 0) {
                player.displayClientMessage(Component.translatable("af9.datacenter.rack.full"), true);
                return InteractionResult.CONSUME;
            }
            if (item.type == RackModuleType.STORAGE && storageBays() >= RackModuleType.MAX_STORAGE_PER_TALL) {
                player.displayClientMessage(Component.translatable("af9.datacenter.rack.storage_limit",
                        RackModuleType.MAX_STORAGE_PER_TALL), true);
                return InteractionResult.CONSUME;
            }
            target.setModule(slot, item.type);
            if (!player.getAbilities().instabuild) held.shrink(1);
            level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.6F, 1.6F);
            return InteractionResult.CONSUME;
        }
        if (held.isEmpty() && player.isShiftKeyDown()) {
            int slot = slotAt(hit);
            RackModuleType type = moduleAt(slot);
            if (type == null) return InteractionResult.PASS;
            if (!level.isClientSide) {
                List<ItemStack> returned = drainCells(slot);
                setModule(slot, null);
                Datacenter.give(player, type);
                for (ItemStack cell : returned) player.getInventory().placeItemBackInInventory(cell);
                level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.6F, 1.6F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    /**
     * Called by GregTech just before it opens the screen: which page the player gets (a module's if they clicked an installed
     * one with an empty hand, else the rack's) goes to their client first, ahead of the packet that opens the window.
     */
    @Override
    public boolean shouldOpenUI(Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            int page = -1;
            if (player.getItemInHand(hand).isEmpty()) {
                int slot = slotAt(hit);
                // in a tall rack the screen lists the upper half's bays first
                if (moduleAt(slot) != null) page = slot + (stack() == Stack.LOWER ? SLOTS : 0);
            }
            AF9Network.sendRackPage(serverPlayer, getPos(), page);
        }
        return true;
    }

    @Override
    public ModularUI createUI(Player player) {
        return RackUI.create(this, player);
    }

    @Override
    public void onMachinePlaced(@Nullable LivingEntity player, ItemStack stack) {
        refreshColumn();
        // the racks beside it learn about it now: the facing is only set from here on
        Level level = getLevel();
        if (level == null) return;
        for (Direction side : new Direction[] { getFrontFacing().getClockWise(), getFrontFacing().getCounterClockWise() }) {
            ServerRackMachine other = rackAt(level, getPos().relative(side));
            if (other != null) other.refreshColumn();
        }
    }

    @Override
    public void onMachineRemoved() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        for (int i = 0; i < slots; i++) {
            RackModuleType type = moduleAt(i);
            if (type != null) {
                Block.popResource(level, getPos(), Datacenter.stack(type));
                for (ItemStack cell : drainCells(i)) Block.popResource(level, getPos(), cell);
            }
        }
    }

    // ---- life cycle and heat ---------------------------------------------------------------------------------

    @Override
    public void onLoad() {
        super.onLoad();
        if (!isRemote()) tickSub = subscribeServerTick(tickSub, this::tick);
    }

    @Override
    public void onUnload() {
        super.onUnload();
        if (tickSub != null) {
            tickSub.unsubscribe();
            tickSub = null;
        }
    }

    private void tick() {
        // a tall rack is one machine: its lower half runs power, heat and cooling for both halves
        if (stack() == Stack.UPPER) return;
        balanceEnergy();
        powerStep();
        if (getOffsetTimer() % 20 == 0) thermalStep();
    }

    /** The two halves of a tall rack hold their EU as one pool: whatever comes in at either block is shared out evenly. */
    private void balanceEnergy() {
        ServerRackMachine other = partner();
        if (other == null) return;
        long diff = energy.getEnergyStored() - other.energy.getEnergyStored();
        long move = diff / 2;
        if (move == 0) return;
        // the receiving buffer may be smaller than the move
        long room = move > 0 ? other.energy.getEnergyCapacity() - other.energy.getEnergyStored()
                : energy.getEnergyCapacity() - energy.getEnergyStored();
        move = move > 0 ? Math.min(move, room) : -Math.min(-move, room);
        energy.changeEnergy(-move);
        other.energy.changeEnergy(move);
    }

    /** Every tick: the running modules draw their EU (of the whole tall rack, from the pooled buffers); without it for all of them the rack stands still. */
    private void powerStep() {
        List<ServerRackMachine> halves = halves();
        int draw = 0;
        long stored = 0;
        for (ServerRackMachine half : halves) {
            draw += half.moduleDraw();
            stored += half.energy.getEnergyStored();
        }
        boolean has;
        if (draw > 0 && stored >= draw) {
            long left = draw;
            for (ServerRackMachine half : halves) {
                long take = Math.min(left, half.energy.getEnergyStored());
                if (take > 0) half.energy.changeEnergy(-take);
                left -= take;
            }
            has = true;
        } else {
            has = draw == 0 && stored > 0;
        }
        for (ServerRackMachine half : halves) half.applyPower(has, half.moduleDraw());
    }

    /** What the switched-on modules of this half draw (EU/t). */
    private int moduleDraw() {
        int draw = 0;
        for (int i = 0; i < slots; i++) {
            RackModuleType type = moduleAt(i);
            if (type == null || !isEnabled(i) || overheated) continue;
            draw += type.totalEut(ocLevel(i));
        }
        return draw;
    }

    private void applyPower(boolean has, int draw) {
        if (has != powered || draw != eutDraw) {
            powered = has;
            eutDraw = draw;
            markDirty();
            onStorageChanged();
        }
    }

    /** Whether the network has the computing units for everything that runs on it (the AE2 ports of the Storage Bays and Network Modules). */
    public boolean cuSatisfied() {
        return netUsed <= netTotal;
    }

    /** Moves fluid between the halves' tanks until both hold the same: a tall rack has one tank of twice the size. */
    private static void balance(NotifiableFluidTank a, NotifiableFluidTank b) {
        int diff = a.getFluidInTank(0).getAmount() - b.getFluidInTank(0).getAmount();
        if (diff == 0) return;
        NotifiableFluidTank from = diff > 0 ? a : b, to = diff > 0 ? b : a;
        FluidStack offer = from.drainInternal(Math.abs(diff) / 2, IFluidHandler.FluidAction.SIMULATE);
        if (offer.isEmpty()) return;
        int filled = to.fillInternal(offer, IFluidHandler.FluidAction.EXECUTE);
        if (filled > 0) from.drainInternal(filled, IFluidHandler.FluidAction.EXECUTE);
    }

    /** One second: heat, cooling, temperature, computing units. The lower half does it for the whole tall rack. */
    private void thermalStep() {
        List<ServerRackMachine> halves = halves();
        int heat = 0, hotRoom = 0;
        int[] provided = new int[halves.size()], used = new int[halves.size()], own = new int[halves.size()];
        for (int h = 0; h < halves.size(); h++) {
            ServerRackMachine half = halves.get(h);
            for (int i = 0; i < half.slots; i++) {
                RackModuleType type = half.moduleAt(i);
                if (type == null || !half.isRunning(i)) continue;
                int level = half.ocLevel(i);
                own[h] += type.heat * type.heatFactor(level);
                int out = type.provides * type.outputFactor(level);
                // a hot rack slowly loses computing (Computing Modules only): the share the temperature allows
                provided[h] += type == RackModuleType.COMPUTING ? (int) ((long) out * efficiencyAt(temperature(), false) / 100) : out;
                used[h] += type.uses;
            }
            heat += own[h];
            hotRoom += half.hot.getTankCapacity(0) - half.hot.getFluidInTank(0).getAmount();
        }
        // the coolant does the work the heat asks for, as far as the tanks and the room in the hot tanks go; what a tank holds
        // counts in units of the coolant (Fish Oil: a third of a unit a mB, and no hot fluid comes out of it)
        // 1 CU of use is 100 mB of coolant a tick: this rack (a tall one once) carries its share of the network's use
        int need = heat <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE,
                (long) Math.ceil(networkUsed() / (double) Math.max(1, networkRacks())) * COOLANT_PER_CU_TICK * 20L);
        int moved = 0, coolantUsed = 0;
        int left = need;
        int hotLeft = hotRoom;
        for (ServerRackMachine half : halves) {
            if (left <= 0) break;
            FluidStack have = half.coolant.getFluidInTank(0);
            if (have.isEmpty()) continue;
            boolean oil = Datacenter.isFishOil(have);
            float factor = oil ? Datacenter.FISH_OIL_FACTOR : 1F;
            int mb = Math.min(have.getAmount(), (int) Math.ceil(left / factor));
            if (!oil) mb = Math.min(mb, hotLeft);
            if (mb <= 0) continue;
            boolean voided = false;
            if (!oil) {
                // the hot fluid has to fit somewhere before any coolant is taken: a refused fill must not destroy coolant
                int fits = 0;
                for (ServerRackMachine target : halves) {
                    fits += target.hot.fillInternal(new FluidStack(Datacenter.hotCoolingFluid(), mb),
                            IFluidHandler.FluidAction.SIMULATE);
                }
                if (fits <= 0) {
                    // the tanks refuse it (full, or a filter): the rack keeps running on the coolant, the hot fluid is lost
                    voided = true;
                    if (!hotWarned) {
                        hotWarned = true;
                        AF9Core.LOGGER.warn("Server rack at {}: its hot coolant tank refuses Hot Ethanol-Water Coolant", getPos());
                    }
                } else {
                    mb = Math.min(mb, fits);
                }
            }
            int got = half.coolant.drainInternal(mb, IFluidHandler.FluidAction.EXECUTE).getAmount();
            coolantUsed += got;
            int units = Math.min(left, Math.round(got * factor));
            moved += units;
            left -= units;
            if (!oil && !voided) {
                hotLeft -= got;
                int rest = got;
                for (ServerRackMachine target : halves) {
                    if (rest <= 0) break;
                    rest -= target.hot.fillInternal(new FluidStack(Datacenter.hotCoolingFluid(), rest),
                            IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }
        if (halves.size() == 2) {
            balance(halves.get(0).coolant, halves.get(1).coolant);
            balance(halves.get(0).hot, halves.get(1).hot);
        }
        float cooled = need == 0 ? 1F : moved / (float) need;
        // one temperature for the cabinet: the heat of an average half under the cooling the whole cabinet got
        float target = AMBIENT + (heat / (float) halves.size()) * HEAT_PER_UNIT * (1F - cooled * (1F - COOLED_LEFT));
        float temp = temperature();
        temp += (target - temp) * 0.15F;
        int tenths = Math.round(temp * 10F);
        boolean over = overheated;
        if (!over && temp >= OVERHEAT) {
            over = true;
        } else if (over && temp < RECOVER) {
            over = false;
        }
        for (int h = 0; h < halves.size(); h++) {
            ServerRackMachine half = halves.get(h);
            half.heatTenths = tenths;
            half.overheated = over;
            half.efficiency = efficiencyAt(temp, over);
            half.load = own[h];
            half.cuTotal = provided[h];
            half.cuUsed = used[h];
        }
        for (ServerRackMachine half : halves) {
            int total = 0, usedAll = 0;
            for (ServerRackMachine rack : half.network()) {
                total += rack.cuTotal;
                usedAll += rack.cuUsed;
            }
            half.netTotal = total;
            half.netUsed = usedAll;
            half.coolantUse = coolantUsed;
            half.coolantMb = half.coolant.getFluidInTank(0).getAmount();
            half.hotMb = half.hot.getFluidInTank(0).getAmount();
            half.markDirty();
            half.onStorageChanged();
        }
    }

    // ---- network ---------------------------------------------------------------------------------------------

    /** The rack at a position, if there is one. */
    public static @Nullable ServerRackMachine rackAt(Level level, BlockPos pos) {
        return MetaMachine.getMachine(level, pos) instanceof ServerRackMachine rack ? rack : null;
    }

    /** The racks that touch this one, and those that touch those: they share one pool of computing units and one coolant line. */
    public List<ServerRackMachine> network() {
        List<ServerRackMachine> out = new ArrayList<>();
        Level level = getLevel();
        if (level == null) return out;
        out.add(this);
        collectNeighbours(level, out);
        return out;
    }

    /** Breadth-first from the racks already in {@code found} (at least one). */
    private static void collectNeighbours(Level level, List<ServerRackMachine> found) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<ServerRackMachine> queue = new ArrayDeque<>(found);
        for (ServerRackMachine rack : found) seen.add(rack.getPos());
        while (!queue.isEmpty() && found.size() < NETWORK_LIMIT) {
            ServerRackMachine rack = queue.poll();
            for (Direction side : Direction.values()) {
                ServerRackMachine other = rackAt(level, rack.getPos().relative(side));
                if (other == null || !seen.add(other.getPos())) continue;
                found.add(other);
                queue.add(other);
            }
        }
    }

    // ---- client: slide-in animation --------------------------------------------------------------------------

    /** How far the module in a bay has slid in, 0 to 1 (render side; call once a frame before reading it). */
    public float slideProgress(int slot, long gameTime, float partialTick) {
        float t = (gameTime - slideStart[slot] + partialTick) / 14F;
        return Mth.clamp(t, 0F, 1F);
    }

    /** Render side: notices bays that got a module since the last frame and starts their animation. */
    public void observe(long gameTime) {
        if (seenLayout == layout) return;
        for (int i = 0; i < slots; i++) {
            int before = seenLayout < 0 ? 0 : (seenLayout >> (4 * i)) & 0xF;
            int now = (layout >> (4 * i)) & 0xF;
            if (before != now || seenLayout < 0) {
                slideStart[i] = seenLayout >= 0 && before == 0 && now != 0 ? gameTime : Long.MIN_VALUE / 2;
            }
        }
        seenLayout = layout;
    }

    public static boolean isCoolingFluid(FluidStack stack) {
        return Datacenter.isCoolingFluid(stack);
    }
}
