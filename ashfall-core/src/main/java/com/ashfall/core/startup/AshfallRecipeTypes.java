package com.ashfall.core.startup;

import com.ashfall.core.common.AshfallSounds;
import com.ashfall.core.registry.AshfallRegistrate;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.gui.GTRecipeTypeUILayout;
import com.gregtechceu.gtceu.api.recipe.gui.ProgressBarTextureSet;
import com.gregtechceu.gtceu.api.registry.registrate.builder.GTRecipeTypeBuilder;
import com.gregtechceu.gtceu.api.sound.SoundEntry;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.utils.ResearchManager;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.common.mui.GTGuiTextures;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;

import brachy.modularui.drawable.UITexture;
import brachy.modularui.drawable.progress.CircularProgressDrawable;

import org.jetbrains.annotations.Nullable;

import java.util.function.UnaryOperator;

/**
 * Ashfall's GregTech recipe types (they were KubeJS startup scripts), under the gtceu namespace like before: the ids
 * are unchanged ({@code gtceu:<name>}). Where each type's recipes and machine are: docs/ and the machine classes; the
 * comments say what the slots are for. The farming types live in Ashfall's Mystical Agriculture, and
 * {@code gtceu:spooling} in Ashfall's GregTech.
 */
public final class AshfallRecipeTypes {

    private AshfallRecipeTypes() {}

    /** The recipe type {@code gtceu:<name>} (GregTech's or Ashfall's), null when there is none. */
    public static @Nullable GTRecipeType get(String name) {
        return BuiltInRegistries.RECIPE_TYPE.getValue(GTCEu.id(name)) instanceof GTRecipeType type ? type : null;
    }

    private static final Holder<SoundEntry> ORBITAL_STATION = Holder.direct(AshfallSounds.ORBITAL_STATION);
    private static final Holder<SoundEntry> PARTICLE_ACCELERATOR = Holder.direct(AshfallSounds.PARTICLE_ACCELERATOR);

    /** How a type's progress bar looks. */
    private interface Bar extends UnaryOperator<GTRecipeTypeUILayout.Builder> {}

    private static Bar bar(ProgressBarTextureSet set) {
        return ui -> ui.setProgressBar(set);
    }

    private static Bar bar(UITexture texture) {
        return bar(new ProgressBarTextureSet(texture));
    }

    /** GT's turning circle of the Mixer and the Chemical Bath. */
    private static Bar circle(UITexture[] emptyAndFull) {
        return ui -> ui.setProgressBarSupplier((layout, value, machine) -> new CircularProgressDrawable()
                .emptyTexture(emptyAndFull[0]).filledTexture(emptyAndFull[1]).clockwise().asWidget().value(value));
    }

    /** One type: category, item in/out, fluid in/out, progress bar, sound. */
    private static GTRecipeTypeBuilder type(String name, String category, IO io, int itemsIn, int itemsOut,
                                            int fluidsIn, int fluidsOut, Bar bar, Holder<SoundEntry> sound) {
        return type(name, category, io, itemsIn, itemsOut, fluidsIn, fluidsOut, bar, sound, UnaryOperator.identity());
    }

    private static GTRecipeTypeBuilder type(String name, String category, IO io, int itemsIn, int itemsOut,
                                            int fluidsIn, int fluidsOut, Bar bar, Holder<SoundEntry> sound,
                                            UnaryOperator<GTRecipeTypeUILayout.Builder> overlay) {
        return AshfallRegistrate.GT.recipeType(name, category == null ? GTRecipeTypes.ELECTRIC : category)
                .setMaxIOSize(itemsIn, itemsOut, fluidsIn, fluidsOut)
                .setEUIO(io)
                .UI(ui -> overlay.apply(bar.apply(ui)))
                .setSound(sound);
    }

    private static GTRecipeTypeBuilder multi(String name, int itemsIn, int itemsOut, int fluidsIn, int fluidsOut,
                                             Bar bar, Holder<SoundEntry> sound) {
        return type(name, GTRecipeTypes.MULTIBLOCK, IO.IN, itemsIn, itemsOut, fluidsIn, fluidsOut, bar, sound);
    }

