package com.ashfall.core.elevator;

import com.ashfall.core.pattern.AshfallPatterns;
import com.gregtechceu.gtceu.api.multiblock.predicates.PredicateBuilder;
import com.gregtechceu.gtceu.api.multiblock.error.BlockMatchingError;
import com.gregtechceu.gtceu.api.multiblock.error.PatternError;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.pattern.StructurePattern;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.common.IPowerGated;
import com.ashfall.core.machine.console.ConsoleWidget;
import com.ashfall.core.machine.console.SpaceElevatorConsoleWidget;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;
import com.ashfall.core.registry.AshfallBlocks;
import com.ashfall.core.registry.AshfallItems;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.ashfall.core.machine.AshfallMultiblock;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.error.PatternStringError;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.ingredient.EnergyStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import com.ashfall.core.ui.ClickData;
import com.ashfall.core.ui.ComponentPanelWidget;
import com.ashfall.core.ui.Widget;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;


import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.registries.BuiltInRegistries;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/**
 * Space Elevator (GTNH's, docs/space-elevator.md): a tower on a cable that reaches into space. As in GTNH it does no work
 * itself: it is the structure that holds the Mining Modules ({@link SpaceModuleMachine}, small multiblocks in its module slots),
 * powers them from its energy hatches and lets them fly expeditions. The modules have the drone, the hydrogen and coolant
 * hatches and the output of the missions ({@link SpaceMissionMachine}).
 * <p>
 * The structure is GTNH's (the startup script {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/SpaceElevator.java} holds it): its blocks
 * with rules of their own are checked here. The {@link #motors() motors} round the shaft are all of one tier, the
 * elevator's; the {@link #cable() cable} block on top of the shaft needs open sky above it; the module slots hold
 * {@link #modules() Mining Modules}. It has GTNH's two sizes: the basic tower, and the extended one with a ring round
 * its foot and twelve more module slots, switched on its screen ({@link #setExtended}; {@link #getPattern()}).
 * <p>
 * The motors' tier powers 6, 12, 15, 18 or 24 module slots, and only modules of its own tier or lower. The elevator finds its
 * modules when it forms, connects them ({@link SpaceModuleMachine#connect}) and, every tick, moves the energy its hatches hold
 * into the buffers of the powered ones ({@link #powerTick}).
 * <p>
 * While the structure is formed the cable runs up into the sky and the climber rides it as GTNH's does
 * ({@link ClimberRide}; drawn by {@link com.ashfall.core.client.render.SpaceElevatorRender}).
 */
