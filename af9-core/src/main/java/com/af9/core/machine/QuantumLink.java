package com.af9.core.machine;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifierList;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;

/**
 * Puts the Quantum Computer's discount ({@link QuantumComputerMachine#DISCOUNT}) on GT's Assembly Line, in front of its own
 * modifiers (docs/dynamic-recipes.md section 8). Before any machine is created, like the fab modes.
 */
public final class QuantumLink {

    private QuantumLink() {}

    public static void install() {
        MultiblockMachineDefinition line = GTMultiMachines.ASSEMBLY_LINE;
        RecipeModifier original = line.getRecipeModifier();
        line.setRecipeModifier(original == null ? QuantumComputerMachine.DISCOUNT :
                new RecipeModifierList(QuantumComputerMachine.DISCOUNT, original));
    }
}
