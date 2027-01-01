package com.ashfall.core.staged;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.trait.feature.IRecipeLogicModifierTrait;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.common.data.GTItems;

import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.fluids.FluidStack;


import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs staged recipes one step at a time, the way Star Technology's layered recipes run (the {@code
 * LayeredRecipeLogic} of its GTCEu fork): only recipes carrying {@code ashfall_staged} data are ever considered, the
 * first matching step starts the craft, and each finished step chains into the next. A step only matches while the
 * machine holds exactly its inputs (programmed circuits aside) — anything more fails the step, so the player feeds
 * the craft stage by stage instead of dumping everything in at once.
 * <p>
 * A craft is modified once, when it starts: the machine's modifier for the first step (overclocks, parallels) is
 * applied to every step, so the whole craft runs on the same overclock and the same parallel count, as it does there
 * (its fork passes the root's modifier down to the layers).
 * <p>
 * The steps live only in memory ({@link #stagedSteps}); what persists is the root id and the stage index, and every
 * computed step carries both stamps, so the sequence rebuilds itself after a reload.
 */
public class StagedRecipeLogic extends RecipeLogic {

    /** Id of the staged root recipe of the running craft, "" when idle. */
    @SaveField
    private String stagedRoot = "";
    /** Index of the running (or next) step, -1 when idle. */
    @SaveField
    private int stagedIndex = -1;
    /** Fully finished staged crafts, for the console. */
    @SaveField
    private long craftsCompleted;

    /** The running craft's steps, modified, in order; empty when idle. */
    private List<GTRecipe> stagedSteps = List.of();
    /** The running craft's root recipe, for the repeat run after the last step. */
    private GTRecipe stagedRootRecipe;
    /** True while a staged craft is loaded (running or waiting for the next step's inputs). */
    public boolean hasStagedCraft() {
        return !craft().isEmpty();
    }

    public int getStageIndex() {
        return stagedIndex;
    }

    public int getStageCount() {
        return craft().size();
    }

    public long getCraftsCompleted() {
        return craftsCompleted;
    }

    public List<GTRecipe> getStagedSteps() {
        return craft();
    }

    /** The craft's last step, the one with the outputs; null when idle. */
    public GTRecipe getLastStep() {
        List<GTRecipe> steps = craft();
        return steps.isEmpty() ? null : steps.get(steps.size() - 1);
    }

    /**
     * The step whose inputs go in next: the one the craft waits for, or the one after the running step; null when
     * idle and on the last step.
     */
    public GTRecipe getNextStep() {
        List<GTRecipe> steps = craft();
        if (stagedIndex < 0 || steps.isEmpty()) return null;
        if (lastRecipe == null) return steps.get(Math.min(stagedIndex, steps.size() - 1));
        return stagedIndex < steps.size() - 1 ? steps.get(stagedIndex + 1) : null;
    }

    /** Ticks of all steps of the craft together. */
    public int getCraftDuration() {
        int total = 0;
        for (GTRecipe step : craft()) total += step.duration;
        return total;
    }

    /** Ticks of the craft done: the finished steps and the running one's progress. */
    public int getCraftProgress() {
        List<GTRecipe> steps = craft();
        int done = getProgress();
        for (int i = 0; i < stagedIndex && i < steps.size(); i++) done += steps.get(i).duration;
        return done;
    }

    /**
     * The step detector cover's signal: the steps begun (the running one counts), so the number of the step to feed
     * next, and 0 again on the last step and while idle.
     */
    public int getCoverRedstoneOutput() {
        int result = stagedIndex + (lastRecipe == null ? 0 : 1);
        if (result == craft().size()) result = 0;
        return Math.clamp(result, 0, 15);
    }

    /** Aborts the running craft (the console's cancel button); already-consumed inputs are not refunded. */
    public void cancelStagedCraft() {
        resetRecipeLogic();
    }

    @Override
    public Iterator<GTRecipe> searchRecipe() {
        List<GTRecipe> steps = craft();
        if (!steps.isEmpty()) {
            if (stagedIndex < 0 || stagedIndex >= steps.size()) return Collections.emptyIterator();
            return Collections.singleton(steps.get(stagedIndex)).iterator();
        }
        // a fresh craft: every staged recipe whose first step matches
        List<GTRecipe> matches = new ArrayList<>();
        for (GTRecipe root : StagedRecipes.allRecipes(getRLMachine().getRecipeType())) {
            if (!StagedRecipeData.isStaged(root)) continue;
            List<GTRecipe> first = StagedRecipes.getSteps(root);
            if (!first.isEmpty() && matchRecipe(first.get(0)).isSuccess()) matches.add(first.get(0));
        }
        return matches.iterator();
    }

    @Override
    public boolean checkMatchedRecipeAvailable(GTRecipe match) {
        GTRecipe run = match;
        GTRecipe root = null;
        List<GTRecipe> fresh = null;
        if (stagedSteps.isEmpty()) {
            // a craft begins: its steps are modified here, all with the first step's modifier
            root = StagedRecipes.findRoot(getRLMachine().getRecipeType(), match.data.getStringOr(StagedRecipes.KEY_ROOT, ""));
            fresh = root == null ? null : modifiedSteps(root);
            if (fresh == null) return false;
            run = fresh.get(0);
        }
        // otherwise a later step of the running craft, modified with it

        if (checkRecipe(run).isSuccess()) {
            if (fresh != null) load(root, fresh, 0);
            // the machine or its inputs refused it after all: no craft began
            if (!start(run) && fresh != null) clearStaged();
        }
        if (lastRecipe != null && getStatus() == Status.WORKING) {
            lastOriginRecipe = null;
            lastFailedMatches = null;
            return true;
        }
        return false;
    }

    /** Takes a step's inputs and runs it; false when the machine or its inputs refused it. */
    private boolean start(GTRecipe step) {
        if (lastRecipe != null && !step.equals(lastRecipe)) chanceCaches.clear();
        // what runs is a copy of the step, so "it runs" is told from there being a recipe at all
        lastRecipe = null;
        lastUnrolledRecipe = null;
        setupRecipe(step);
        return lastRecipe != null;
    }

    @Override
    public void setupRecipe(GTRecipe recipe) {
        super.setupRecipe(recipe);
        // never run a step again from GT's "same recipe again" shortcut: the next one is chosen in onRecipeFinish
        recipeDirty = true;
    }

    @Override
    public void onRecipeFinish() {
        getRLMachine().afterWorking();
        if (lastRecipe == null) return;

        boolean finishedLast = false;
        if (StagedRecipes.isStep(lastRecipe)) {
            // after a reload the running step is all there is: its stamps rebuild the craft
            if (craft().isEmpty() && !restore(lastRecipe.data.getStringOr(StagedRecipes.KEY_ROOT, ""),
                    lastRecipe.data.getIntOr(StagedRecipes.KEY_STAGE, 0))) {
                clearStaged();
            } else {
                stagedIndex++;
                if (stagedIndex >= stagedSteps.size()) finishedLast = true;
            }
        }

        runAttempt = 0;
        runDelay = 0;
        consecutiveRecipes++;
        handleRecipeIO(lastRecipe, IO.OUT);

        if (suspendAfterFinish) {
            if (finishedLast) {
                craftsCompleted++;
                clearStaged();
            }
            setStatus(Status.SUSPEND);
            consecutiveRecipes = 0;
            progress = 0;
            duration = 0;
            isActive = false;
            lastRecipe = null;
            lastUnrolledRecipe = null;
            syncDataHolder.resyncAllFields();
            return;
        }

        if (finishedLast) {
            // the craft is done: clear first, then start the same craft again when its first step still matches
            craftsCompleted++;
            GTRecipe root = stagedRootRecipe;
            String rootId = stagedRoot;
            clearStaged();
            if (root == null) root = StagedRecipes.findRoot(getRLMachine().getRecipeType(), rootId);
            List<GTRecipe> again = root == null ? null : modifiedSteps(root);
            if (again != null && checkRecipe(again.get(0)).isSuccess()) {
                load(root, again, 0);
                if (start(again.get(0))) return;
                clearStaged();
            }
        } else if (!stagedSteps.isEmpty()) {
            // the next step, already modified with the craft
            GTRecipe next = stagedSteps.get(stagedIndex);
            if (checkRecipe(next).isSuccess() && start(next)) return;
        }

        setStatus(Status.IDLE);
        lastRecipe = null; // a step never runs again from lastRecipe
        lastUnrolledRecipe = null;
        consecutiveRecipes = 0;
        progress = 0;
        duration = 0;
        isActive = false;
        syncDataHolder.resyncAllFields();
    }

    @Override
    protected ActionResult checkRecipe(GTRecipe recipe) {
        ActionResult normal = super.checkRecipe(recipe);
        if (!normal.isSuccess() || !StagedRecipes.isStep(recipe)) return normal;

        // the step matches, but only when the machine holds nothing beyond it: no pre-loading later steps
        List<Ingredient> items = new ArrayList<>();
        for (Content raw : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            items.add(ItemRecipeCapability.CAP.of(raw.content()).ingredient());
        }
        List<FluidIngredient> fluids = new ArrayList<>();
        for (Content raw : recipe.getInputContents(FluidRecipeCapability.CAP)) {
            fluids.add(FluidRecipeCapability.CAP.of(raw.content()).ingredient());
        }
        boolean extra = held(ItemRecipeCapability.CAP).anyMatch(content -> content instanceof ItemStack stack &&
                !stack.isEmpty() && !stack.is(GTItems.PROGRAMMED_CIRCUIT.get()) &&
                items.stream().noneMatch(need -> need.test(stack))) ||
                held(FluidRecipeCapability.CAP).anyMatch(content -> content instanceof FluidStack stack &&
                        !stack.isEmpty() && fluids.stream().noneMatch(need -> need.test(stack)));
        if (extra) {
            return ActionResult.fail(Component.translatable("ashfall.recipe.staged.extra_inputs"), null, IO.IN);
        }
        return ActionResult.SUCCESS;
    }

    /** What lies in the machine's inputs. */
    private Stream<Object> held(RecipeCapability<?> capability) {
        return getRLMachine().getCapabilitiesFlat(IO.IN, capability).stream()
                .flatMap(handler -> handler.getContents().stream());
    }

    /** A craft that is interrupted (the structure broke) is lost, the running step included. */
    @Override
    public void interruptRecipe() {
        getRLMachine().afterWorking();
        setStatus(Status.IDLE);
        progress = 0;
        duration = 0;
        lastRecipe = null;
        lastUnrolledRecipe = null;
        clearStaged();
        syncDataHolder.resyncAllFields();
    }

    @Override
    public void resetRecipeLogic() {
        clearStaged();
        super.resetRecipeLogic();
    }

    /**
     * The running craft's steps. After a reload they are gone while the root id and the stage are still there: they
     * are built again from those (and, should the machine not be able to modify them yet, on a later call).
     */
    private List<GTRecipe> craft() {
        if (stagedSteps.isEmpty() && stagedIndex >= 0 && !stagedRoot.isEmpty() && !isRemote()) {
            restore(stagedRoot, stagedIndex);
        }
        return stagedSteps;
    }

    /** Rebuilds the craft of a root id at a stage; false when it cannot be (clears it when its recipe is gone). */
    private boolean restore(String rootId, int stage) {
        GTRecipe root = StagedRecipes.findRoot(getRLMachine().getRecipeType(), rootId);
        if (root == null) {
            clearStaged();
            return false;
        }
        List<GTRecipe> steps = modifiedSteps(root);
        if (steps == null) return false;
        load(root, steps, Math.clamp(stage, 0, steps.size() - 1));
        return true;
    }

    /**
     * A root's steps as the machine runs them: each with the machine's modifier for the first step, so one overclock
     * and one parallel count for the whole craft. Null when the machine cannot run it (or it has no steps).
     */
    private List<GTRecipe> modifiedSteps(GTRecipe root) {
        List<GTRecipe> steps = StagedRecipes.getSteps(root);
        if (steps.isEmpty()) return null;
        MetaMachine self = getRLMachine().self();
        var limits = getRLMachine().getOutputLimits();
        ModifierFunction modifier = self.getDefinition().getRecipeModifier()
                .getModifier(self, RecipeHelper.trimRecipeOutputs(steps.get(0), limits));
        List<GTRecipe> modified = new ArrayList<>(steps.size());
        for (GTRecipe step : steps) {
            GTRecipe result = modifier.apply(RecipeHelper.trimRecipeOutputs(step, limits));
            for (var trait : self.getTraitHolder().getTraitsByInterface(IRecipeLogicModifierTrait.class)) {
                if (result != null) result = trait.modifyRecipe(result);
            }
            if (result == null) return null;
            modified.add(result);
        }
        return modified;
    }

    private void load(GTRecipe root, List<GTRecipe> steps, int stage) {
        stagedSteps = steps;
        stagedRootRecipe = root;
        stagedRoot = root.id == null ? "" : root.id.toString();
        stagedIndex = stage;
    }

    private void clearStaged() {
        stagedSteps = List.of();
        stagedRootRecipe = null;
        stagedRoot = "";
        stagedIndex = -1;
    }
}