public class SpaceElevatorMachine extends AshfallMultiblock implements ISpaceElevatorMachine,
        IPowerGated {

    /**
     * Where the cable is (the model's, space_elevator.js reads these): the Space Elevator Cable block sits
     * {@code CABLE_UP} blocks above the controller and {@code CABLE_BACK} behind it, on top of the motor shaft in the
     * middle of the tower.
     */
    public static final float CABLE_UP = 22, CABLE_BACK = 3;

    /** The motor tiers there are: {@code ashfall:space_elevator_motor_mk1} to {@code mk5}. */
    public static final int MOTOR_TIERS = AshfallBlocks.MOTORS;
    private static final String[] ROMAN = { "I", "II", "III", "IV", "V" };
    private static final String MOTOR = AshfallBlocks.MOTOR;
    /** The Mining Module tiers there are: {@code gtceu:space_mining_module_mk1} to {@code mk3} (machines: {@link SpaceModuleMachine}). */
    public static final int MODULE_TIERS = AshfallBlocks.MODULES;
    private static final String MODULE = AshfallBlocks.MODULE;
    /** The Pumping Module ({@code gtceu:space_pumping_module}, {@link SpacePumpingModuleMachine}): a module slot's MK-I module. */
    private static final String PUMPING_MODULE = "space_pumping_module";
    /** Module slots the motors of each tier power (GTNH's). */
    private static final int[] MODULE_SLOTS = { 6, 12, 15, 18, 24 };
    /** Expeditions a Mining Module of each tier flies at once: one (no parallels; more modules fly more). */
    static final int[] MODULE_EXPEDITIONS = { 1, 1, 1 };
    /** Computation (CWU/t) a powered Mining Module of each tier needs from the tower's data hatches. */
    static final long[] MODULE_COMPUTATION = { 20, 60, 120 };
    /**
     * What an expedition of a module's tier (its drone's, the same number) takes: hydrogen (mB), coolant (mB), the coolant's
     * fluid and the seconds it lasts. The same as the recipes' (server_scripts/mods/gtceu/space_elevator.js): change both.
     */
    private record Requirement(long hydrogen, long coolant, String coolantFluid, int seconds) {}

    private static final Requirement[] REQUIREMENTS = {
            new Requirement(64000, 50000, "gtceu:supercooled_hydrogen", 1200),
            new Requirement(80000, 64000, "gtceu:supercooled_argon", 2000),
            new Requirement(96000, 80000, "gtceu:supercooled_xenon", 2800) };

    /**
     * The pattern of the extended structure. The startup script builds it together with the basic one (the machine
     * definition's own pattern) and hands it over, the first time GT asks for the definition's pattern.
     */
    private static volatile StructurePattern extendedPattern;

    /** The size the structure is checked for: GTNH's extended elevator instead of the basic one. */
    @SaveField
    private boolean extended;
    /**
     * The climber's ride ({@link ClimberRide}): which one is on, the game time it began at, and how far the climber
     * had turned when it began (degrees). Synced: every client plays the ride from these.
     */
    @SaveField
    @SyncToClient
    private int climberRide;
    @SaveField
    @SyncToClient
    private long climberStart;
    @SaveField
    @SyncToClient
    private float climberTurn;
    /** Whether the climber has come down to this tower: it comes down from orbit once, when the tower forms. */
    @SaveField
    private boolean climberDown;
    private TickableSubscription climberSubs;
    /** The tier of the motors round the shaft (1 to 5), 0 while not formed. */
    private int motorTier;
    /** Mining Modules in the module slots, those of them the motors power, and the expeditions these fly at once. */
    private int modules, poweredModules, expeditions;
    /** The highest tier among the Mining Modules in the slots, 0 without one. */
    private int topModule;
    /** Powered modules of each tier, the computation they need (CWU/t) and the computation the data hatches give. */
    private final int[] poweredOfTier = new int[MODULE_TIERS + 1];
    private long computationNeed;
    private long computationHave;
    /** Where the modules stand that this tower connected (disconnected when it breaks). */
    private final LongList connectedModules = new LongArrayList();
    private TickableSubscription powerSubs;
    /** The sky above the cable is looked at once a second: when, and what was seen. */
    private long skyChecked = Long.MIN_VALUE / 2;
    private boolean skyClear;

    public SpaceElevatorMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public long getAvailableEUt() {
        return energyContainer == null || !isFormed() ? 0 :
                energyContainer.getInputVoltage() * energyContainer.getInputAmperage();
    }

    @Override
    public boolean isElevatorFormed() {
        return isFormed();
    }

    //////////////////////////////////////
    // *********** Climber ************//
    //////////////////////////////////////

    /** Ticks into the ride that is on. */
    private float rideTicks(float partialTick) {
        Level level = getLevel();
        return level == null ? 0F : Math.max(0F, level.getGameTime() - climberStart + partialTick);
    }

    @Override
    public float climberHeight(float partialTick) {
        return ClimberRide.height(climberRide, rideTicks(partialTick));
    }

    @Override
    public float climberTurn(float partialTick) {
        return (climberTurn + ClimberRide.turn(climberRide, rideTicks(partialTick))) % 360F;
    }

    private void startRide(int ride) {
        Level level = getLevel();
        if (level == null) return;
        climberRide = ride;
        climberStart = level.getGameTime();
    }

    /**
     * Server, every tick of a formed tower: ends the ride that is over (the climber keeps the turn it made) and, while
     * the elevator is switched on, sends the climber up on a delivery every {@link ClimberRide#DELIVERY_INTERVAL} ticks.
     */
    private void climberTick() {
        Level level = getLevel();
        if (level == null || !isFormed()) return;
        if (climberRide != ClimberRide.NONE) {
            int duration = ClimberRide.duration(climberRide);
            if (level.getGameTime() - climberStart >= duration) {
                climberTurn = (climberTurn + ClimberRide.turn(climberRide, duration)) % 360F;
                climberRide = ClimberRide.NONE;
            }
        } else if (recipeLogic.isWorkingEnabled() && getOffsetTimer() % ClimberRide.DELIVERY_INTERVAL == 0) {
            startRide(ClimberRide.DELIVERY);
        }
    }

    private void unsubscribeClimber() {
        if (climberSubs != null) {
            climberSubs.unsubscribe();
            climberSubs = null;
        }
    }

    @Override
    public void onUnload() {
        super.onUnload();
        unsubscribeClimber();
    }

    //////////////////////////////////////
    // ********** Structure ***********//
    //////////////////////////////////////

    /** The startup script's: the pattern of the extended structure. */
    public static void setExtendedPattern(StructurePattern pattern) {
        extendedPattern = pattern;
    }

    /** The basic structure's pattern, or the extended one's while that size is switched on. */
    @Override
    public StructurePattern getSubstructurePattern(String name) {
        // the definition's first: building it is what makes the startup class hand over the extended one
        StructurePattern basic = super.getSubstructurePattern(name);
        StructurePattern big = extendedPattern;
        return extended && big != null && name.equals(DEFAULT_STRUCTURE) ? big : basic;
    }

    /** The Space Elevator Motors: any tier, but all of the same one (it is the elevator's tier, {@link #structureError}). */
    public static MultiPredicate motors() {
        return Predicates.blocks("SpaceElevatorMotors", IntStream.rangeClosed(1, MOTOR_TIERS)
                .mapToObj(tier -> tiered(MOTOR, tier)).filter(Objects::nonNull).toList())
                .addTooltips(Component.translatable("ashfall.space_elevator.error.motors"));
    }

    /**
     * A Mining Module in a module slot, any tier, or a Pumping Module: a small multiblock of its own
     * ({@link SpaceModuleMachine}), as in GTNH. The elevator finds them when it forms and connects them.
     */
    public static MultiPredicate modules() {
        return Predicates.blocks("SpaceElevatorModules", java.util.stream.Stream.concat(
                IntStream.rangeClosed(1, MODULE_TIERS).mapToObj(tier -> MODULE + tier), java.util.stream.Stream.of(PUMPING_MODULE))
                .map(name -> BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("gtceu", name)))
                .filter(block -> block != Blocks.AIR).toList())
                .addTooltips(Component.translatable("ashfall.space_elevator.pattern.module"));
    }

    /** The Space Elevator Cable, with nothing but air above it up to the world's top (GTNH: it must see the sky). */
    public static MultiPredicate cable() {
        Block cable = AshfallBlocks.SPACE_ELEVATOR_CABLE.get();
        return new PredicateBuilder("SpaceElevatorCable")
                .predicate(ctx -> ctx.state().is(cable) && seesSky(ctx.level(), ctx.pos()))
                .errorFunction(ctx -> ctx.state().is(cable) ?
                        PatternStringError.translatable("ashfall.space_elevator.error.sky") :
                        new BlockMatchingError(ctx.pos(), List.of(cable)))
                .blocks(cable)
                .contents(builder -> builder.append("space_elevator_cable"))
                .toMultiPredicate()
                .addTooltips(Component.translatable("ashfall.space_elevator.error.sky"));
    }

    /**
     * The tower lists the missions its modules fly among its recipe types (so the recipe viewers show them on the tower),
     * but runs none of them.
     */
    @Override
    public boolean isRecipeLogicAvailable() {
        return false;
    }

    @Override
    protected PatternError structureError() {
        int[] tiers = motorTiers();
        return tiers.length == 1 ? null : PatternStringError.translatable("ashfall.space_elevator.error.motors");
    }

    /** The tiers of the motors in the structure, each once. */
    private int[] motorTiers() {
        return getDefaultPatternState().getCache().values().stream().mapToInt(info -> tierOf(info.getBlockState(), MOTOR))
                .filter(tier -> tier > 0).distinct().toArray();
    }

    public boolean isExtended() {
        return extended;
    }

    /**
     * Switches between the basic and the extended structure (GTNH's size button). A formed tower is taken apart and
     * checked anew for the other size, as when its controller is turned; a run that is on is lost.
     */
    public void setExtended(boolean extended) {
        if (this.extended == extended) return;
        this.extended = extended;
        setChanged();
        structureChanged();
    }

    /** A tiered block of the elevator ({@code ashfall:<prefix><tier>}, {@link AshfallBlocks}), null when there is none. */
    private static Block tiered(String prefix, int tier) {
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, prefix + tier));
        return block == null || block == Blocks.AIR ? null : block;
    }

    /** The tier of such a block (1 up), 0 for any other block. */
    private static int tierOf(BlockState state, String prefix) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key == null || !key.getNamespace().equals(AshfallCore.MOD_ID) || !key.getPath().startsWith(prefix)) return 0;
        try {
            return Integer.parseInt(key.getPath().substring(prefix.length()));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    /** The tier of a Mining Module controller ({@code gtceu:space_mining_module_mk<tier>}), 0 for any other block. */
    private static int moduleTierOf(BlockState state) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        // the Pumping Module takes a slot as a MK-I module
        if (key != null && key.getNamespace().equals("gtceu") && key.getPath().equals(PUMPING_MODULE)) return 1;
        if (key == null || !key.getNamespace().equals("gtceu") || !key.getPath().startsWith(MODULE)) return 0;
        try {
            return Integer.parseInt(key.getPath().substring(MODULE.length()));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    /**
     * Whether every block above {@code cable} is air. Only reads block states of the cable's own column, so GT's pattern
     * thread can call it (the column's chunk is loaded when the cable block is checked).
     */
    static boolean seesSky(Level level, BlockPos cable) {
        BlockPos.MutableBlockPos pos = cable.mutable();
        for (int y = cable.getY() + 1; y < level.getMaxY() + 1; y++) {
            pos.setY(y);
            if (!level.getBlockState(pos).isAir()) return false;
        }
        return true;
    }

    /** Where the cable block of this elevator is. */
    private BlockPos cablePos() {
        return RelativeDirection.offsetPos(getBlockPos(), getFrontFacing(), getUpwardsFacing(), isFlipped(),
                (int) CABLE_UP, 0, -(int) CABLE_BACK);
    }

    /**
     * Whether the cable still has open sky above it (something built over a formed tower stops the expeditions). Looked
     * at once a second: the screen and a run that waits ask every tick.
     */
    public boolean isSkyClear() {
        Level level = getLevel();
        if (level == null || !isFormed()) return false;
        long now = level.getGameTime();
        if (now < skyChecked || now - skyChecked >= 20) {
            skyChecked = now;
            skyClear = seesSky(level, cablePos());
        }
        return skyClear;
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        int[] motors = motorTiers();
        motorTier = motors.length == 0 ? 0 : motors[0];
        IntList tiers = new IntArrayList();
        LongList places = new LongArrayList();
        AshfallPatterns.forEach(this, (pos, info) -> {
            int tier = moduleTierOf(info.getBlockState());
            if (tier < 1 || tier > MODULE_TIERS) return;
            tiers.add(tier);
            places.add(pos.asLong());
        });
        countModules(tiers);
        connectModules(tiers, places);
        if (getLevel() instanceof ServerLevel) {
            // a tower that forms calls its climber down from orbit; one that was formed before has it already
            if (!climberDown) {
                climberDown = true;
                startRide(ClimberRide.FORMATION);
            }
            climberSubs = subscribeServerTick(climberSubs, this::climberTick);
            powerSubs = subscribeServerTick(powerSubs, this::powerTick);
        }
    }

    @Override
    protected void onStructureInvalid() {
        super.onStructureInvalid();
        disconnectModules();
        motorTier = 0;
        modules = poweredModules = expeditions = topModule = 0;
        skyChecked = Long.MIN_VALUE / 2;
        unsubscribeClimber();
        if (powerSubs != null) {
            powerSubs.unsubscribe();
            powerSubs = null;
        }
        climberDown = false;
        climberRide = ClimberRide.NONE;
        climberTurn = 0F;
    }

    /** Module slots the motors of a tier power, 0 for no motors. */
    public static int moduleSlots(int motorTier) {
        return motorTier < 1 ? 0 : MODULE_SLOTS[Math.min(motorTier, MODULE_SLOTS.length) - 1];
    }

    /**
     * Which of the modules found the motors power: those of the motors' tier or lower, the best first, as many as the
     * motors have slots for (GTNH refuses a tower with more modules than slots; here the rest stands idle).
     */
    private void countModules(IntList tiers) {
        int slots = moduleSlots(motorTier);
        int[] ofTier = new int[MODULE_TIERS + 1];
        for (int i = 0; i < tiers.size(); i++) ofTier[tiers.getInt(i)]++;
        modules = tiers.size();
        poweredModules = 0;
        expeditions = 0;
        computationNeed = 0;
        Arrays.fill(poweredOfTier, 0);
        topModule = 0;
        for (int tier = MODULE_TIERS; tier >= 1 && topModule == 0; tier--) {
            if (ofTier[tier] > 0) topModule = tier;
        }
        for (int tier = Math.min(motorTier, MODULE_TIERS); tier >= 1 && poweredModules < slots; tier--) {
            int powered = Math.min(ofTier[tier], slots - poweredModules);
            poweredModules += powered;
            expeditions += powered * MODULE_EXPEDITIONS[tier - 1];
            poweredOfTier[tier] = powered;
            computationNeed += powered * MODULE_COMPUTATION[tier - 1];
        }
    }

    /**
     * Tells every module the tower found that it is part of it: the motors' tier, the slots they power, and whether this module
     * is one of the powered ones (the same choice as {@link #countModules}: the best tiers first, the motors' tier at most).
     */
    private void connectModules(IntList tiers, LongList positions) {
        disconnectModules();
        if (positions == null || positions.size() != tiers.size() || getLevel() == null) return;
        int slots = moduleSlots(motorTier);
        boolean[] powered = new boolean[tiers.size()];
        int count = 0;
        for (int tier = Math.min(motorTier, MODULE_TIERS); tier >= 1 && count < slots; tier--) {
            for (int i = 0; i < tiers.size() && count < slots; i++) {
                if (tiers.getInt(i) == tier) {
                    powered[i] = true;
                    count++;
                }
            }
        }
        for (int i = 0; i < positions.size(); i++) {
            if (MetaMachine.getMachine(getLevel(), BlockPos.of(positions.getLong(i))) instanceof SpaceModuleMachine module) {
                module.connect(getBlockPos().asLong(), motorTier, slots, powered[i]);
                // the tower's output buses are the module's: take them again whenever the tower is checked
                module.rebuildRecipeHandlers();
                connectedModules.add(positions.getLong(i));
            }
        }
    }

    private void disconnectModules() {
        Level level = getLevel();
        if (level != null) {
            for (long pos : connectedModules) {
                if (MetaMachine.getMachine(level, BlockPos.of(pos)) instanceof SpaceModuleMachine module) {
                    module.disconnect();
                }
            }
        }
        connectedModules.clear();
    }

    /** A tier as the blocks and the drones are named: MK-I to MK-V ("-" for no tier). */
    public static String mark(int tier) {
        return tier < 1 || tier > ROMAN.length ? "-" : "MK-" + ROMAN[tier - 1];
    }

    /** The tier of the motors (1 to 5), 0 while not formed. */
    public int getMotorTier() {
        return motorTier;
    }

    /** Mining Modules in the module slots. */
    public int getModules() {
        return modules;
    }

    /** Those of them the motors power. */
    public int getPoweredModules() {
        return poweredModules;
    }

    /** Expeditions the powered modules fly at once: none while the data hatches give less computation than they need. */
    public int getExpeditions() {
        return isComputationMet() ? expeditions : 0;
    }

    /** Whether the data hatches give the computation the powered modules need (always where no module is powered). */
    public boolean isComputationMet() {
        return computationNeed <= 0 || computationHave >= computationNeed;
    }

    public long getComputationNeed() {
        return computationNeed;
    }

    public long getComputationHave() {
        return computationHave;
    }

    /** CWU/t the data hatches can give right now. */
    private long computationOfHatches() {
        long total = 0;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.IN,
                com.gregtechceu.gtceu.api.capability.recipe.CWURecipeCapability.CAP)) {
            if (handler instanceof com.gregtechceu.gtceu.api.capability.IOpticalComputationProvider provider) {
                total += Math.max(0, provider.getMaxCWUt());
            }
        }
        return total;
    }

    /** The highest tier among the Mining Modules in the slots (it needs motors of its tier), 0 without one. */
    public int getTopModule() {
        return topModule;
    }

    //////////////////////////////////////
    // ************* Power ************//
    //////////////////////////////////////

    /**
     * Server, every tick of a formed tower: the energy its hatches hold goes into the buffers of the powered modules (as much
     * as each has room for), as GTNH's elevator charges its modules.
     */
    private void powerTick() {
        Level level = getLevel();
        if (level == null || !isFormed()) return;
        if (getOffsetTimer() % 20 == 0) computationHave = computationOfHatches();
        if (energyContainer == null) return;
        for (long pos : connectedModules) {
            if (!(MetaMachine.getMachine(level, BlockPos.of(pos)) instanceof SpaceModuleMachine module) ||
                    !module.isPowered()) {
                continue;
            }
            long take = Math.min(module.energyRoom(), energyContainer.getEnergyStored());
            if (take <= 0) continue;
            long removed = -energyContainer.changeEnergy(-take);
            if (removed > 0) module.receiveEnergy(removed);
        }
    }

    //////////////////////////////////////
    // ************ Screen ************//
    //////////////////////////////////////

    @Override
    public void addDisplayText(List<Component> textList) {
        textList.add(Component.translatable("ashfall.space_elevator.display.title"));
        if (!isFormed()) {
            textList.add(Component.translatable("ashfall.space_elevator.display.not_formed"));
            return;
        }
        textList.add(Component.translatable("ashfall.space_elevator.display.motors", mark(motorTier),
                moduleSlots(motorTier)));
        // short lines: the text panel clips what does not fit its width (about 30 characters), it does not scroll sideways
        textList.add(Component.translatable("ashfall.space_elevator.display.modules", poweredModules, modules));
        textList.add(Component.translatable("ashfall.space_elevator.display.expeditions", expeditions));
        // what the modules in the slots need to be provided with: the computation, and per tier the hydrogen and coolant
        textList.add(Component.translatable("ashfall.space_elevator.display.computation",
                shortNumber(computationHave), shortNumber(computationNeed))
                .withStyle(isComputationMet() ? ChatFormatting.GREEN : ChatFormatting.RED));
        for (int tier = 1; tier <= MODULE_TIERS; tier++) {
            if (poweredOfTier[tier] <= 0) continue;
            Requirement need = REQUIREMENTS[tier - 1];
            long flights = (long) poweredOfTier[tier] * MODULE_EXPEDITIONS[tier - 1];
            Fluid coolant = BuiltInRegistries.FLUID.getValue(Identifier.parse(need.coolantFluid()));
            textList.add(Component.translatable("ashfall.space_elevator.display.supply", mark(tier), poweredOfTier[tier]));
            textList.add(Component.translatable("ashfall.space_elevator.display.supply.hydrogen",
                    shortNumber(flights * need.hydrogen() / need.seconds())));
            textList.add(Component.translatable("ashfall.space_elevator.display.supply.coolant",
                    coolant == null ? need.coolantFluid() : new FluidStack(coolant, 1).getHoverName(),
                    shortNumber(flights * need.coolant() / need.seconds())));
        }
        textList.add(isSkyClear() ? Component.translatable("ashfall.space_elevator.display.sky") :
                Component.translatable("ashfall.space_elevator.display.no_sky"));
        // the size switch: a click turns the structure to the other size and has it checked again
        textList.add(ComponentPanelWidget.withButton(Component.translatable(extended ?
                "ashfall.space_elevator.display.extended" : "ashfall.space_elevator.display.basic"), "size"));
        super.addDisplayText(textList);
    }

    /** A number for a line of the text panel: whole with thousands separators up to 99,999, then 1.2M / 3.4B / 5.6T. */
    private static String shortNumber(long value) {
        if (value < 100_000L) return FormattingUtil.formatNumbers(value);
        String[] suffix = { "k", "M", "B", "T", "Q" };
        double v = value;
        int i = -1;
        while (v >= 1000 && i < suffix.length - 1) {
            v /= 1000;
            i++;
        }
        return String.format(java.util.Locale.ROOT, v >= 100 ? "%.0f%s" : "%.1f%s", v, suffix[i]);
    }

    @Override
    public void handleDisplayClick(String componentData, ClickData clickData) {
        if ("size".equals(componentData) && !clickData.isRemote) setExtended(!extended);
    }
}
