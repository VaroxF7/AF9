package com.ashfall.core.machine;

import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.ui.GuiTextures;
import com.ashfall.core.AshfallCore;
import com.ashfall.core.machine.part.ResonanceHatchPartMachine;

import com.gregtechceu.gtceu.api.GTValues;
import com.ashfall.core.ui.SlotWidget;
import com.ashfall.core.ui.TankWidget;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ResearchData;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.ParallelLogic;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.recipe.condition.ResearchCondition;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.utils.ResearchManager;

import com.ashfall.core.ui.GuiTextureGroup;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import com.gregtechceu.gtceu.api.transfer.handler.FluidTank;
import net.minecraft.core.registries.BuiltInRegistries;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The Certus Resonating Manufacturer, copied from TerraFirmaGreg's ME Assembler ({@code MEAssemblerMachine},
 * TerraFirmaGreg-Team/Core-Modern, LGPL-3.0; credits in CREDITS-textures.md, licence in licenses/): a Certus-powered
 * assembler that runs on Liquid Resonating Fluix. The fluid is the stabiliser: while the Resonating Fluix Hatch has
 * some, the Manufacturer batches its crafts (as many parallel runs as the batch time allows), and every craft cycle
 * drinks a little of it; without it, each recipe runs alone. No overclocks: the fluid alone makes the difference.
 * Structure, hatches and recipes: the KubeJS script {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/MeResonanceFabricator.java}.
 */
public class MEResonanceFabricatorMachine extends AshfallMultiblock {

    public static final String TYPE = "me_assembler";
    /** The Resonating Fluix Hatch at HV, in the structure preview. */
    public static final String RESONANCE_HATCH = "hv_resonance_hatch";
    /** The stabiliser the machine runs on. */
    public static final String STABILISER = ResonanceHatchPartMachine.STABILISER;

    private final List<ResonanceHatchPartMachine> stabilisers = new ArrayList<>();

    public MEResonanceFabricatorMachine(BlockEntityCreationInfo holder) {
        super(holder);
        this.batchEnabled = true; // the machine batches on its own; the toggle in the GUI still switches it off
    }

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        stabilisers.clear();
        for (MultiblockPartMachine part : getParts()) {
            if (part instanceof ResonanceHatchPartMachine hatch) {
                stabilisers.add(hatch);
            }
        }
    }

    @Override
    protected void onStructureInvalid() {
        super.onStructureInvalid();
        stabilisers.clear();
    }

    /** The millibuckets of Liquid Resonating Fluix in the machine's hatches. */
    public int stabiliserAmount() {
        int total = 0;
        for (ResonanceHatchPartMachine hatch : stabilisers) {
            total += hatch.amount();
        }
        return total;
    }

    /** While the stabiliser is there, the machine batches. */
    public boolean isStabilised() {
        return stabiliserAmount() > 0;
    }

    @Override
    public boolean beforeWorking(@Nullable GTRecipe recipe) {
        if (!super.beforeWorking(recipe)) return false;
        if (recipe == null) return true;
        // the stabiliser pays for the craft: a few millibuckets per parallel run
        int runs = Math.max(1, recipe.batchParallels);
        int left = runs;
        for (ResonanceHatchPartMachine hatch : stabilisers) {
            if (left <= 0) break;
            left -= hatch.drain(left);
        }
        return true;
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        super.addDisplayText(textList);
        if (!isFormed()) return;

        int amount = stabiliserAmount();
        if (amount > 0) {
            textList.add(Component.translatable("ashfall.me_fabricator.stabilised",
                    Component.literal(String.format("%,d", amount)).withStyle(ChatFormatting.AQUA))
                    .withStyle(ChatFormatting.GRAY));
        } else {
            textList.add(Component.translatable("ashfall.me_fabricator.unstabilised").withStyle(ChatFormatting.YELLOW));
        }
    }

    /**
     * The Manufacturer's only recipe modifier (used with {@code alwaysTryModifyRecipe}): a recipe above the
     * machine's voltage tier does not run, and with the stabiliser in the hatch the craft is batched (as many
     * parallel runs as the batch time allows). Without it every recipe runs on its own.
     */
    public static final RecipeModifier RESONANCE = MEResonanceFabricatorMachine::resonanceModifier;

    public static @NotNull ModifierFunction resonanceModifier(@NotNull MetaMachine machine, @NotNull GTRecipe recipe) {
        if (!(machine instanceof MEResonanceFabricatorMachine meMachine)) {
            return RecipeModifier.nullWrongType(MEResonanceFabricatorMachine.class, machine);
        }

        if (RecipeHelper.getRecipeEUtTier(recipe) > meMachine.getTier()) {
            return ModifierFunction.cancel(Component.translatable("gui.gtceu.recipe_modifier.insufficient_voltage"));
        }

        if (!meMachine.isBatchEnabled() || !meMachine.isStabilised()) return ModifierFunction.IDENTITY;
        if (recipe.duration >= ConfigHolder.INSTANCE.machines.batchDuration) return ModifierFunction.IDENTITY;

        int parallel = ConfigHolder.INSTANCE.machines.batchDuration / recipe.duration;
        parallel = ParallelLogic.getParallelAmountWithoutEU(machine, recipe, parallel);
        if (parallel <= 1) return ModifierFunction.IDENTITY;

        return ModifierFunction.builder()
                .inputModifier(ContentModifier.multiplier(parallel))
                .outputModifier(ContentModifier.multiplier(parallel))
                .durationMultiplier(parallel)
                .batchParallels(parallel)
                .build();
    }

    // ---- the recipe type: research slot, the data orb and the stabiliser on the recipe page ----

    // ---- the structure preview: the cage with its hatches ----

    private static Block block(String id) {
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        return block == null ? Blocks.AIR : block;
    }
}
