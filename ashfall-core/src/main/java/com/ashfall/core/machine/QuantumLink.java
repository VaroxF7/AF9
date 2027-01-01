package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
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
        for (MultiblockMachineDefinition def : new MultiblockMachineDefinition[] { GTMultiMachines.ASSEMBLY_LINE.get(),
                GTMultiMachines.LARGE_CHEMICAL_REACTOR.get(), GTMultiMachines.ELECTRIC_BLAST_FURNACE.get(), GTMultiMachines.MULTI_SMELTER.get(),
                GTMultiMachines.CRACKER.get(), GTMultiMachines.VACUUM_FREEZER.get() }) {
            if (def == null) continue;
            RecipeModifier original = def.getRecipeModifier();
            def.setRecipeModifier(original == null ? QuantumComputerMachine.DISCOUNT :
                    new RecipeModifierList(QuantumComputerMachine.DISCOUNT, original));
        }
    }
}
