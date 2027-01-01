package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.ChemicalPlantMachine;
import com.ashfall.core.pattern.ChemicalPlantPipes;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Chemical Plant: a 6 x 4 x 6 plant of real GT fluid pipes (Bronze Huge, Stainless Steel Quadruple, Niobium-Titanium
 * Huge), taken 1:1 from Janne's structure file (testing.nbt), block by block with the file's exact pipe connections: the
 * pattern asks for the exact pipe and the exact connection mask at every pipe spot (ashfall-core ChemicalPlantPipes), and the
 * controller connects the pipes of an auto-built plant itself while it is unformed. The file's casings (Module Casing, a
 * stand-in until the plant gets its own) take the hatches; the controller replaces the casing in the front wall (the file
 * had none). Test version: it runs the Chemical Reactor's and the Large Chemical Reactor's recipes.
 *
 * Rows bottom -&gt; top, aisles back -&gt; front (the controller's last), columns as in the file's x, left to right as seen
 * from the front. The file stands in the world with the controller facing SOUTH. A space is anything.
 */
public final class ChemicalPlant {

    private ChemicalPlant() {}

    public static void register() {
        AshfallMachines.multiblock("chemical_plant", holder -> new ChemicalPlantMachine(holder), b -> b
                .lang("Chemical Plant")
                .rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false)
                .recipeTypes(AshfallMachines.type("chemical_reactor"), AshfallMachines.type("large_chemical_reactor"))
                .recipeModifiers(GTRecipeModifiers.PARALLEL_HATCH, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:dtpf_module_casing"))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle(" CC   ", " CC   ", " a    ", " a    ", " bcde ", "  f   ")
                    .aisle(" CCC  ", " CCC  ", "  g   ", "      ", "    h ", "  i   ")
                    .aisle("  CCC ", "  CCC ", "  j a ", "  k a ", "  k l ", "  m   ")
                    .aisle("   CC ", "   SC ", "      ", "      ", "      ", "      ")
                    .where('S', Predicates.controller(definition))
                    .where('C', AshfallMachines.blocks("ashfall:dtpf_module_casing")
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(4, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(4, 1))
                        .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .where('a', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 3))
                    .where('b', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 33))
                    .where('c', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 50))
                    .where('d', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 48))
                    .where('e', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 24))
                    .where('f', ChemicalPlantPipes.pipe("gtceu:stainless_steel_quadruple_fluid_pipe", 9))
                    .where('g', ChemicalPlantPipes.pipe("gtceu:niobium_titanium_huge_fluid_pipe", 9))
                    .where('h', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 12))
                    .where('i', ChemicalPlantPipes.pipe("gtceu:stainless_steel_quadruple_fluid_pipe", 12))
                    .where('j', ChemicalPlantPipes.pipe("gtceu:stainless_steel_quadruple_fluid_pipe", 7))
                    .where('k', ChemicalPlantPipes.pipe("gtceu:stainless_steel_quadruple_fluid_pipe", 3))
                    .where('l', ChemicalPlantPipes.pipe("gtceu:bronze_huge_fluid_pipe", 5))
                    .where('m', ChemicalPlantPipes.pipe("gtceu:stainless_steel_quadruple_fluid_pipe", 5))
                    .build())
                .workableCasingModel(AshfallMachines.rl("ashfall:block/dtpf_module_casing"), AshfallMachines.rl("gtceu:block/multiblock/large_chemical_reactor")));
    }
}
