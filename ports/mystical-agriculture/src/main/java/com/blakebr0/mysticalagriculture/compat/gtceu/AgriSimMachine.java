package com.blakebr0.mysticalagriculture.compat.gtceu;

import brachy.modularui.api.drawable.Text;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.factory.PosGuiData;
import brachy.modularui.screen.UISettings;
import brachy.modularui.value.sync.BooleanSyncValue;
import brachy.modularui.value.sync.IntSyncValue;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;
import brachy.modularui.widgets.ToggleButton;
import brachy.modularui.widgets.layout.Flow;
import brachy.modularui.widgets.slot.ItemSlot;
import brachy.modularui.widgets.slot.ModularSlot;
import brachy.modularui.widgets.slot.SlotGroup;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.mui.MachineUIPanelBuilder;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.common.mui.GTGuiTextures;
import com.gregtechceu.gtceu.common.mui.GTMuiWidgets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

/**
 * The Agriculture Simulation Bed: a garden of farmland behind a corrosion-proof shell that grows a seed with power and
 * water. Ported from Ashfall Core (1.20.1), same structure and numbers.
 * <ul>
 * <li>Every soil block counts: the output and time bonus is the average over the garden.</li>
 * <li>A parallel hatch or batch mode, never both. GregTech's own batch mode only takes short recipes, so the bed has
 * its own: {@link #BATCH_RUNS} runs in one cycle.</li>
 * <li>The seed stays in the slot of the controller's screen and is never used up.</li>
 * </ul>
 */
public class AgriSimMachine extends WorkableElectricMultiblockMachine {
    /** Recipe data: the id of the seed a recipe grows. */
    public static final String SEED = "seed";

    public static final int BATCH_RUNS = 8;

    /** The soil, seen from the controller: one row up, 0 to 8 blocks back, 4 to each side. */
    public static final int GARDEN_UP = 1;
    public static final int GARDEN_BACK = 8;
    public static final int GARDEN_SIDE = 4;

    /** Per soil level: plain, rich, best. */
    private static final double[] SOIL_OUTPUT = { 1.0, 1.25, 1.5 };
    private static final double[] SOIL_TIME = { 1.0, 0.9, 0.75 };
    private static final String[] SOIL_KEYS = { "soil_plain", "soil_rich", "soil_best" };

    /** Soil blocks by id, so that those of other mods can be named too. The preview shows the first one installed. */
    private static final Map<String, Integer> SOILS = new LinkedHashMap<>();

    static {
        SOILS.put("mysticalagriculture:inferium_farmland", 0);
        SOILS.put("mysticalagriculture:prudentium_farmland", 0);
        SOILS.put("mysticalagriculture:tertium_farmland", 1);
        SOILS.put("mysticalagriculture:imperium_farmland", 1);
        SOILS.put("mysticalagriculture:supremium_farmland", 1);
        SOILS.put("farmersdelight:rich_soil_farmland", 1);
        SOILS.put("mysticalagriculture:awakened_supremium_farmland", 2);
        SOILS.put("thermal:phytosoil_tilled", 2);
    }

    public static final RecipeModifier SOIL = AgriSimMachine::soilModifier;
    public static final RecipeModifier BATCH = AgriSimMachine::batchModifier;

    private static final int SYNC_TICKS = 5;
    /** The plants stay this long after a run, so a gap between two runs does not clear the garden. */
    private static final int IDLE_TICKS = 40;

    @SaveField
    public final NotifiableItemStackHandler seedSlot;

    /** Id of the seed that grows right now, empty while the bed stands still. For the renderer. */
    @SyncToClient
    private String growingSeed = "";
    /** Counts up with every run. For the renderer. */
    @SyncToClient
    private int run;
    @SaveField
    @SyncToClient
    private boolean showCrops = true;

    private final int[] soilCounts = new int[SOIL_KEYS.length];
    private double outputMultiplier = 1.0;
    private double timeMultiplier = 1.0;
    private TickableSubscription syncSubscription;
    private int ticks;
    private int idleTicks;
    private int lastProgress;

    public AgriSimMachine(BlockEntityCreationInfo info) {
        super(info);
        // no pipe access: the seed is set by hand
        this.seedSlot = attachTrait(new NotifiableItemStackHandler(1, IO.IN, IO.NONE).setFilter(AgriSimMachine::isSeed));
    }

    public static Block[] soils() {
        return GregTechCompat.existingBlocks(SOILS.keySet().toArray(String[]::new));
    }

