package com.af9.core.registry;

import com.af9.core.AF9Core;
import com.af9.core.staged.StagedCovers;

import com.gregtechceu.gtceu.api.item.ComponentItem;
import com.gregtechceu.gtceu.common.item.CoverPlaceBehavior;

import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * AF9's plain items: the ones that are a name, a texture and a tooltip, and get their meaning from the recipes and from
 * the machines that read them (wafers, chips, reticles, boule charges, fuel rods, the Mining Drones). They were KubeJS
 * items ({@code kubejs:<id>}) until AF9 Core took the pack's registrations over; a world from before is remapped
 * ({@link AF9Remaps}).
 * <p>
 * To add one: a line here, its name ({@code item.af9.<id>}) and tooltip lines ({@code item.af9.<id>.tooltip.<n>}) in
 * the lang file, a model ({@code assets/af9/models/item/<id>.json}) and its texture; then the dev run, which
 * writes the linters' list of what is registered ({@code tools/lint/README.md}). The recipes are KubeJS's
 * ({@code kubejs/server_scripts}).
 */
public final class AF9Items {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AF9Core.MOD_ID);

    /**
     * The nine wafer substrates, one lithography mode each ({@link com.af9.core.litho.LithoMode}; the server side of
     * the table is AF9_WAFERS in {@code server_scripts/mods/gtceu/photolithography.js}: keep the three in sync):
     * silicon 350 nm, phosphorus 200, naquadah 100, trinium 80, naquadria 65, neutronium 50, intridium doped neutronium 20,
     * strange matter 7, chromodynium 1 nm (the Orbital Lithography Station). Trinium comes before naquadria because GT
     * smelts trinium at LuV and naquadria only at ZPM.
     */
    private static final String[] SUBSTRATES = { "silicon", "phosphorus", "naquadah", "trinium", "naquadria",
            "neutronium", "transmuted_neutronium", "strange_matter", "chromodynium" };
    /** The substrates GT has no blank wafer of: AF9 adds it. */
    private static final String[] NEW_WAFERS = { "trinium", "naquadria", "transmuted_neutronium", "strange_matter",
            "chromodynium" };
    /** GT's chips: the dies the cutter makes of the printed wafers. Each has a contaminated chip. */
    private static final String[] GT_CHIPS = { "ilc_chip", "ram_chip", "cpu_chip", "ulpic_chip", "lpic_chip",
            "simple_soc", "nand_memory_chip", "nor_memory_chip", "mpic_chip", "soc", "advanced_soc",
            "highly_advanced_soc", "nano_cpu_chip", "qbit_cpu_chip", "hpic_chip", "uhpic_chip" };
    /**
     * AF9's own chips, next to GT's (docs/semiconductor-factory.md): each has a chip wafer, a chip and a contaminated
     * chip. RF Transceiver, APU and MCU are silicon chips (350 nm), the ASIC phosphorus (200 nm), eDRAM, MRAM and
     * FeRAM trinium (80 nm), the VPU naquadria (65 nm), the TPU intridium doped neutronium; then the families the finer
     * substrates open up: SAW Filter (naquadah), Photonic IC (trinium), Spin Logic (naquadria), TMD Logic (neutronium),
     * Memristor (intridium doped neutronium), Quantum-Dot IC (strange matter), QRAM and QLOS (strange matter).
     */
    private static final String[] CHIPS = { "rf_transceiver", "apu", "mcu", "asic", "edram", "mram", "feram", "vpu",
            "tpu", "saw_filter", "photonic_ic", "spin_logic", "tmd_logic", "memristor", "quantum_dot_ic", "qram",
            "qlos" };
    /**
     * The printed chips and the index of each one's own substrate ({@link #SUBSTRATES}): it says the class of the
     * chip's own reticle. Keep it in sync with maskClass() in AF9_WAFERS (server script).
     */
    private static final Object[][] RETICLES = {
            { "ilc", 0 }, { "ram", 0 }, { "cpu", 0 }, { "ulpic", 0 }, { "lpic", 0 }, { "simple_soc", 0 },
            { "rf_transceiver", 0 }, { "apu", 0 }, { "mcu", 0 }, { "nand", 1 }, { "nor", 1 }, { "mpic", 1 },
            { "soc", 1 }, { "asic", 1 }, { "advanced_soc", 2 }, { "saw_filter", 2 }, { "edram", 3 }, { "mram", 3 },
            { "feram", 3 }, { "photonic_ic", 3 }, { "vpu", 4 }, { "spin_logic", 4 }, { "highly_advanced_soc", 5 },
            { "tmd_logic", 5 }, { "tpu", 6 }, { "memristor", 6 }, { "quantum_dot_ic", 7 }, { "qram", 7 },
            { "qlos", 7 } };
    /**
     * The mask classes, by the light they fit: chrome-on-quartz (350 and 200 nm), MoSi phase-shift (100, 80 and
     * 65 nm), reflective EUV (50 nm and finer). The class of a chip's own reticle has no suffix in the item's id.
     */
    private static final String[] MASK_SUFFIXES = { "", "_psm", "_euv" };
    /** The Mining Drones of the Space Elevator ({@link com.af9.core.elevator.SpaceElevatorMachine}). */
    public static final int DRONES = 4;
    /** The id of a drone: this and its tier ({@code af9:space_mining_drone_mk2}). */
    public static final String DRONE = "space_mining_drone_mk";

    static {
        // ---- Asteroid fission: the fuel of the Extreme Reactors reactor ----
        item("nether_star_shard", 64, 1);
        item("fx_fuel_pellet", 64, 2);
        item("fx_fuel_rod", 64, 2);
        item("fx_spent_fuel_rod", 64, 2);
        // MOX: plutonium and uranium mixed oxide, hotter and longer-lived; closes the plutonium loop
        item("fx_mox_pellet", 64, 2);
        item("fx_mox_rod", 64, 2);
        item("fx_spent_mox_rod", 64, 2);
        // MOX tiers 2-4: more plutonium per pellet, hotter cycles (T3/T4 run in the Mk2)
        item("fx_mox_2_pellet", 64, 2);
        item("fx_mox_2_rod", 64, 2);
        item("fx_spent_mox_2_rod", 64, 2);
        item("fx_mox_3_pellet", 64, 2);
        item("fx_mox_3_rod", 64, 2);
        item("fx_spent_mox_3_rod", 64, 2);
        item("fx_mox_4_pellet", 64, 2);
        item("fx_mox_4_rod", 64, 2);
        item("fx_spent_mox_4_rod", 64, 2);
        // Thorium: oxide pellets with a U-235 driver, long life at half the steam rate
        item("fx_thorium_pellet", 64, 2);
        item("fx_thorium_rod", 64, 2);
        item("fx_spent_thorium_rod", 64, 2);
        // NuclearCraft-style enriched fuels: HEU-235 (hot uranium), LEP-241 (fast plutonium)
        // and HEP-239 (the fastest fuel). They ride the shared uranium/MOX reprocessing streams.
        item("fx_heu_pellet", 64, 2);
        item("fx_heu_rod", 64, 2);
        item("fx_spent_heu_rod", 64, 2);
        item("fx_lep_pellet", 64, 2);
        item("fx_lep_rod", 64, 2);
        item("fx_spent_lep_rod", 64, 2);
        item("fx_hep_pellet", 64, 2);
        item("fx_hep_rod", 64, 2);
        item("fx_spent_hep_rod", 64, 2);
        // Breeder blanket: depleted uranium assemblies that breed Pu-239 around a running core
        item("fx_blanket_assembly", 64, 2);
        item("fx_spent_blanket", 64, 2);

        // ---- The nuclear rework (docs/nuclear-rework.md): the actinide burner rods of the molten-salt cycles ----
        for (String burner : new String[] { "np", "am", "cm", "cf" }) {
            item("fx_" + burner + "_pellet", 64, 2);
            item("fx_" + burner + "_rod", 64, 2);
            item("fx_spent_" + burner + "_rod", 64, 2);
        }
        // the graphite moderator, baked from a green body to a purified billet
        item("graphite_green_body", 64, 1);
        item("graphite_baked_body", 64, 1);
        item("graphite_billet", 64, 1);
        item("graphite_moderator", 64, 2);

        // ---- Boules: pulled in the High Temperature Precision Fabricator from a seed crystal and a crucible ----
        item("silicon_seed_crystal", 64, 1);
        // the research item of the Dimensionally Transcendent Casing (Assembly Line, kubejs/.../dtpf.js)
        item("dimensional_seed", 64, 1);
        // the boules of silicon, phosphorus, naquadah and neutronium are GT's
        for (String boule : new String[] { "trinium", "naquadria", "strange_matter", "chromodynium" }) {
            item(boule + "_boule", 64, 0);
        }
        item("fused_quartz_crucible", 64, 1);
        item("tritanium_crucible", 64, 1);

        // ---- AF9's chips ----
        for (String chip : CHIPS) {
            item(chip + "_wafer", 64, 1);
            item(chip + "_chip", 64, 1);
            // handled without gloves outside a clean room (WaferContamination)
            item("contaminated_" + chip + "_chip", 64, 1);
        }
        // the mask blanks of the finer chips: an attenuated phase-shift blank and a reflective EUV blank
        item("phase_shift_mask_blank", 64, 2);
        item("euv_mask_blank", 64, 1);
        // eDRAM next to the processor on one package: the cache chiplet
        item("edram_cpu_package", 64, 1);
        item("edram_soc_package", 64, 1);
        // Linear circuit ladder (§circuits_af9.js): silicon interposer packages that move the value
        // from loose passives into lithographed dies. ASIC package bridges HV-EV, photonic package XPS.
        item("asic_package", 64, 1);
        item("photonic_package", 64, 1);
        // Post-UHV circuits: XPS (photonic + spintronic) and NVM (memristive + quantum-dot).
        // Each tier has a processor and its mainframe so the ladder stays linear past UHV.
        item("xps_processor", 64, 1);
        item("xps_processor_mainframe", 64, 1);
        item("nvm_processor", 64, 1);
        item("nvm_processor_mainframe", 64, 1);
        // Pico circuits: GTNH's Pico components, made in the Advanced Circuit Manufacturer; parts of the XPS and NVM
        // processors (circuits_af9.js)
        item("pico_board", 64, 1);
        item("cleansed_pico_board", 64, 1);
        item("pico_cpu", 64, 1);
        item("organized_pico_circuit", 64, 1);
        item("processed_pico_circuit_casing", 64, 1);
        item("pico_circuit_rack", 64, 1);
        // XPS board: placeholder alloy from sand + dirt, laid up in the HILE with sanguinite traces
        item("xps_board", 64, 1);
        // Ceramic Circuit Board substrates (ceramic_boards.js): a ceramic plate fired onto a metal foil, one per voltage
        // tier from MV; each is cut into boards in the chemical bath (docs/ceramic-boards.md).
        item("silicon_carbide_substrate", 64, 1);
        item("alumina_substrate", 64, 1);
        item("beryllia_substrate", 64, 1);
        // AI Acceleration Card: TPU + memristor on a wetware board, traced in fine sanguinite wire
        // (circuits_af9.js, UHV); the compute card of the new DTPF (docs/dtpf.md).
        item("ai_acceleration_card", 64, 1);
        // Interconnects: gold/electrum Leiterbahnen, one strip or a pallet of them. Made in the Advanced
        // Circuit Manufacturer; the traces of everything from Pico to NVM (circuits later).
        item("interconnect", 64, 1);
        item("interconnect_pallet", 64, 1);
        // Optical NVM parts: compatible RAM and CPU, nano particles, fiber interconnects and thin
        // optical fiber glass cables (not GT's fat fibers). Items only for now; the Chromodynium
        // circuits at NVM take them later.
        item("optical_ram", 64, 1);
        item("optical_cpu", 64, 1);
        item("nano_particles", 64, 1);
        item("fiber_interconnects", 64, 1);
        item("optical_fiber_cable", 64, 1);
        // The Orbital Array's Mk2 upgrade: locked into the controller's upgrade menu, never used up (orbital_upgrade.js)
        item("optical_quantum_gravitational_field_generator", 1, 3);

        // ---- Tier 2 rocket: the parts of its own, and the insulation chain (recipes: rocket_hull.js; the insulation's
        // own recipes are still to come) ----
        item("rocket_cone_tier_2", 64, 1);
        item("rocket_fin_tier_2", 64, 1);
        item("alumina_silicate_rocket_insulation", 64, 1);
        item("alumina_silicate_insulation_foil", 64, 1);
        // wool spun to a fine wire
        item("insulation_wool", 64, 1);

        // ---- Particle Accelerator ----
        item("beryllium_spallation_target", 64, 1);
        item("magnetic_trap", 64, 1);
        item("qgp_trap", 64, 1);

        // ---- Photolithography ----
        item("photomask_blank", 64, 0);
        // adsorbent of the XCDA dryer; a saturated one is baked dry in a furnace
        item("molecular_sieve", 64, 1);
        item("saturated_molecular_sieve", 64, 1);
        // EUV optics: nothing refracts 13.5 nm light, every optic is a Mo/Si multilayer mirror on ULE glass
        item("ule_glass_substrate", 64, 1);
        item("mo_si_mirror", 64, 2);
        // without gravity there is no spin coating: the orbital station deposits its resist from the vapour
        item("dry_resist_cartridge", 64, 1);

        // ---- The reticles (photomasks): a chip's own class, and one of every finer class ----
        for (Object[] reticle : RETICLES) {
            int substrate = (Integer) reticle[1];
            int own = substrate <= 1 ? 0 : substrate <= 4 ? 1 : 2;
            for (int mask = own; mask < MASK_SUFFIXES.length; mask++) {
                item(reticle[0] + (mask == own ? "" : MASK_SUFFIXES[mask]) + "_reticle", 1, 2);
            }
        }

        // ---- Create: the circuit under assembly (server_scripts/mods/gtceu/early_circuits.js) ----
        item("incomplete_circuit", 1, 0);

        // ---- Space Elevator ----
        for (int tier = 1; tier <= DRONES; tier++) item(DRONE + tier, 1, 3);

        // ---- Planetary Satellite: the dish's six Neutron Ray Reflectors (server_scripts/mods/gtceu/
        // planetary_satellite.js). The not-consumed input of the neutron_collection recipes: each wears one
        // point a completed cycle (AF9Modifiers.satelliteWear) and breaks at the end, so they are the only
        // durable items AF9 registers. The craft ladder climbs from GT's own Iridium Neutron Reflector.
        reflector("iridium_ray_reflector", 1_000);
        reflector("osmiridium_ray_reflector", 5_000);
        reflector("unobtainium_vibranium_ray_reflector", 10_000);
        reflector("tritanium_ray_reflector", 20_000);
        reflector("ceranium_ray_reflector", 40_000);
        reflector("neutronium_ray_reflector", 80_000);

        // ---- Powah: the shaping molds of the Energizing Orb Mk2 (server_scripts/mods/powah/orb_recipes.js) ----
        // GT's extruder molds cover the rod, bolt, gear, small gear and rotor; the screw mold is AF9's (GT has none).
        item("screw_extruder_mold", 64, 2);

        // ---- Create: the mold of the glass tube (the spout fills it, the press empties it into a tube and the mold) ----
        item("glass_tube_mold", 64, 2);
        item("glass_tube_mold_filled", 64, 1);

        // ---- Motor parts: the housings, rotors and stators every tier's electric motor is built from, and the two
        // industrial housings out of reinforced titanium niobium alloy (server_scripts/mods/gtceu/motors.js). The
        // LuV and up motors keep GT's own assembly-line recipes for now, so their parts wait for the rewiring.
        item("industrial_component_housing", 64, 0);
        item("industrial_electric_motor_housing", 64, 0);
        for (String tier : new String[] { "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv", "uhv" }) {
            item(tier + "_motor_housing", 64, 0);
            item(tier + "_rotor", 64, 0);
            item(tier + "_stator", 64, 0);
        }

        // ---- Staged Assembly: the step detector cover (a ComponentItem, so it can place the cover) ----
        ITEMS.register("staged_step_detector", () -> {
            ComponentItem item = ComponentItem.create(new Item.Properties().stacksTo(64));
            item.attachComponents(new CoverPlaceBehavior(StagedCovers.STAGED_STEP_DETECTOR));
            return item;
        });

        // ---- Wafers ----
        for (String wafer : NEW_WAFERS) item(wafer + "_wafer", 64, 0);
        // coated wafers: a blank primed and coated with its node's resist (the Coater Track); the lithography machines
        // print these. The 1 nm station deposits its resist dry, so chromodynium has none
        for (String substrate : SUBSTRATES) {
            if (!substrate.equals("chromodynium")) item("coated_" + substrate + "_wafer", 64, 1);
        }
        // failed prints and handled wafers, one of each per substrate
        for (String substrate : SUBSTRATES) {
            item("broken_" + substrate + "_wafer", 64, 1);
            item("contaminated_" + substrate + "_wafer", 64, 1);
        }
        // GT's chips handled without gloves outside a clean room
        for (String chip : GT_CHIPS) item("contaminated_" + chip, 64, 1);
    }

    // Blueprints (docs/dynamic-recipes.md): the blank one crafting makes, and one item per recipe family; the NBT of the
    // resolved ones is com.af9.core.dynamic.BlueprintData. GT's recipe lookup ignores NBT, so the family is the item.
    static {
        ITEMS.register("blueprint_blank", () -> new com.af9.core.dynamic.BlueprintItem(new Item.Properties(), null));
        for (String kind : com.af9.core.dynamic.BlueprintData.KINDS) {
            ITEMS.register("blueprint_" + kind,
                    () -> new com.af9.core.dynamic.BlueprintItem(new Item.Properties().stacksTo(1), kind));
        }
    }

    // AI model cards (docs/dynamic-recipes.md section 2.5): the blank card is what the AI Trainer consumes, the trained one
    // carries the model in NBT (com.af9.core.dynamic.ModelData)
    static {
        ITEMS.register("ai_model_card_blank", () -> new TooltipItem(new Item.Properties(), 1));
        ITEMS.register("ai_model_card", () -> new com.af9.core.dynamic.ModelCardItem(new Item.Properties().stacksTo(1)));
    }

    // AI-designed circuits (docs/dynamic-recipes.md section 9): the tier is the item, the design is NBT (com.af9.core.dynamic.ChipData)
    static {
        ITEMS.register("ai_circuit_uhv", () -> new com.af9.core.dynamic.ChipItem(new Item.Properties()));
    }

    // Data center: the four modules a server rack takes (RackModuleItem; the rack slides them in)
    static {
        for (com.af9.core.datacenter.RackModuleType type : com.af9.core.datacenter.RackModuleType.values()) {
            ITEMS.register(type.id, () -> new com.af9.core.datacenter.RackModuleItem(type, new Item.Properties().stacksTo(16)));
        }
    }

    private AF9Items() {}

    private static void item(String id, int stackSize, int tooltipLines) {
        ITEMS.register(id, () -> new TooltipItem(new Item.Properties().stacksTo(stackSize), tooltipLines));
    }

    /** One of the Planetary Satellite's reflectors: unstackable, and worn through after {@code cycles} runs. */
    private static void reflector(String id, int cycles) {
        ITEMS.register(id, () -> new TooltipItem(new Item.Properties().stacksTo(1).durability(cycles), 1));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
