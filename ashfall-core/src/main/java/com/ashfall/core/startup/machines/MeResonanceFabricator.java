package com.ashfall.core.startup.machines;

import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.ashfall.core.machine.MEResonanceFabricatorMachine;
import com.ashfall.core.machine.part.ResonanceHatchPartMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;

import net.minecraft.network.chat.Component;

/**
 * Ashfall - Certus Resonating Manufacturer: TerraFirmaGreg's ME Assembler (Core-Modern, MEAssemblerMachine and
 * TFGMultiMachines, LGPL-3.0; credits in CREDITS-textures.md, licence in licenses/) copied into GTCEu with a structure
 * of Ashfall's own: a cage of AE2 casings and steel pipe casings around a core of vibrant quartz glass, the Resonating
 * Fluix Hatch and the Data Access Hatch on the deck. The Liquid Resonating Fluix in the hatch is the stabiliser: while
 * there is some, the machine batches its crafts; every craft cycle drinks a few millibuckets of it. No overclocks.
 * Recipe type: gtceu:me_assembler (id as in TFG, so its recipes can be taken over unchanged).
 * Controller logic, the stabiliser hatch and the recipe page: Ashfall Core (MEResonanceFabricatorMachine,
 * ResonanceHatchPartMachine). Blocks: ashfall:ae2_machine_casing (AshfallBlocks), gtceu:steel_pipe_casing, ae2:quartz_vibrant_glass.
 *
 * Differences from TFG: parts have a maximum only (one energy hatch at most, one maintenance hatch at most), the machine
 * has no 'moon only' rule (its recipes ask for a cleanroom instead), and the Budding Certus is gone: the fluix
 * stabiliser takes its place.
 */
public final class MeResonanceFabricator {

    private MeResonanceFabricator() {}

    /** GT's data hatch rule; where research is switched off, a plain casing. */
    private static MultiPredicate researchHatch(MultiPredicate casing) {
        MultiPredicate hatch = Predicates.dataHatchPredicate();
        return hatch == null ? casing : hatch;
    }

    public static void register() {
        // Resonating Fluix Hatch: the stabiliser input of the Certus Resonating Manufacturer, and the only place
        // Liquid Resonating Fluix goes into it. HV-UHV. Tank: 1000 mB x 2^tier (8,000 mB at HV).

        AshfallMachines.tiered("resonance_hatch", new int[] { GTValues.HV, GTValues.EV, GTValues.IV, GTValues.LuV, GTValues.ZPM, GTValues.UV,
            GTValues.UHV },
                (holder, tier) -> new ResonanceHatchPartMachine(holder, tier),
                (tier, builder) -> builder
                        .lang("" + GTValues.VN[tier] + " Resonating Fluix Hatch")
                        .rotationState(RotationState.ALL)
                        .colorOverlayTieredHullModel("overlay_pipe_in_emissive", (String) null, "overlay_fluid_hatch")
                        .abilities(ResonanceHatchPartMachine.RESONANCE_INPUT)
                        .tooltips(Component.translatable("ashfall.resonance_hatch.tooltip.0"),
                            Component.translatable("ashfall.resonance_hatch.tooltip.1"),
                            Component.translatable("ashfall.tooltip.fluid_storage_capacity", "" + (1000 << tier))));

        // 5 wide x 4 high x 5 deep, aisles back -> front (the controller's last), rows bottom -> top. The bottom layer
        // is the deck: AE2 casings (C) with the hatches, the Data Access Hatch (H) and the steel pipe casing (P) in the
        // middle; above it a cage of AE2 casings around a core of vibrant quartz glass (G), the walls' inside is any
        // block. Parts have a maximum only (setMaxGlobalLimited(max, preview count)).

        AshfallMachines.multiblock("me_assembler", holder -> new MEResonanceFabricatorMachine(holder), b -> b
                .lang("Certus Resonating Manufacturer")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("me_assembler"))
                .alwaysTryModifyRecipe(true)
                .recipeModifiers(MEResonanceFabricatorMachine.RESONANCE)
                .appearanceBlock(AshfallMachines.blockSupplier("ashfall:ae2_machine_casing"))
                .tooltips(AshfallMachines.lines("ashfall.me_fabricator.tooltip.", 5))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle(" CHC ", " C C ", " C C ", " C C ")
                    .aisle("CCCCC", "CCGCC", "CCGCC", " C C ")
                    .aisle("CCPCC", "CC CC", "CCGCC", " C C ")
                    .aisle("CCCCC", "CCGCC", "CCGCC", " C C ")
                    .aisle(" CXC ", " C C ", " C C ", " C C ")
                    .where('X', Predicates.controller(definition))
                    .where('P', AshfallMachines.blocks("gtceu:steel_pipe_casing"))
                    .where('G', AshfallMachines.blocks("ae2:quartz_vibrant_glass"))
                    .where('C', AshfallMachines.blocks("ashfall:ae2_machine_casing")
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(9, 3))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(3, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(ResonanceHatchPartMachine.RESONANCE_INPUT).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(1, 1)))
                    .where('H', researchHatch(AshfallMachines.blocks("ashfall:ae2_machine_casing")))
                    .where(' ', Predicates.any())
                    .build())
                // AE2 casings with the manufacturer's own controller face
                .workableCasingModel(AshfallMachines.rl("ashfall:block/ae2_machine_casing"), AshfallMachines.rl("gtceu:block/multiblock/me_resonator")));
    }
}
