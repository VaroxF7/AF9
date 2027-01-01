package com.ashfall.core.mixin.gtceu;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;

import brachy.modularui.api.drawable.Text;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.value.sync.IntSyncValue;
import brachy.modularui.value.sync.PanelSyncManager;

import net.minecraft.network.chat.Component;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Fusion ramp: a fusion reactor runs faster the longer it runs without a pause, after the Plasma
 * Forge's warmth ({@code PlasmaForgeMachine}, same numbers: full ramp after 30 minutes, runs take
 * 25 % less time). Unlike the forge it keeps no state of its own: the ramp is estimated from GT's
 * own consecutive-craft counter times the run time, both persisted and synced by GT, so a ramp
 * survives reloads and resets whenever the line breaks (inputs out, structure broken, suspend).
 * EU/t never changes; cancelling modifiers (reactor not ready, wrong class) pass through
 * untouched, and every fusion tier ramps (Mk1 through the Mega, one class).
 */
@Mixin(value = FusionReactorMachine.class)
public abstract class FusionReactorMixin {

    /** Minutes of continuous running for the full ramp; the time discount at the full ramp, percent. */
    @Unique
    private static final int ashfall$RAMP_MINUTES = 30;
    @Unique
    private static final int ashfall$TIME_PERCENT = 25;
    @Unique
    private static final long ashfall$RAMP_TICKS = ashfall$RAMP_MINUTES * 60L * 20L;

    @Inject(method = "recipeModifier", at = @At("RETURN"), cancellable = true)
    private static void ashfall$fusionRamp(MetaMachine machine, GTRecipe recipe,
            CallbackInfoReturnable<ModifierFunction> cir) {
        if (!(machine instanceof FusionReactorMachine fusion)) return;
        ModifierFunction base = cir.getReturnValue();
        // a cancelling modifier carries its failure reason; only ramp plain successes
        if (base == null || base.getFailReason() != ModifierFunction.DEFAULT_FAILURE) return;
        double ramp = ashfall$getRamp(fusion);
        if (ramp <= 0) return;
        cir.setReturnValue(base.andThen(ModifierFunction.builder()
                .durationMultiplier(1 - ashfall$TIME_PERCENT / 100.0 * ramp)
                .build()));
    }

    @Inject(method = "getWidgetsForDisplay", at = @At("RETURN"), cancellable = true)
    private void ashfall$fusionRampLine(PanelSyncManager syncManager, CallbackInfoReturnable<List<IWidget>> cir) {
        FusionReactorMachine fusion = (FusionReactorMachine) (Object) this;
        IntSyncValue percent = syncManager.getOrCreateSyncHandler("ashfallFusionRamp", IntSyncValue.class,
                () -> new IntSyncValue(() -> (int) Math.round(ashfall$TIME_PERCENT * ashfall$getRamp(fusion))));
        List<IWidget> lines = new ArrayList<>(cir.getReturnValue());
        lines.add(Text.dynamic(() -> Component.translatable("ashfall.fusion.ramp", percent.getIntValue())).asWidget());
        cir.setReturnValue(lines);
    }

    /** How far the ramp has built, 0 to 1: consecutive crafts times the run time, over 30 minutes. */
    @Unique
    private static double ashfall$getRamp(FusionReactorMachine fusion) {
        var logic = fusion.getRecipeLogic();
        if (logic == null) return 0;
        long ticks = (long) logic.getConsecutiveRecipes() * Math.max(1, logic.getDuration());
        if (ticks <= 0) return 0;
        return Math.min(1.0, ticks / (double) ashfall$RAMP_TICKS);
    }
}
