package com.ashfall.core.recipes;

/**
 * GregTech recipes that Ashfall replaces with a recipe of its own that takes the same ingredients.
 * <p>
 * GT's recipe lookup tells recipes of one type apart by their ingredient ids alone (not by counts or NBT), so when two of
 * them have the same ingredients the later one is silently left out of the machines' lookup ("failed to add recipe from
 * staging into lookup DB" in a dev log). Which one came later followed the order of the recipe map, so some Ashfall recipes
 * (the potato and beetroot mashes, the sticky-resin extraction, the vacuum distillation, ...) did not work while others
 * replaced GT's, by chance. Ashfall's recipe is meant to win in every case (Janne, 2026-12-09), so GT's is removed here, and
 * the result no longer depends on the order.
 * <p>
 * To find the next one: boot the dev run ({@code ./gradlew runGameTestServer -PashfallInstance=<pack instance>}) and look for
 * {@code failed to add recipe from staging} in {@code run/logs/latest.log}.
 */
final class GtOverrides {

    private GtOverrides() {}

    static void register() {
        Removals.filter().id(
                // bioethanol: Ashfall's mashes make fermented biomass from 4 of the crop
                "gtceu:brewery/biomass_from_beetroot",
                "gtceu:brewery/biomass_from_carrot",
                "gtceu:brewery/biomass_from_potato",
                "gtceu:brewery/biomass_from_sugar_cane",
                "gtceu:brewery/biomass_from_sweet_berries",
                // biodiesel as generator fuel
                "gtceu:combustion_generator/biodiesel",
                // seed oil, sticky resin and raw rubber (docs/green-chemistry.md)
                "gtceu:extractor/seed_oil_from_beetroot",
                "gtceu:extractor/seed_oil_from_melon",
                "gtceu:extractor/seed_oil_from_pumpkin",
                "gtceu:extractor/seed_oil_from_wheat_seeds",
                "gtceu:extractor/raw_rubber_from_resin",
                "gtceu:extractor/raw_rubber_from_slime",
                "gtceu:centrifuge/sticky_resin_separation",
                // ceramic boards: the plates come from Ashfall's compressor recipes
                "gtceu:compressor/compress_plate_dust_alumina",
                "gtceu:compressor/compress_plate_dust_beryllia",
                "gtceu:compressor/compress_plate_dust_silicon_carbide",
                // PGM chain: Ashfall's electrowinning of the sulfate solutions
                "gtceu:electrolyzer/decomposition_electrolyzing_sulfuric_copper_solution",
                "gtceu:electrolyzer/decomposition_electrolyzing_sulfuric_nickel_solution",
                // silica sand
                "gtceu:macerator/quartz_sand_from_sand",
                // wood tar topping and heavy oil vacuum distillation: Ashfall's towers, and the distillery recipes GT makes
                // from the outputs of a tower recipe
                "gtceu:distillation_tower/distill_wood_tar",
                "gtceu:distillation_tower/distill_heavy_oil").remove();
        Removals.filter().idRegex("gtceu:distillery/distill_wood_tar_to_.*").remove();
        Removals.filter().idRegex("gtceu:distillery/distill_heavy_oil_to_.*").remove();
    }
}
