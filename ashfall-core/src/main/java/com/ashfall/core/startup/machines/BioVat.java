package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.AshfallMachineModels;
import com.ashfall.core.machine.BioVatMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;

/**
 * Ashfall - Bio Vat: GTNH's Bacterial Vat (BartWorks MTEBioVat in GT5-Unofficial, MIT; credits in CREDITS-textures.md,
 * licence in licenses/) in GTCEu. It replaces the Bacteria Breeding Station: the same 5 x 4 x 5 shell of clean
 * stainless casing with a 3 x 3 x 2 tank behind glass (the original's shape: controller front-bottom-centre, hatches in
 * the casings), and the original's rules (ashfall-core BioVatMachine): the glass of the tank sets which recipes run
 * (tempered 1, laminated 2, fusion 3), a run is multiplied by how full the output hatch is, and the culture is seen
 * standing in the tank (ashfall-core BioVatRender). The controller face is the original's (distillation tower overlay).
 * Biochaff fed here grows the cultures of the Water Filtration Plant's LuV/ZPM biosorption modes. Recipes:
 * server_scripts/mods/gtceu/bio_vat.js
 *
 * Rows bottom -&gt; top in each aisle, aisles back -&gt; front. Fluid hatches have a maximum only, never a required count
 * (setMaxGlobalLimited(max, preview count)).
 */
public final class BioVat {

    private BioVat() {}

    public static void register() {
        AshfallMachines.multiblock("bio_vat", holder -> new BioVatMachine(holder), b -> b
                .lang("Bio Vat")
                .rotationState(RotationState.NON_Y_AXIS)
                .recipeTypes(AshfallMachines.type("bio_vat"))
                // glass gate and fill bonus first, then perfect overclocks
                .recipeModifiers(BioVatMachine.VAT, GTRecipeModifiers.OC_PERFECT)
                .appearanceBlock(GTBlocks.CASING_STAINLESS_CLEAN)
                .tooltips(AshfallMachines.lines("ashfall.bio_vat.tooltip.", 4))
                .pattern(definition -> FactoryBlockPattern.start()
                    .aisle("XXXXX", "GGGGG", "GGGGG", "XXXXX")
                    .aisle("XXXXX", "GAAAG", "GAAAG", "XXXXX")
                    .aisle("XXXXX", "GAAAG", "GAAAG", "XXXXX")
                    .aisle("XXXXX", "GAAAG", "GAAAG", "XXXXX")
                    .aisle("XXSXX", "GGGGG", "GGGGG", "XXXXX")
                    .where('S', Predicates.controller(definition))
                    .where('X', Predicates.blocks(GTBlocks.CASING_STAINLESS_CLEAN.get())
                        .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                        .and(Predicates.abilities(PartAbility.EXPORT_FLUIDS).setMaxGlobalLimited(1, 1))
                        .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    // the three glasses, one tier each; the weakest pane sets the vat's tier (BioVatMachine)
                    .where('G', AshfallMachines.blocks("gtceu:tempered_glass", "gtceu:laminated_glass", "gtceu:fusion_glass"))
                    .where('A', Predicates.air())
                    .build())
                // clean stainless casing with GTNH's distillation tower face, and the culture standing in the tank
                .model(AshfallMachineModels.workableCasingWithBioVat(
                    AshfallMachines.rl("gtceu:block/casings/solid/machine_casing_clean_stainless_steel"),
                    AshfallMachines.rl("gtceu:block/multiblock/bio_vat"), 0.5f, 2.0f))
                .hasBER(true));
    }
}
