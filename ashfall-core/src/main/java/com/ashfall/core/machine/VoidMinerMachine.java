package com.ashfall.core.machine;

import com.gregtechceu.gtceu.common.machine.trait.ProgrammableCircuitSlotTrait;
import com.ashfall.core.common.Contents;
import com.ashfall.core.machine.console.SidePanelsPage;
import com.ashfall.core.startup.AshfallMachines;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.machine.console.ConsoleWidget;
import com.ashfall.core.machine.console.VoidMinerConsoleWidget;
import com.ashfall.core.staged.StagedRecipes;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.item.behavior.IntCircuitBehaviour;

import com.ashfall.core.ui.Widget;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * The Void Miner, rebuilt: GT's controller block and structure stay exactly as they are ({@link #install} only
 * extends the definition), Ashfall supplies the behaviour around them. Five areas as machine modes (Overworld, Nether,
 * End, Asteroids, Moon; recipe types {@code void_mining_*}, defined in
 * {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/VoidMining.java}): a programmed circuit picks the ore in the area, drilling
 * fluid goes in, tenfold raw ore comes out for the same time and energy. No data sticks.
 * <p>
 * MK2 and MK3 are separate machine definitions ({@code gtceu:void_miner_mk2}, {@code gtceu:void_miner_mk3}) created
 * by KubeJS ({@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/VoidMining.java}); {@link #install} wires them up here just like the
 * base miner — machine supplier, tooltip lines, and each with its own recipe-type set
 * ({@link VoidMinerMachineMK2#RECIPE_TYPES}, {@link VoidMinerMachineMK3#RECIPE_TYPES}). Their tier behaviour (MK2:
 * 2x output and power at half the duration, MK3: 3x at a third) is data in the KubeJS recipes
 * ({@code kubejs/server_scripts/mods/gtceu/miner.js}), never in Java.
 * <p>
 * It mines standing in it: every recipe carries GT's dimension condition ({@code miner.js}), so a mode only runs in
 * its own dimension — Overworld also in the Mining Dimension, Asteroids in either belt. That makes the dimension
 * the mode: when the structure forms, the miner switches itself to the area of the dimension it stands in
 * ({@link #selectArea}); there is nothing to set by hand. A formed miner in none of the five dimensions reports
 * {@link ConsoleWidget#STATUS_NO_DIMENSION}.
 * <ul>
 * <li>Its own screen in the Orbital Lithography Station's layout: {@link VoidMinerConsoleWidget} in a
 * {@link SidePanelsPage}. It lists the area's ores by their circuit ({@link #oreChart}) and says what a run still
 * waits for: the circuit in the buses ({@link #circuitSet}), the drilling fluid in the hatches
 * ({@link #fluidAvailable}).</li>
 * <li>Its recipe pages name the area ({@link #registerRecipeInfo}).</li>
 * </ul>
 */
public class VoidMinerMachine extends ProcessMachine {

    private static final int[] COLORS = { 0xFF4ADE80, 0xFFEF4444, 0xFFFBBF24, 0xFFC084FC, 0xFF7DD3FC };
    /** The miner's recipe types, in mode order (gtceu namespace). */
    public static final String[] RECIPE_TYPES = { "void_mining_overworld", "void_mining_nether", "void_mining_end",
            "void_mining_asteroids", "void_mining_moon" };
    /**
     * The dimensions each area mines in, in area order: the lists of the recipes' dimension conditions
     * ({@code kubejs/server_scripts/mods/gtceu/miner.js}). Change both together.
     */
    public static final String[][] AREA_DIMENSIONS = {
            { "minecraft:overworld", "allthemodium:mining" },
            { "minecraft:the_nether" },
            { "minecraft:the_end" },
            { "ashfall:asteroid_field", "ashfall:ceres" },
            { "ashfall_space:moon" } };
    /** Ticks after which the ore chart is read anew (the recipes change with a data reload). */
    private static final int CHART_REFRESH = 100;
    /** Runs completed, for the screen's counter. */
    @SaveField
    private long runs;
    /** The recipes of the active area by their circuit, and the chart the screen lists them in. */
    private final TreeMap<Integer, GTRecipe> chartRecipes = new TreeMap<>();
    private GTRecipeType chartType;
    private long chartTime;
    private String chart = "";
    /** The circuit in the buses as of this tick (the screen asks several times a tick). */
    private long circuitTime = -1;
    private int circuitNow = -1;

    /**
     * The miner's own programmed circuit, set from the button above the void button on its screen (the mouse wheel on it
     * turns the number): the recipes take it like one in an input bus, so the miner needs no bus for it.
     */
    protected final ProgrammableCircuitSlotTrait circuitSlot;

    public VoidMinerMachine(BlockEntityCreationInfo holder) {
        super(holder);
        circuitSlot = new ProgrammableCircuitSlotTrait();
        attachPersistentTrait("circuit", circuitSlot);
    }

    @Override
    public String titleKey() {
        return "ashfall.voidminer.console.title";
    }

    @Override
    public int modeColor(int index) {
        return modeColorOf(index);
    }

    /**
     * The area (0-4, the order of {@link #RECIPE_TYPES}) a recipe type mines, whichever miner runs it (the
     * {@code _mk2} / {@code _mk3} copies included), or -1 for a type that is none of the five (the pack's old one).
     */
    public static int areaOf(GTRecipeType type) {
        String path = type.id.getPath().replaceAll("_mk[23]$", "");
        for (int i = 0; i < RECIPE_TYPES.length; i++) {
            if (RECIPE_TYPES[i].equals(path)) return i;
        }
        return -1;
    }

    /**
     * The index, among this miner's recipe types, of the area of the dimension it stands in; -1 when that is none
     * of the five.
     */
    public int typeIndexHere() {
        var level = getLevel();
        if (level == null) return -1;
        String dimension = level.dimension().identifier().toString();
        GTRecipeType[] types = getRecipeTypes();
        for (int i = 0; i < types.length; i++) {
            int area = areaOf(types[i]);
            if (area < 0) continue;
            for (String id : AREA_DIMENSIONS[area]) {
                if (id.equals(dimension)) return i;
            }
        }
        return -1;
    }

    /**
     * Switches to the area of the dimension the miner stands in, then lets the recipe logic look again. Without it
     * the miner would stay on its first recipe type (the base miner's is the pack's old one, which has no recipes).
     */
    public void selectArea() {
        if (isRemote()) return;
        int wanted = typeIndexHere();
        if (wanted >= 0 && wanted != getActiveRecipeType()) {
            setActiveRecipeType(wanted);
            getRecipeLogic().updateTickSubscription();
        }
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        selectArea();
    }

    /** ARGB colour of an area (recipe type index): overworld green, nether red, end amber, asteroids violet, moon sky blue. */
    public static int modeColorOf(int index) {
        return COLORS[Math.max(0, Math.min(COLORS.length - 1, index))];
    }


    //////////////////////////////////////
    // *********** Runs ************//
    //////////////////////////////////////

    @Override
    public int getStatus() {
        int status = super.getStatus();
        if ((status == ConsoleWidget.STATUS_IDLE || status == ConsoleWidget.STATUS_NO_POWER) && typeIndexHere() < 0) {
            return ConsoleWidget.STATUS_NO_DIMENSION;
        }
        return status;
    }

    @Override
    public void afterWorking() {
        super.afterWorking();
        runs++;
    }

    public long getRuns() {
        return runs;
    }

    public void resetRuns() {
        runs = 0;
    }

    /** EU of one run: of the running recipe as it runs, else of the recipe the circuit in the buses picks. */
    public long getEnergyPerRun() {
        GTRecipe recipe = getRecipeLogic().isWorking() ? getRecipeLogic().getLastRecipe() : selectedRecipe();
        return recipe == null ? 0 : RecipeHelper.getRealEUt(recipe).getTotalEU() * recipe.duration;
    }

    //////////////////////////////////////
    // ********* Ore chart **********//
    //////////////////////////////////////

    /** Reads the active area's recipes by their circuit, when the area changed or the last look is old. */
    private void refreshChart() {
        GTRecipeType type = getRecipeType();
        long now = getOffsetTimer();
        if (type == chartType && now >= chartTime && now - chartTime < CHART_REFRESH) return;
        chartType = type;
        chartTime = now;
        chartRecipes.clear();
        for (GTRecipe recipe : StagedRecipes.allRecipes(type)) {
            int circuit = circuitOf(recipe);
            if (circuit >= 0) chartRecipes.putIfAbsent(circuit, recipe);
        }
        StringJoiner entries = new StringJoiner(";");
        for (var entry : chartRecipes.entrySet()) {
            StringJoiner ores = new StringJoiner(",");
            for (Content content : entry.getValue().outputs.getOrDefault(ItemRecipeCapability.CAP, List.of())) {
                ItemStack[] stacks = Contents.items(content);
                if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                Identifier id = BuiltInRegistries.ITEM.getKey(stacks[0].getItem());
                if (id == null) continue;
                int percent = content.maxChance() <= 0 ? 100 : Math.round(100F * content.chance() / content.maxChance());
                ores.add(id + "*" + stacks[0].getCount() + "*" + percent);
            }
            entries.add(entry.getKey() + "=" + ores);
        }
        chart = entries.toString();
    }

    /**
     * The ores of the active area, for the screen: "circuit=id*count*percent,..." per recipe, joined by ";", in the
     * order of the circuits. The percent is the chance a run brings that stack.
     */
    public String oreChart() {
        refreshChart();
        return chart;
    }

    /** The programmed circuit a recipe asks for, -1 when it asks for none. */
    private static int circuitOf(GTRecipe recipe) {
        for (Content content : recipe.inputs.getOrDefault(ItemRecipeCapability.CAP, List.of())) {
            for (ItemStack stack : Contents.items(content)) {
                if (IntCircuitBehaviour.isIntegratedCircuit(stack)) {
                    return IntCircuitBehaviour.getCircuitConfiguration(stack);
                }
            }
        }
        return -1;
    }

    /** The programmed circuit in the input buses (their circuit slots included), -1 when there is none. */
    public int circuitSet() {
        long now = getOffsetTimer();
        if (now != circuitTime) {
            circuitTime = now;
            circuitNow = findCircuit();
        }
        return circuitNow;
    }

    private int findCircuit() {
        if (!isFormed()) return -1;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.IN, ItemRecipeCapability.CAP)) {
            for (Object content : handler.getContents()) {
                if (content instanceof ItemStack stack && IntCircuitBehaviour.isIntegratedCircuit(stack)) {
                    return IntCircuitBehaviour.getCircuitConfiguration(stack);
                }
            }
        }
        return -1;
    }

    /** The circuit of the running recipe, -1 while nothing runs. */
    public int circuitRunning() {
        GTRecipe recipe = getRecipeLogic().getLastRecipe();
        return recipe == null || !getRecipeLogic().isWorking() ? -1 : circuitOf(recipe);
    }

    /** The recipe of the active area the circuit in the buses picks, null when there is none. */
    private GTRecipe selectedRecipe() {
        refreshChart();
        return chartRecipes.get(circuitSet());
    }

    /** The voltage tier of the recipe the circuit in the buses picks, -1 when it picks none. */
    public int tierNeeded() {
        GTRecipe recipe = selectedRecipe();
        return recipe == null ? -1 : RecipeHelper.getRecipeEUtTier(recipe);
    }

    /** EU/t of the running recipe, else of the one the circuit in the buses picks. */
    @Override
    public long getNeededEUt() {
        if (getRecipeLogic().isWorking()) return super.getNeededEUt();
        GTRecipe recipe = selectedRecipe();
        return recipe == null ? 0 : RecipeHelper.getRealEUt(recipe).getTotalEU();
    }

    /** The recipe the fluid figures are of: the selected one, else any of the area (they all drill alike). */
    private GTRecipe fluidRecipe() {
        GTRecipe recipe = selectedRecipe();
        return recipe != null || chartRecipes.isEmpty() ? recipe : chartRecipes.firstEntry().getValue();
    }

    /** mB of drilling fluid a run takes, 0 when the area has no recipe. */
    public long fluidNeeded() {
        GTRecipe recipe = fluidRecipe();
        if (recipe == null) return 0;
        long amount = 0;
        for (Content content : recipe.inputs.getOrDefault(FluidRecipeCapability.CAP, List.of())) {
            amount += Contents.fluid(content).getAmount();
        }
        return amount;
    }

    /** mB of the fluid a run takes in the input hatches. */
    public long fluidAvailable() {
        GTRecipe recipe = fluidRecipe();
        if (recipe == null || !isFormed()) return 0;
        List<SizedFluidIngredient> wanted = new ArrayList<>();
        for (Content content : recipe.inputs.getOrDefault(FluidRecipeCapability.CAP, List.of())) {
            wanted.add(FluidRecipeCapability.CAP.of(content.content()));
        }
        long amount = 0;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP)) {
            for (Object content : handler.getContents()) {
                if (!(content instanceof FluidStack stack)) continue;
                for (SizedFluidIngredient ingredient : wanted) {
                    if (ingredient.test(stack)) {
                        amount += stack.getAmount();
                        break;
                    }
                }
            }
        }
        return amount;
    }

    //////////////////////////////////////
    // *********** Screen **********//
    //////////////////////////////////////

    @Override
    protected Widget createUIWidget() {
        return new SidePanelsPage(VoidMinerConsoleWidget.createPage(this), VoidMinerConsoleWidget.class, VoidMinerConsoleWidget.SidePanel::new);
    }

    @Override
    protected boolean hasSidePanels() {
        return true;
    }

    @Override
    public List<Component> infoLines() {
        List<Component> lines = new ArrayList<>();
        GTRecipeType[] types = getRecipeTypes();
        int active = Math.max(0, Math.min(types.length - 1, getActiveRecipeType()));
        lines.add(Component.translatable(ProcessMachine.modeKey(types[active]) + ".short"));
        boolean running = getRecipeLogic().isWorking();
        lines.add(Component.translatable(running ? "ashfall.voidminer.console.mining" :
                "ashfall.console.status." + getStatus()));
        lines.add(Component.translatable("ashfall.voidminer.console.runs", ConsoleWidget.compact(runs)));
        return lines;
    }
}