    /** 0 plain, 1 rich, 2 best, -1 no soil of the bed. */
    public static int soilLevel(BlockState state) {
        return SOILS.getOrDefault(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), -1);
    }

    private static boolean isSeed(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof VegetationBlock;
    }

    // structure

    @Override
    public void formStructure(String substructureName) {
        super.formStructure(substructureName);
        scanSoil();
        if (getParallelHatch().isPresent()) batchEnabled = false;
        unsubscribe(syncSubscription);
        syncSubscription = subscribeServerTick(this::syncTick);
    }

    @Override
    public void invalidateStructure(String name) {
        super.invalidateStructure(name);
        resetSoil();
        setGrowingSeed("");
        unsubscribe(syncSubscription);
        syncSubscription = null;
    }

    private void resetSoil() {
        Arrays.fill(soilCounts, 0);
        outputMultiplier = 1.0;
        timeMultiplier = 1.0;
    }

    private void scanSoil() {
        resetSoil();
        if (getLevel() == null) return;

        double output = 0, time = 0;
        int total = 0;
        for (var pos : gardenSoil()) {
            int level = soilLevel(getLevel().getBlockState(pos));
            if (level < 0) continue;
            soilCounts[level]++;
            output += SOIL_OUTPUT[level];
            time += SOIL_TIME[level];
            total++;
        }

        if (total > 0) {
            outputMultiplier = average(output, total);
            timeMultiplier = average(time, total);
        }
    }

    /** Rounded, as a sum of 0.9 sixty times over costs a tick of run time. */
    private static double average(double sum, int count) {
        return Math.round(sum / count * 1e6) / 1e6;
    }

    /** Every place in the garden's soil layer, the walls inside it included. */
    public List<BlockPos> gardenSoil() {
        var up = RelativeDirection.UP.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped());
        var back = RelativeDirection.BACK.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped());
        var left = RelativeDirection.LEFT.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), isFlipped());
        var cells = new ArrayList<BlockPos>();
        for (int depth = 0; depth <= GARDEN_BACK; depth++) {
            for (int side = -GARDEN_SIDE; side <= GARDEN_SIDE; side++) {
                cells.add(getBlockPos().relative(up, GARDEN_UP).relative(back, depth).relative(left, side));
            }
        }
        return cells;
    }

    public double getOutputMultiplier() {
        return outputMultiplier;
    }

    public double getTimeMultiplier() {
        return timeMultiplier;
    }

    // parallel hatch or batch mode

    @Override
    public boolean isBatchEnabled() {
        return super.isBatchEnabled() && getParallelHatch().isEmpty();
    }

    @Override
    public void setBatchEnabled(boolean batch) {
        if (batch && getParallelHatch().isPresent()) return;
        super.setBatchEnabled(batch);
    }

    // recipe modifiers

    private static ModifierFunction soilModifier(MetaMachine machine, GTRecipe recipe) {
        if (!(machine instanceof AgriSimMachine bed)) return RecipeModifier.nullWrongType(AgriSimMachine.class, machine);

        var seed = recipe.data.getStringOr(SEED, "");
        if (!seed.isEmpty() && !seed.equals(idOf(bed.seedSlot.getStackInSlot(0)))) {
            return ModifierFunction.cancel(text("seed_missing"));
        }
        if (bed.outputMultiplier == 1.0 && bed.timeMultiplier == 1.0) return ModifierFunction.IDENTITY;

        return ModifierFunction.builder()
                .outputModifier(ContentModifier.multiplier(bed.outputMultiplier))
                .durationMultiplier(bed.timeMultiplier)
                .build();
    }

    private static ModifierFunction batchModifier(MetaMachine machine, GTRecipe recipe) {
        if (!(machine instanceof AgriSimMachine bed)) return RecipeModifier.nullWrongType(AgriSimMachine.class, machine);
        if (!bed.isFormed() || !bed.isBatchEnabled()) return ModifierFunction.IDENTITY;

        int runs = ParallelLogic.getParallelAmountWithoutEU(machine, recipe, BATCH_RUNS);
        if (runs <= 1) return ModifierFunction.IDENTITY;

        return ModifierFunction.builder()
                .inputModifier(ContentModifier.multiplier(runs))
                .outputModifier(ContentModifier.multiplier(runs))
                .durationMultiplier(runs)
                .batchParallels(runs)
                .build();
    }

    private static String idOf(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    // what the renderer sees

    private void syncTick() {
        if (++ticks % SYNC_TICKS != 0 || !isFormed()) return;

        var recipe = recipeLogic.isWorking() ? recipeLogic.getLastRecipe() : null;
        var seed = recipe == null ? "" : recipe.data.getStringOr(SEED, "");
        if (seed.isEmpty()) {
            idleTicks += SYNC_TICKS;
            if (idleTicks >= IDLE_TICKS) setGrowingSeed("");
            return;
        }

        idleTicks = 0;
        // in a batch every single run counts
        int single = Math.max(1, recipeLogic.getDuration() / Math.max(1, recipe.batchParallels));
        int progress = recipeLogic.getProgress() % single;
        if (!seed.equals(growingSeed) || progress < lastProgress) {
            run++;
            syncDataHolder.markClientSyncFieldDirty("run");
        }
        lastProgress = progress;
        setGrowingSeed(seed);
    }

    private void setGrowingSeed(String seed) {
        if (seed.equals(growingSeed)) return;
        growingSeed = seed;
        syncDataHolder.markClientSyncFieldDirty("growingSeed");
    }

    public String getGrowingSeed() {
        return growingSeed;
    }

    public int getRun() {
        return run;
    }

    public boolean isShowCrops() {
        return showCrops;
    }

    public void setShowCrops(boolean show) {
        showCrops = show;
        setChanged();
        syncDataHolder.markClientSyncFieldDirty("showCrops");
    }

    // screen

    @Override
    public MachineUIPanelBuilder getPanelBuilder(PosGuiData data, PanelSyncManager syncManager, UISettings settings) {
        // GregTech adds this button only for its own batch modifier
        return super.getPanelBuilder(data, syncManager, settings)
                .rightConfigurators(flow -> flow.child(GTMuiWidgets.createBatchModeButton(this)));
    }

    @Override
    public void buildMainUI(ParentWidget<?> mainWidget, PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        var show = new BooleanSyncValue(this::isShowCrops, this::setShowCrops).allowC2S();

        mainWidget.child(Flow.col()
                .coverChildren()
                .margin(4, 2)
                .childPadding(2)
                .child(getMainTextPanel(syncManager, MULTI_UI_TEXT_PANEL_WIDTH, MULTI_UI_TEXT_PANEL_HEIGHT - 20))
                .child(Flow.row()
                        .width(MULTI_UI_TEXT_PANEL_WIDTH)
                        .height(18)
                        .childPadding(4)
                        .child(new ItemSlot()
                                .slot(new ModularSlot(seedSlot.storage.asResource(), 0).slotGroup(new SlotGroup("seed_slot", 1)))
                                .background(GTGuiTextures.SLOT)
                                .tooltip(tooltip -> tooltip.addLine(text("seed_tooltip"))))
                        .child(Text.of(text("seed")).asWidget())
                        .child(new ToggleButton()
                                .value(show)
                                .size(90, 16)
                                .overlay(Text.dynamic(() -> text(show.getBoolValue() ? "render_on" : "render_off")))
                                .tooltip(tooltip -> tooltip.addLine(text("render_tooltip"))))));
    }

    @Override
    public List<IWidget> getWidgetsForDisplay(PanelSyncManager syncManager) {
        var widgets = super.getWidgetsForDisplay(syncManager);

        var total = count(syncManager, "soilTotal", () -> Arrays.stream(soilCounts).sum());
        widgets.add(line(() -> text("soil", total.getIntValue()), total));
        for (int i = SOIL_KEYS.length - 1; i >= 0; i--) {
            int level = i;
            var count = count(syncManager, SOIL_KEYS[i], () -> soilCounts[level]);
            widgets.add(line(() -> text(SOIL_KEYS[level], count.getIntValue()), count));
        }

        var output = count(syncManager, "soilOutput", () -> (int) Math.round((outputMultiplier - 1.0) * 100));
        var time = count(syncManager, "soilTime", () -> (int) Math.round((1.0 - timeMultiplier) * 100));
        widgets.add(line(() -> text("soil_bonus", output.getIntValue(), time.getIntValue()), output));

        var hatch = count(syncManager, "parallelHatch", () -> getParallelHatch().isPresent() ? 1 : 0);
        widgets.add(line(() -> text("batch_off"), hatch));
        return widgets;
    }

    private static IntSyncValue count(PanelSyncManager syncManager, String name, IntSupplier value) {
        return syncManager.getOrCreateSyncHandler("agri_sim_" + name, IntSyncValue.class, () -> new IntSyncValue(value));
    }

    /** A line that is only there while the given value is above zero. */
    private static IWidget line(java.util.function.Supplier<Component> text, IntSyncValue shownWith) {
        return Text.dynamic(text).asWidget().setEnabledIf(_ -> shownWith.getIntValue() > 0);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("machine.mysticalagriculture.agri_sim." + key, args);
    }
}
