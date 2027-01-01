package com.ashfall.core.fab;

import com.ashfall.core.distillation.TowerRecipes;
import com.ashfall.core.startup.MachineModes;
import com.ashfall.core.startup.RecipeLines;

import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.machines.GCYMMachines;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;

import net.minecraft.network.chat.Component;

/**
 * Ashfall's semiconductor chemistry (the fab_* recipe types, defined in
 * ashfall-core/src/main/java/com/ashfall/core/startup/AshfallRecipeTypes.java) as modes of the normal GT machines. The machines are the ones the
 * chemistry belongs to, the modes are what the chemistry does:
 *
 * <table>
 * <tr><th>Machine</th><th>Fab modes</th></tr>
 * <tr><td>Chemical Reactor, Large Chemical Reactor</td><td>synthesis, blending, wet processing</td></tr>
 * <tr><td>Distillery</td><td>fractionation, purification</td></tr>
 * <tr><td>Distillation Facility</td><td>distillation, cryogenic rectification (its own modes)</td></tr>
 * <tr><td>Electrolyzer, Large Electrolysis Chamber</td><td>electrolysis, electrofluorination</td></tr>
 * <tr><td>Arc Furnace, Electric Blast Furnace</td><td>calcination, CVD, crystal growth</td></tr>
 * </table>
 *
 * The modes are GT recipe types, so GT's mode tab (the machine's side tab) switches between them. The single blocks
 * get their slots from all their modes, so every mode has room for its inputs and outputs.
 * <p>
 * A mode has to fit the machine it runs in: the (former) Distillation Tower had one fluid input and no item input, so the
 * cuts (which take a circuit) stay in the Distillery, and the column recipes (one fluid in, up to five out) run in
 * the tower.
 * <p>
 * The thermal modes keep their heat: the Electric Blast Furnace with GT's blast furnace rules (the coil's
 * temperature), the Arc Furnace with the temperature of its tier ({@link FabThermal}).
 */
public final class FabModes {

    private FabModes() {}

    public static void install() {
        // the chemistry of the chemical reactor, big and small
        String[] chemistry = { "fab_synthesis", "fab_blending", "fab_wet_processing" };
        MachineModes.add(GTMachines.CHEMICAL_REACTOR, chemistry);
        MachineModes.add(GTMultiMachines.LARGE_CHEMICAL_REACTOR.get(), chemistry);

        // the separations of the distillery; the Distillation Facility runs whole columns and registers its modes itself
        MachineModes.add(GTMachines.DISTILLERY, "fab_fractionation", "fab_purification");
        towerNumberLine();

        // the electrochemistry of the electrolyzer and the large electrolysis chamber
        String[] electrochemistry = { "fab_electrolysis", "fab_electrofluorination" };
        MachineModes.add(GTMachines.ELECTROLYZER, electrochemistry);
        MachineModes.add(GCYMMachines.LARGE_ELECTROLYZER.get(), electrochemistry);

        // the heat of the furnaces: the blast furnace keeps GT's rules, the arc furnace has the heat of its tier
        String[] thermal = { "fab_calcination", "fab_cvd", "fab_crystal_growth" };
        MachineModes.add(GTMachines.ARC_FURNACE, thermal);
        for (var furnace : GTMachines.ARC_FURNACE) {
            if (furnace != null) MachineModes.modifyFirst(furnace.get(), FabThermal.TIER_TEMPERATURE);
        }
        MachineModes.add(GTMultiMachines.ELECTRIC_BLAST_FURNACE.get(), thermal);
    }

    /** The recipes of the facility show their number for the Distillation Tower Module's selector. */
    private static void towerNumberLine() {
        for (String path : new String[] { "distillation_tower", "fab_distillation", "fab_cryogenic_rectification" }) {
            RecipeLines.with(path, type -> RecipeLines.addFor(type,
                    recipe -> recipe.data.contains(TowerRecipes.NUMBER_TAG) ?
                            Component.translatable("ashfall.distillation.module.recipe_id", TowerRecipes.idOf(recipe)) : null));
        }
    }
}