    public static void register() {
        // advanced_circuit_manufacturer: up to 16 items and 4 fluids in, one item out; computation through the
        // computation hatch
        multi("advanced_circuit_manufacturer", 16, 1, 4, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // evaporation_cooling: the Evaporation Tower (docs/datacenter.md): hot cooling fluid and water in, cooling fluid out
        multi("evaporation_cooling", 0, 0, 2, 1, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.COOLING).register();

        // ai_training: a blank model card in, the trained one out (the AI Trainer; docs/dynamic-recipes.md)
        multi("ai_training", 1, 1, 0, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // ai_matrix: one blueprint and one model card, both kept (the AI Matrix's slots); an improvement step per run
        multi("ai_matrix", 2, 0, 0, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // asteroid_fission: the molten-salt loop's second half (hot FLiBe and water in, steam and cooled FLiBe out)
        multi("heat_exchanger", 0, 0, 2, 2, bar(GTGuiTextures.PROGRESS_BAR_BOILER_HEAT), GTSoundEntries.BOILER).register();
        // cooling decladding: spent rods and water in, decladded dusts out
        multi("spent_fuel_pool", 1, 4, 1, 0, circle(GTGuiTextures.PROGRESS_BATH), GTSoundEntries.BATH).register();
        // dusts straight to clad rods in one passive step; four item inputs: the MOX rods take two dusts, a zirconium ingot
        // and a programmed circuit (MOX 1 to 3 share their inputs and differ in the dust counts, which GT's recipe lookup
        // does not tell apart, so the circuit selects the tier)
        multi("fuel_fabrication", 4, 1, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // atmospheric_simulation: seven item inputs (the NVM mainframe lean takes processor, rack, dies, both 7 nm
        // calibration chips and wire)
        multi("atmospheric_simulation", 7, 1, 2, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // bio_vat
        multi("bio_vat", 2, 0, 2, 1, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();

        // naquadah_extraction: nether star shards and hydrogen in, naquadah out (the Naquadah Extractor)
        multi("naquadah_extraction", 1, 1, 1, 0, bar(GTGuiTextures.PROGRESS_EXTRACT), GTSoundEntries.ARC).register();

        // boule_melting: melt charges, seed crystal, crucible + protective gas -> boule
        multi("boule_melting", 3, 1, 1, 0, bar(GTGuiTextures.PROGRESS_CRYSTALLIZATION), GTSoundEntries.FURNACE).register();

        // cryogenics
        multi("dense_cooling", 0, 0, 1, 1, bar(GTGuiTextures.PROGRESS_COMPRESS), GTSoundEntries.COOLING).register();
        multi("supercooling", 0, 0, 1, 1, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.COOLING).register();

        // dtpf: plasma and matter in, forged matter and fluids out (three of each)
        multi("plasma_forge", 3, 3, 3, 3, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ARC).register();

        // electric_implosion: the charged recipes (no explosive, no vapor), the Large machine's second mode
        type("charged_implosion", null, IO.IN, 2, 2, 0, 0, bar(GTGuiTextures.PROGRESS_COMPRESS), GTSoundEntries.ARC).register();
        // dust and a second item in, the plate (and a little residue) out, the vapor in
        type("electric_implosion_compressor", null, IO.IN, 2, 2, 1, 1, bar(GTGuiTextures.PROGRESS_COMPRESS),
                GTSoundEntries.ARC).register();

        // fab_machines: the semiconductor chemistry, modes of the normal GT machines (com.ashfall.core.fab.FabModes).
        // [id, items in, items out, fluids in, fluids out, bar, sound]
        fab("fab_synthesis", 3, 2, 4, 3, bar(GTGuiTextures.PROGRESS_ARROW_MULTIPLE), GTSoundEntries.CHEMICAL);
        fab("fab_blending", 3, 2, 4, 3, circle(GTGuiTextures.PROGRESS_MIXER), GTSoundEntries.MIXER);
        fab("fab_wet_processing", 3, 2, 4, 3, circle(GTGuiTextures.PROGRESS_BATH), GTSoundEntries.BATH);
        fab("fab_distillation", 1, 1, 2, 6, bar(GTGuiTextures.PROGRESS_ARROW_MULTIPLE), GTSoundEntries.CHEMICAL);
        fab("fab_cryogenic_rectification", 1, 1, 2, 6, bar(GTGuiTextures.PROGRESS_ARROW_MULTIPLE),
                GTSoundEntries.COOLING);
        fab("fab_fractionation", 2, 1, 3, 2, bar(GTGuiTextures.PROGRESS_ARROW_MULTIPLE), GTSoundEntries.BOILER);
        fab("fab_purification", 2, 1, 3, 2, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL);
        fab("fab_electrolysis", 2, 2, 3, 4, bar(GTGuiTextures.PROGRESS_EXTRACT), GTSoundEntries.ELECTROLYZER);
        fab("fab_electrofluorination", 2, 2, 3, 4, bar(GTGuiTextures.PROGRESS_EXTRACT), GTSoundEntries.ELECTROLYZER);
        fab("fab_calcination", 3, 2, 2, 2, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.FURNACE);
        fab("fab_cvd", 3, 2, 2, 2, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.FURNACE);
        fab("fab_crystal_growth", 3, 2, 2, 2, bar(GTGuiTextures.PROGRESS_CRYSTALLIZATION), GTSoundEntries.FURNACE);

        // litho_process: a blank wafer in, the coated wafer out; the track's chemicals in, the spent solvent out
        multi("wafer_coating", 2, 1, 5, 2, circle(GTGuiTextures.PROGRESS_MIXER), GTSoundEntries.BATH).register();

        // me_resonance_fabricator: 9 items in, 1 out, 3 fluids in; the research slot takes a data orb
        multi("me_assembler", 9, 1, 3, 0, bar(GTGuiTextures.PROGRESS_ASSEMBLER), GTSoundEntries.ASSEMBLER)
                .setHasResearchSlot(true).onRecipeBuild(ResearchManager::createDefaultResearchRecipe).register();

        // micro_universe_orb (base-pack file, kept in the repo)
        type("micro_universe_reactor", "gregstar", IO.OUT, 12, 0, 6, 0, bar(GTGuiTextures.PROGRESS_ARROW),
                GTSoundEntries.ARC,
                ui -> ui.setItemSlotsOverlay(IO.IN, 0, 11, GTGuiTextures.SOLIDIFIER_OVERLAY)).register();
        type("micro_universe_collector", "gregstar", IO.IN, 12, 12, 6, 6, bar(GTGuiTextures.PROGRESS_ARROW),
                GTSoundEntries.ARC,
                ui -> ui.setItemSlotsOverlay(IO.IN, 0, 11, GTGuiTextures.SOLIDIFIER_OVERLAY)).register();

        // miner (was ATM9's startup script; the Void Miner MK1 is registered with the other miners, VoidMining)
        type("void_miner", null, IO.IN, 2, 4, 2, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.SCIENCE,
                ui -> ui.setItemSlotsOverlay(IO.IN, 0, 1, GTGuiTextures.SOLIDIFIER_OVERLAY)).register();

        // particle_accelerator: one fluid input each, the coolant (neutron irradiation gives the empty cell back)
        multi("neutron_irradiation", 2, 2, 1, 0, bar(GTGuiTextures.PROGRESS_BAR_MASS_FAB), PARTICLE_ACCELERATOR).register();
        multi("ion_collision", 2, 1, 1, 0, bar(GTGuiTextures.PROGRESS_FUSION), PARTICLE_ACCELERATOR).register();
        multi("quark_synthesis", 2, 2, 1, 0, bar(GTGuiTextures.PROGRESS_BAR_REPLICATOR), PARTICLE_ACCELERATOR).register();

        // photolithography: +3 fluids on every mode (the transistors' polyethylene, silicon and electrum). The orbital
        // station's modes sound like it, the rest play the Circuit Assembler's.
        // GT's chip wafers + the chanced broken wafer out (2 items out); a lens overlay on the last item slot
        litho("lithography_350nm", 2, 6, GTSoundEntries.ASSEMBLER);
        litho("lithography_200nm", 2, 8, GTSoundEntries.ASSEMBLER);
        litho("lithography_100nm", 2, 8, GTSoundEntries.ASSEMBLER);
        litho("lithography_80nm", 3, 8, GTSoundEntries.ASSEMBLER);
        litho("lithography_65nm", 3, 9, GTSoundEntries.ASSEMBLER);
        litho("lithography_50nm", 2, 10, ORBITAL_STATION);
        litho("lithography_20nm", 3, 10, ORBITAL_STATION);
        litho("lithography_7nm", 3, 11, ORBITAL_STATION);
        // chromodynium wafer, reticle, dry resist cartridge (the 1 nm transistors: polyethylene, silicon, electrum)
        multi("orbital_lithography", 3, 2, 3, 0, bar(GTGuiTextures.PROGRESS_ARROW), ORBITAL_STATION).register();
        // plasma atomic soldering (UHV+ circuits), runs in the Hyper-Intensity Laser Engraver
        multi("plasma_soldering", 9, 1, 2, 0, bar(GTGuiTextures.PROGRESS_ARROW), ORBITAL_STATION).register();

        // planetary_satellite: the rays: a reflector in the dish, liquid neutronium out
        multi("neutron_collection", 1, 0, 0, 1, bar(GTGuiTextures.PROGRESS_BAR_MASS_FAB), GTSoundEntries.ARC).register();

        // plasma_transformer
        multi("plasma_transform", 2, 2, 2, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.COOLING).register();

        // precision_fabricator: seed, dopant and the crucible in; the polysilicon, a dopant and a gas in
        multi("high_temperature_precision_fabricator", 6, 1, 3, 0, bar(GTGuiTextures.PROGRESS_CRYSTALLIZATION),
                GTSoundEntries.FURNACE).register();

        // sanguinite_hearth: dusts + circuit 8 in, coolant + optional helium in, 1000 mB molten out
        multi("sanguinite_hearth", 9, 0, 2, 1, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.FURNACE).register();

        // space_elevator
        multi("space_mining", 4, 1, 2, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ARC).register();
        multi("space_pumping", 2, 0, 2, 1, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ARC).register();
        // the modules run no recipes: the elevator flies the missions (SpaceModuleMachine)
        multi("space_module", 1, 1, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ARC).register();

        // staged_assembly: the merged recipe (all stages) has to fit
        multi("staged_assembly", 9, 2, 4, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.ASSEMBLER).register();

        // void_mining: MK2 and MK3 run each mode as its own copy of the type
        multi("void_mining_overworld", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_nether", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_end", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_asteroids", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_moon", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_overworld_mk2", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_nether_mk2", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_end_mk2", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_asteroids_mk2", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_moon_mk2", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_overworld_mk3", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_nether_mk3", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_end_mk3", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_asteroids_mk3", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();
        multi("void_mining_moon_mk3", 1, 4, 1, 0, bar(GTGuiTextures.PROGRESS_ARROW), GTSoundEntries.CHEMICAL).register();

        // water_filtration: filter (not consumed) + circuit in, up to 4 debris out, dirty water + culture in,
        // water + reclaim out
        multi("water_filtration", 2, 4, 2, 2, circle(GTGuiTextures.PROGRESS_BATH), GTSoundEntries.BATH).register();
    }

    private static void litho(String name, int itemsIn, int fluidsIn, Holder<SoundEntry> sound) {
        type(name, GTRecipeTypes.MULTIBLOCK, IO.IN, itemsIn, 2, fluidsIn, 0, bar(GTGuiTextures.PROGRESS_ARROW), sound,
                ui -> ui.setItemSlotOverlay(IO.IN, itemsIn - 1, GTGuiTextures.LENS_OVERLAY)).register();
    }

    private static void fab(String id, int itemsIn, int itemsOut, int fluidsIn, int fluidsOut, Bar bar,
                            Holder<SoundEntry> sound) {
        type(id, "ashfall_fab", IO.IN, itemsIn, itemsOut, fluidsIn, fluidsOut, bar, sound).register();
    }
}
