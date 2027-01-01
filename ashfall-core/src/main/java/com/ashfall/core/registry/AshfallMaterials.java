package com.ashfall.core.registry;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.MaterialBuilder;
import com.gregtechceu.gtceu.api.data.chemical.material.event.PostMaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlag;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialIconSet;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.BlastProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.BlastProperty.GasTier;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.DustProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.FluidProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.IngotProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.OreProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.RotorProperty;
import com.gregtechceu.gtceu.api.fluids.FluidBuilder;
import com.gregtechceu.gtceu.api.fluids.attribute.FluidAttributes;
import com.gregtechceu.gtceu.api.fluids.MaterialFluidState;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.registry.registrate.entry.MaterialRegistryEntry;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.core.Holder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Ashfall's materials. GregTech makes their items, blocks and fluids (dust, ingot, bucket ...) and, where a material has
 * components or a blast temperature, the recipes that follow from them. They go into GregTech's own material registry,
 * so their ids are {@code gtceu:<name>} ({@code gtceu:kovar_ingot}, the fluid {@code gtceu:endion}), as they were when
 * KubeJS registered them: recipes, tanks and worlds name them that way.
 * <p>
 * Most of them are a form, a colour and a formula and nothing else ({@link #dust}, {@link #liquid}, {@link #gas}): a
 * material without components gets no electrolyzer or centrifuge recipe from GT, so no chain can be skipped. The
 * recipes are KubeJS's ({@code kubejs/server_scripts/mods/gtceu}); the names are {@code material.gtceu.<name>} in
 * {@code kubejs/assets/gtceu/lang}.
 * <p>
 * To add one: a line in the method of its topic (or a new method, called from {@link #register}), its name in the lang
 * file, then the dev run, which writes the linters' list of what is registered ({@code tools/lint/README.md}).
 */
public final class AshfallMaterials {

    /**
     * The two quark materials' own animated looks: Strange Matter a dark violet void with twinkling glints,
     * Chromodynium a pearl metal with a sheen sweeping through its colour charge. Models and textures:
     * {@code assets/gtceu/{models,textures}/item/material_sets/<set>}, Chromodynium's block and frame in
     * {@code textures/block}; the shapes the sets lack come from GT's shiny set.
     */
    private static final Holder<MaterialIconSet> STRANGE_MATTER = AshfallRegistrate.GT.materialIconSet("strange_matter", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> CHROMODYNIUM = AshfallRegistrate.GT.materialIconSet("chromodynium", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> IDONTKNOWIUM = AshfallRegistrate.GT.materialIconSet("idontknowium", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> ANTI_MATTER = AshfallRegistrate.GT.materialIconSet("anti_matter", MaterialIconSet.SHINY);
    /**
     * High-grade solder's own satin look (tools/textures/solder.py): cool silver with a diagonal shine, faint
     * brushed streaks and a whisper of bismuth iridescence, instead of the plain-white METALLIC tint. Shapes
     * the set lacks fall back to its parent, SHINY.
     */
    private static final Holder<MaterialIconSet> SOLDER = AshfallRegistrate.GT.materialIconSet("solder", MaterialIconSet.SHINY);
    /**
     * The superalloys' own looks (tools/textures/superalloys.py): one icon set each, every part (dust, ingot, plate,
     * dense plate, fine wire, screw, rotor ...) painted in the alloy's own palette and grain. Shapes a set lacks fall
     * back to SHINY.
     */
    private static final Holder<MaterialIconSet> SANGUINITE = AshfallRegistrate.GT.materialIconSet("sanguinite", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> KOVAR = AshfallRegistrate.GT.materialIconSet("kovar", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> INCONEL_625 = AshfallRegistrate.GT.materialIconSet("inconel_625", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> INCONEL_718 = AshfallRegistrate.GT.materialIconSet("inconel_718", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> INCONEL_738 = AshfallRegistrate.GT.materialIconSet("inconel_738", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> HAVAR = AshfallRegistrate.GT.materialIconSet("havar", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> HASTELLOY = AshfallRegistrate.GT.materialIconSet("hastelloy", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> STELLITE_1 = AshfallRegistrate.GT.materialIconSet("stellite_1", MaterialIconSet.SHINY);
    private static final Holder<MaterialIconSet> STELLITE_12 = AshfallRegistrate.GT.materialIconSet("stellite_12", MaterialIconSet.SHINY);

    private static final List<MaterialRegistryEntry> ALL = new ArrayList<>();

    /** Tranquillite, assigned in moonSilicon() and alloyed in electronicsMetallurgy(). */
    private static MaterialRegistryEntry tranquillite;

    /** The wire of the Endion coils. */
    private static MaterialRegistryEntry endionite;

    private AshfallMaterials() {}

    public static MaterialRegistryEntry endionite() {
        return endionite;
    }

    /** Every material registered here, in the order of registration. */
    public static List<MaterialRegistryEntry> all() {
        return Collections.unmodifiableList(ALL);
    }

    /**
     * GregTech's post material phase (mod bus): materials changed in place (they were the scripts' material_colors.js).
     * Soldering alloy: lead grey-violet like TerraFirmaGreg's, instead of GT's near-white (it is mostly lead and tin);
     * dust, ingot, nugget and the molten fluid all follow the material colour. The Dimensionally Transcendent casings'
     * Assembly Line recipes (recipes/gen/GenDtpf) need forms GT gives these materials only some of, so the missing ones
     * are added here, before the items register.
     */
    public static void modify(PostMaterialEvent event) {
        GTMaterials.SolderingAlloy.value().setMaterialARGB(0x8C648C);
        addMissingFlags(lookup("zeron_100"), MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD,
                MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_RING);
        addMissingFlags(lookup("ruthenium_trinium_americium_neutronate"), MaterialFlags.GENERATE_PLATE,
                MaterialFlags.GENERATE_DENSE);
        addMissingFlags(lookup("yttrium_barium_cuprate"), MaterialFlags.GENERATE_FINE_WIRE);
        // elements GT has no items of: they get the dust (ingot, EBF melt) Ashfall's chemistry makes or takes
        for (MaterialRegistryEntry element : new MaterialRegistryEntry[] { GTMaterials.Neptunium,
                GTMaterials.Protactinium, GTMaterials.Germanium, GTMaterials.Selenium, GTMaterials.Tellurium }) {
            ensureDust(element.value());
        }
        ensureMetal("zirconium", 2128, GasTier.MID, GTValues.VA[GTValues.HV], 800);
        ensureMetal("rhenium", 3459, GasTier.MID, GTValues.VA[GTValues.EV], 1200);
        ensureMetal("hafnium", 2506, GasTier.MID, GTValues.VA[GTValues.EV], 900);
        // the elements GT names without items: dust, ingot and an EBF melt, so the metals have a form to end in
        ensureMetal("praseodymium", 1208, GasTier.LOW, GTValues.VA[GTValues.HV], 600);
        ensureMetal("gadolinium", 1585, GasTier.MID, GTValues.VA[GTValues.EV], 700);
        ensureMetal("terbium", 1629, GasTier.MID, GTValues.VA[GTValues.EV], 700);
        // parts GT does not make of its own materials, for the circuits' bonding wires and the motors
        addMissingFlags(GTMaterials.Redstone.value(), MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL);
        ensureFlags(MaterialFlags.GENERATE_FINE_WIRE, GTMaterials.NaquadahAlloy,
                GTMaterials.MercuryBariumCalciumCuprate, GTMaterials.StainlessSteel, GTMaterials.Titanium,
                GTMaterials.HSSS, GTMaterials.Neutronium);
        ensureFlags(MaterialFlags.GENERATE_RING, GTMaterials.Steel, GTMaterials.StainlessSteel, GTMaterials.Titanium,
                GTMaterials.TungstenSteel, GTMaterials.Neutronium);
        // GT's Hastelloy C-276: its blast property, recipes and red stay; it gets the parts, a rotor and its own look
        Material hastelloy = GTMaterials.HastelloyC276.value();
        hastelloy.getMaterialInfo().setIconSet(HASTELLOY);
        addMissingFlags(hastelloy, MaterialFlags.GENERATE_DENSE, MaterialFlags.GENERATE_ROD,
                MaterialFlags.GENERATE_RING, MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_FOIL,
                MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_ROTOR);
        hastelloy.setProperty(PropertyKey.ROTOR, new RotorProperty(190, 175, 4.5f, 5000));
        fusionPlasmas();
        actinideDusts();
        rutileFromIlmeniteOnly();
    }

    private static void addMissingFlags(Material material, MaterialFlag... flags) {
        for (MaterialFlag flag : flags) {
            if (!material.hasFlag(flag)) material.addFlags(flag);
        }
    }

    /**
     * GregTech's material phase (mod bus): its own materials exist and the registries are still open. The order is
     * the one the materials had as scripts; GT's creative tabs and recipe viewers list them in it.
     */
    public static void register() {
        aromatics();
        asteroidFission();
        aeQuartz();
        biofuels();
        bouleMelting();
        cryogenics();
        datacenter();
        diesel();
        // moonSilicon before electronicsMetallurgy: the tranquillite object has to exist for the bond-wire alloy
        moonSilicon();
        electronicsMetallurgy();
        fabChemistry();
        chemicalReduction();
        circuitEtching();
        lithoProcess();
        lithiumBrine();
        oil();
        planetMetals();
        syntheticTitanium();
        rocketInsulation();
        ceramicBoards();
        particleAccelerator();
        antimatter();
        photolithography();
        platinumGroup();
        quantanium();
        ceranium();
        orbitalStructureAlloy();
        solders();
        uhvSuperconductor();
        starMatterSteel();
        bioCultures();
        vitrifiedWaste();
        motorParts();
        waterFiltration();
        alloys();
        superalloys();
        lapisSulfonate();
        drillingMud();
        askarel();
        annealedBronze();
        polymerWorks();
        rareEarthWorks();
        refrigerants();
        formerPackMaterials();
    }

    /**
     * Three materials the 1.20.1 pack had from elsewhere and Ashfall's recipes are built on: fluorite (the only source of
     * fluorine, mined from {@code ore_vein/fluorite_vein.json}), Trinaquadalloy (the Orbital Array's casings) and the
     * plasma of star matter.
     */
    private static void formerPackMaterials() {
        add("fluorite", b -> b
                .dust().ore(2, 1)
                .color(0x7fd6b4).iconSet(MaterialIconSet.QUARTZ)
                .formula("CaF2"));
        add("trinaquadalloy", b -> b
                .ingot(7).fluid()
                .color(0x281832).secondaryColor(0x000000).iconSet(MaterialIconSet.BRIGHT)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_DENSE)
                .components(GTMaterials.Trinium, 6, GTMaterials.Naquadah, 2, GTMaterials.Carbon, 1)
                .blastTemp(8747, GasTier.HIGHER, GTValues.VA[GTValues.ZPM], 1200));
        add("star_matter", b -> b
                .plasma()
                .color(0xdff4ff)
                .formula("StM"));
    }

    /**
     * Polymer Works: two engineering fibres made the way industry makes them. Nylon 6,6 (cyclohexanone, adipic acid,
     * adiponitrile, hexamethylenediamine, the nylon salt) and Kevlar (p-xylene, terephthalic acid and its acid
     * chloride, p-phenylenediamine from chlorobenzene, N-methyl-2-pyrrolidone as the spinning solvent). Formulas only,
     * no components, so GT adds no electrolyzer shortcut past the chain. The polymers go through GT's polymer
     * handler (plate, foil, ingot by solidifier). Recipes: recipes/gen/GenPolymerWorks. Spec: docs/polymer-works.md
     */
    private static void polymerWorks() {
        liquid("cyclohexanone", 0xC9D8DC, "C6H10O");
        dust("adipic_acid", 0xF1EEE2, "C6H10O4");
        liquid("adiponitrile", 0xD9D27A, "C6H8N2");
        dust("hexamethylenediamine", 0xE2C98B, "C6H16N2");
        dust("nylon_salt", 0xEDE3CF, "C12H26N2O4");
        liquid("para_xylene", 0xA9C4CF, "C8H10");
        dust("terephthalic_acid", 0xE9E4D4, "C8H6O4");
        dust("terephthaloyl_chloride", 0xC9D8B8, "C8H4Cl2O2");
        liquid("chloronitrobenzene", 0xC7A24A, "C6H4ClNO2");
        dust("para_nitroaniline", 0xE0A81F, "C6H6N2O2");
        dust("para_phenylenediamine", 0x8E7FB4, "C6H8N2");
        liquid("gamma_butyrolactone", 0xC8D6D2, "C4H6O2");
        gas("methylamine", 0xB8D4E8, "CH5N");
        liquid("n_methyl_2_pyrrolidone", 0xD8CFA2, "C5H9NO");
        add("nylon_6_6", b -> b
                .polymer(1)
                .liquid(new FluidBuilder().temperature(540))
                .color(0xD4B58C)
                .flags(MaterialFlags.GENERATE_FOIL)
                .formula("(C12H22N2O2)n"));
        add("kevlar", b -> b
                .polymer(1)
                .liquid(new FluidBuilder().temperature(700))
                .color(0xD9C34A)
                .flags(MaterialFlags.GENERATE_FOIL)
                .formula("(C14H10N2O2)n"));
    }

    /**
     * Rare Earth Works: monazite and bastnasite to ten rare earth metals in the way the industry does it. The ores
     * are opened (bastnasite roasted, monazite cracked with caustic soda), dissolved in hydrochloric acid, split into a
     * light and a heavy fraction by solvent extraction with D2EHPA (made from propene via butyraldehyde and
     * 2-ethylhexanol), precipitated as oxalates (sodium oxalate from carbon monoxide), calcined, pulled apart in
     * D2EHPA cascades and reduced with calcium under argon. Formulas only, so GT adds no shortcut. Recipes:
     * recipes/gen/GenRareEarthWorks. Spec: docs/rare-earth-works.md
     */
    private static void rareEarthWorks() {
        roughDust("rare_earth_hydroxide_cake", 0xb59a6a, "RE(OH)3");
        roughDust("mixed_rare_earth_oxides", 0xc9a66a, "RE2O3");
        dust("sodium_phosphate", 0xe8e8e0, "Na3PO4");
        dust("sodium_formate", 0xf0f0ea, "HCOONa");
        dust("sodium_oxalate", 0xf2f2f2, "Na2C2O4");
        dust("light_re_oxalate", 0xc4b08a, "(La,Ce,Pr,Nd,Sm)2(C2O4)3");
        dust("heavy_re_oxalate", 0xb89a8a, "(Eu,Gd,Tb,Y,Lu)2(C2O4)3");
        dust("light_re_oxide_mix", 0xb9a27c, "(La,Ce,Pr,Nd,Sm)2O3");
        dust("heavy_re_oxide_mix", 0xa88c7c, "(Eu,Gd,Tb,Y,Lu)2O3");
        dust("lanthanum_oxide", 0xf2f0e6, "La2O3");
        dust("cerium_oxide", 0xf0e6a8, "CeO2");
        dust("praseodymium_oxide", 0xa8c46a, "Pr2O3");
        dust("neodymium_oxide", 0xb48ac4, "Nd2O3");
        dust("samarium_oxide", 0xf0e0b0, "Sm2O3");
        dust("europium_oxide", 0xf4d2d2, "Eu2O3");
        dust("gadolinium_oxide", 0xf2f2ea, "Gd2O3");
        dust("terbium_oxide", 0xd8c88a, "Tb2O3");
        dust("yttrium_oxide", 0xf6f6f0, "Y2O3");
        dust("lutetium_oxide", 0xf4f4f4, "Lu2O3");
        liquid("mixed_re_chloride_liquor", 0x9aa86a, "RECl3(H2O)");
        liquid("light_re_chloride", 0xb4c27a, "(La,Ce,Pr,Nd,Sm)Cl3");
        liquid("heavy_re_chloride", 0x8aa8b4, "(Eu,Gd,Tb,Y,Lu)Cl3");
        liquid("ethylhexenal", 0xd9c870, "C8H14O");
        liquid("two_ethylhexanol", 0xdcd8c0, "C8H18O");
        liquid("d2ehpa", 0xc8a878, "(C8H17O)2PO2H");
    }

    /**
     * Refrigerants (TerraFirmaGreg's R-22 and R-134a, made the way industry makes them): chloroform fluorinated over
     * antimony pentachloride gives chlorodifluoromethane (R-22); dichloroethane chlorinated to tetrachloroethane,
     * dehydrochlorinated to trichloroethylene and fluorinated twice over chromium gives R-134a. They charge the Air
     * Conditioning Hatches (ammonia MV, isobutane HV, R-22 EV, R-134a IV). Recipes: recipes/gen/GenRefrigerants.
     * Spec: docs/refrigerants.md
     */
    private static void refrigerants() {
        gas("chlorodifluoromethane", 0x66ffa3, "CHClF2");
        gas("tetrafluoroethane", 0x46702e, "CH2FCF3");
        liquid("antimony_pentachloride", 0xd8c870, "SbCl5");
        liquid("tetrachloroethane", 0xcfd8a0, "C2H2Cl4");
        liquid("trichloroethylene", 0xb8d0a8, "C2HCl3");
        liquid("chlorotrifluoroethane", 0xa0d0c8, "CH2ClCF3");
    }

    /**
     * Curium and californium are the end of the actinide burner ladder (neptunium -> americium -> curium -> californium
     * rods burnt in Extreme Reactors, docs/nuclear-rework.md): they need dusts, as neptunium did.
     * Looked up by name, once the registry is complete (like rutileFromIlmeniteOnly), so a GT without them costs the
     * ladder its last rungs and not the startup.
     */
    private static void actinideDusts() {
        for (Material element : GTRegistries.MATERIALS) {
            String name = element.getName();
            if ((name.equals("curium") || name.equals("californium")) && !element.hasProperty(PropertyKey.DUST)) {
                element.setProperty(PropertyKey.DUST, new DustProperty());
            }
        }
    }

    /**
     * Rutile dust comes from ilmenite and nowhere else (planet_metals.js): every other ore (GT's bauxite, Ashfall's zircon
     * and the rest) loses rutile from its ore by-products. Ilmenite keeps its own.
     */
    private static void rutileFromIlmeniteOnly() {
        for (Material material : GTRegistries.MATERIALS) {
            if (material == GTMaterials.Ilmenite.value() || !material.hasProperty(PropertyKey.ORE)) continue;
            OreProperty ore = material.getProperty(PropertyKey.ORE);
            Material rutile = GTMaterials.Rutile.value();
            List<Holder<Material>> others = ore.getOreByProducts().stream()
                    .filter(byproduct -> byproduct.value() != rutile).toList();
            if (others.size() != ore.getOreByProducts().size()) ore.setOreByProducts(others);
        }
    }

    private static MaterialRegistryEntry add(String id, UnaryOperator<MaterialBuilder> look) {
        MaterialRegistryEntry material = AshfallRegistrate.GT.material(id, look);
        ALL.add(material);
        return material;
    }

    /** One of GregTech's materials, by its name. Only once the material registry is filled ({@link #modify}). */
    private static Material lookup(String name) {
        Material material = GTRegistries.MATERIALS.getValue(GTCEu.id(name));
        if (material == null) throw new IllegalStateException("GregTech has no material " + name);
        return material;
    }

    private static void ensureDust(Material element) {
        if (!element.hasProperty(PropertyKey.DUST)) element.setProperty(PropertyKey.DUST, new DustProperty());
    }

    private static void ensureFlags(MaterialFlag flag, MaterialRegistryEntry... materials) {
        for (MaterialRegistryEntry material : materials) addMissingFlags(material.value(), flag);
    }

    /** A plain dust: a form, a colour and a formula. */
    private static MaterialRegistryEntry dust(String id, int color, String formula) {
        return add(id, b -> b.dust().color(color).formula(formula));
    }

    /** A dust with the rough icon set (residues, salts, filter cakes). */
    private static MaterialRegistryEntry roughDust(String id, int color, String formula) {
        return add(id, b -> b.dust().iconSet(MaterialIconSet.ROUGH).color(color).formula(formula));
    }

    /** A metal without parts of its own: ingots with the metallic icon set. */
    private static MaterialRegistryEntry metal(String id, int color, String formula) {
        return add(id, b -> b.ingot().iconSet(MaterialIconSet.METALLIC).color(color).formula(formula));
    }

    private static MaterialRegistryEntry liquid(String id, int color, String formula) {
        return add(id, b -> b.liquid().color(color).formula(formula));
    }

    /** A liquid that is a mixture and has no formula. */
    private static MaterialRegistryEntry liquid(String id, int color) {
        return add(id, b -> b.liquid().color(color));
    }

    /** A liquid with its own animated texture (fluid.<name>.png, tools/textures/litho_fluids.py), no tint on top. */
    private static FluidBuilder ownLiquid() {
        return new FluidBuilder().state(MaterialFluidState.LIQUID).customStill().disableColor();
    }

    private static FluidBuilder ownLiquid(int kelvin) {
        return ownLiquid().temperature(kelvin);
    }

    /** A gas with its own animated texture, no tint on top. */
    private static FluidBuilder ownGas() {
        return new FluidBuilder().state(MaterialFluidState.GAS).customStill().disableColor();
    }

    private static MaterialRegistryEntry gas(String id, int color, String formula) {
        return add(id, b -> b.gas().color(color).formula(formula));
    }

    /**
     * Fusion power: the plasmas of GTNH's fusion reactions that GT has no plasma for. GT gives eight elements a plasma
     * (helium, nitrogen, oxygen, argon, iron, tin, nickel, americium); GTNH's reactor also fuses sulfur, calcium, zinc,
     * niobium, silver, bismuth, radon, lead, thorium and plutonium-241 plasma, which the plasma turbines burn.
     * Carbon's plasma is the DTPF's nano-particle feed, osmium's the forge's heater fuel: neither burns in a turbine.
     * Recipes and fuel values: fusion_power.js. Spec: docs/fusion-power.md
     */
    private static void fusionPlasmas() {
        for (MaterialRegistryEntry entry : new MaterialRegistryEntry[] { GTMaterials.Sulfur, GTMaterials.Calcium, GTMaterials.Zinc,
                GTMaterials.Niobium, GTMaterials.Silver, GTMaterials.Bismuth, GTMaterials.Radon, GTMaterials.Lead,
                GTMaterials.Thorium, GTMaterials.Plutonium241, GTMaterials.Carbon, GTMaterials.Osmium }) {
            Material element = entry.value();
            FluidProperty fluid = element.getProperty(PropertyKey.FLUID);
            if (fluid == null) {
                // sulfur and calcium have no fluid of their own: their plasma is their only one, like the quark
                // matters'. A property is verified the moment it is set, so it is made with its plasma queued
                element.setProperty(PropertyKey.FLUID,
                        new FluidProperty(FluidStorageKeys.PLASMA, new FluidBuilder().state(MaterialFluidState.PLASMA)));
            } else if (fluid.get(FluidStorageKeys.PLASMA) == null &&
                    fluid.getQueuedBuilder(FluidStorageKeys.PLASMA) == null) {
                fluid.enqueueRegistration(FluidStorageKeys.PLASMA, new FluidBuilder().state(MaterialFluidState.PLASMA));
            }
        }
    }

    /**
     * Aromatics support: dichloromethane, the middle step of the GTNH-style methane chlorination chain (methane,
     * chloromethane, dichloromethane, chloroform). GT has chloromethane and chloroform but nothing between them, and
     * the chain ends at chloroform on purpose (no carbon tetrachloride). Recipes: aromatics.js. Spec:
     * docs/green-chemistry.md
     */
    private static void aromatics() {
        // Dichloromethane: colourless, sweet-smelling, bp 40 C; the paint-stripper step of the chain
        add("dichloromethane", b -> b
                .liquid()
                .color(0xd8e4e8)
                .formula("CH2Cl2"));
    }

    /**
     * Asteroid fission, the new way to uranium and plutonium: brannerite, a uranium-titanium ore, generates only in
     * the Asteroid Field. The ore becomes yellowcake, the yellowcake the fuel rods of the Extreme Reactors reactor, and the reactor
     * turns the rods and distilled water into supercritical steam and spent rods, which are
     * reprocessed into plutonium. Recipes: asteroid_fission.js, GenRockets.java. Spec: docs/asteroid-fission.md
     */
    private static void asteroidFission() {
        // ---- The ore and the uranium chain ----
        // Formulas only (no components), so GT adds no electrolyzer or centrifuge shortcut past the chain.
        // Brannerite: uranium, titanium and rare earths in one oxide. Crushing gives two crushed ores per ore. Its
        // titanium stays in the residue (no rutile by-product): titanium comes from Mars sand only (planet_metals.js).
        add("brannerite", b -> b
                .dust().ore(2, 1)
                .color(0x4a4636).secondaryColor(0xd2c24a)
                .iconSet(MaterialIconSet.RADIOACTIVE)
                .formula("(U,Ca,Ce)(Ti,Fe)2O6")
                .radioactiveHazard(0.6F)
                .oreByproducts(GTMaterials.Thorium, GTMaterials.Neodymium, GTMaterials.Iron));

        // The acid leach of the ore: uranyl sulfate in solution, and the ammonia precipitates it as yellowcake
        add("uranyl_sulfate_solution", b -> b
                .liquid()
                .color(0xc9d63c)
                .formula("UO2SO4"));
        add("yellowcake", b -> b
                .dust()
                .color(0xe8c51c)
                .iconSet(MaterialIconSet.ROUGH)
                .formula("U3O8")
                .radioactiveHazard(0.8F));

        // ---- Spent fuel ----
        // What the reactor leaves in a rod, dissolved in nitric acid; the centrifuge splits plutonium and uranium off.
        add("irradiated_fuel", b -> b
                .dust()
                .color(0x4b5a22).secondaryColor(0x8cff3c)
                .iconSet(MaterialIconSet.RADIOACTIVE)
                .formula("(U,Pu,FP)O2")
                .radioactiveHazard(1.5F));
        add("spent_fuel_solution", b -> b
                .liquid()
                .color(0x7a9a2e)
                .formula("(U,Pu)(NO3)x"));
        // MOX reprocessing runs its own dust and solution (plutonium-rich, minor actinides in it)
        add("irradiated_mox", b -> b
                .dust()
                .color(0x5a6a1e).secondaryColor(0xa8ff4c)
                .iconSet(MaterialIconSet.RADIOACTIVE)
                .formula("(U,Pu,MA)O2")
                .radioactiveHazard(1.8F));
        add("spent_mox_solution", b -> b
                .liquid()
                .color(0x8aaa34)
                .formula("(U,Pu,MA)(NO3)x"));
        // Dissolver off-gas: volatile fission gases (Kr, Xe) swept out with the acid fumes
        add("fission_off_gas", b -> b
                .gas()
                .color(0xaac4e0)
                .formula("(Kr)(Xe)(NO2)"));
        // Xenon tetroxide: the heavy cold gas that fills the Particle Accelerator's beam tube and cools it
        // (xenon and oxygen in a chemical reactor, particle_accelerator.js)
        gas("xenoxid", 0x7fe3d0, "XeO4");

        // GT defines neptunium and protactinium as bare elements with no items. Reprocessing parts them out
        // (minor actinides of the MOX and thorium lines, fission_fuels.js) and vitrification locks them in glass:
        // give them dusts, like germanium and friends in lithoProcess().
        // ---- The nuclear rework (docs/nuclear-rework.md) ----
        // The molten-salt coolant: FLiBe, lithium fluoride (defined with the lithium chain) and beryllium fluoride melted
        // together (2 LiF : BeF2), a salt that takes the core's heat at ambient pressure. Hot FLiBe gives its heat to
        // water in the Heat Exchanger.
        roughDust("beryllium_fluoride", 0xc9d6c0, "BeF2");
        add("flibe", b -> b
                .liquid(773)
                .color(0x8fa7ff)
                .formula("Li2BeF4"));
        add("hot_flibe", b -> b
                .liquid(1100)
                .color(0xff5a3a)
                .formula("Li2BeF4*"));

        // ---- Supercritical steam, the reactor's output ----
        // Water above the critical point (647 K, 22 MPa): no boiling, so no drying out. 80 EU per mB in a steam turbine
        // (steam: 0.5), 320 FE in Extreme Reactors' (ashfall-core ExtremeReactorsCompat).
        add("supercritical_steam", b -> b
                .gas(647)
                .color(0xe6f4ff)
                .formula("H2O*"));

        // ---- The propellant of the rockets (recipes/gen/GenRockets.java) ----
        // Triethylaluminium, the hypergolic igniter of real rockets (the Merlin's TEA-TEB): aluminium, ethylene and
        // hydrogen in a chemical reactor, MV
        add("triethylaluminium", b -> b
                .liquid()
                .color(0xd7dbf2)
                .formula("Al(C2H5)3"));
        // Hydrogen and oxygen with aluminium powder burning in them and the igniter: more thrust per mB than any of its
        // parts. The only fuel Ad Astra's rockets take in this pack.
        add("aluminised_hydrolox", b -> b
                .liquid()
                .color(0xf2c96a)
                .formula("H2/O2/Al"));
    }

    /**
     * Biofuels: bioethanol, the farm-grown spirit behind fuel ethanol and oil-free ethylene. GT already has biodiesel
     * ({@code gtceu:bio_diesel}: seed oil + methanol, and its own fuel value), ethanol, methanol, seed oil, glycerol,
     * biomass and fermented biomass, so only the missing spirit is registered here. Recipes: biofuels.js. Spec:
     * docs/green-chemistry.md
     */
    /**
     * AE2 processors and storage components: certus quartz melted down (the extractor makes it from the crystals,
     * ae2_quartz.js) is the fluid the final assembly of every processor and component runs on, and redstone gets a
     * plate and foil (the plate in the compressor, the foil in the bender) for the processors' printed circuits.
     * Recipes: ae2_quartz.js, ae2_processors.js, ae2_components.js. Spec: docs/ae2.md
     */
    private static void aeQuartz() {
        add("liquid_certus_quartz", b -> b
                .liquid()
                .color(0x8fd3ef)
                .formula("SiO2"));
        // Liquid Resonating Fluix: the stabiliser of the Certus Resonating Manufacturer (extractor recipe in
        // ae2_quartz.js), its own animated texture (fluids/fluid.liquid_resonating_fluix.png)
        add("liquid_resonating_fluix", b -> b
                .liquid(ownLiquid())
                .color(0x9a7cf0)
                .formula("(SiO2)(Fx)"));
        // Redstone only has dust in GT; ae2_quartz.js presses it to a plate and bends the foil
        // GT's certus quartz is a gem with no parts, and fine wire needs an ingot material (a flag added to the gem
        // crashes startup), so the 256k storage component's wire is its own material: certus drawn to a filament.
        // Item gtceu:fine_certus_filament_wire (named Fine Certus Quartz Wire), made in ae2_quartz.js.
        add("certus_filament", b -> b
                .ingot()
                .color(0x8fd3ef).iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_FINE_WIRE)
                .formula("SiO2"));
    }

    private static void biofuels() {
        // Bioethanol: the distillation azeotrope (~95 %), dried to fuel ethanol over Ashfall's molecular sieves
        add("bioethanol", b -> b
                .liquid()
                .color(0xe4efe4)
                .formula("C2H5OH(H2O)"));
    }

    /**
     * Boule Melting: Endion, a heavy noble gas found only in the End's air (the centrifuge and the distillation tower
     * separate it from Ender Air), and Endionite, the wire of the Endion coils ({@link AshfallBlocks}). Recipes:
     * boule_melting.js. Spec: docs/semiconductor-factory.md
     */
    private static void bouleMelting() {
        add("endion", b -> b
                .gas()
                .color(0x9b6bff)
                .formula("Ed"));

        // Tungstensteel and naquadah soaked in endion: the wire of the Endion coils
        endionite = add("endionite", b -> b
                .ingot()
                .fluid()
                .color(0x5e2a9e).secondaryColor(0x1a0b33)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL, MaterialFlags.GENERATE_FINE_WIRE,
                        MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_FRAME)
                .blastTemp(5400, GasTier.HIGHEST, GTValues.VA[GTValues.IV], 1200)
                .formula("(W2Fe2Nq)Ed"));
    }

    /**
     * Cryogenics: what the Supercooling Cryostat makes of a gas. Dense cooling turns it into a dense liquid (compressed
     * and chilled, the intermediate), supercooling turns that into the supercooled fluid, the only kind a Coolant
     * Hatch takes. GT fluids cannot be below 0 K, so the supercooled fluids sit at 1 K; the -5000 K is the cryostat's
     * rating. Recipes: cryogenics.js. Spec: docs/semiconductor-factory.md
     */
    private static void cryogenics() {
        // gas, dense colour, supercooled colour, formula, dense liquid temperature (K)
        cryogen("hydrogen", 0x7fb2e6, 0xc8e6ff, "H2", 14);
        cryogen("argon", 0x3fb8c9, 0x9fefff, "Ar", 84);
        cryogen("xenon", 0x6a4fc9, 0xb9a3ff, "Xe", 161);
        cryogen("endion", 0x4a22b0, 0x8f6bff, "Ed", 40);
    }

    /**
     * Data center (docs/datacenter.md): the racks cool on Cooling Fluid and give Hot Cooling Fluid back; the Evaporation Tower
     * turns it into Cooling Fluid again. Plain GregTech liquids, so pipes, pumps, hatches and covers work with them.
     */
    private static void datacenter() {
        add("cooling_fluid", b -> b.liquid().color(0x2fd0c0).formula("(H2O)(C2H5OH)"));
        add("hot_cooling_fluid", b -> b.liquid().color(0xe0833a).formula("(H2O)(C2H5OH)*"));
    }

    private static void cryogen(String gas, int dense, int supercooled, String formula, int kelvin) {
        add("dense_" + gas, b -> b.liquid(ownLiquid(kelvin)).color(dense).formula(formula));
        add("supercooled_" + gas, b -> b.liquid(ownLiquid(1)).color(supercooled).formula(formula));
    }

    /**
     * Diesels: shiny diesel (shiny oil + refinery gas), chloromethane diesel (cetane-boosted with chloromethane) and
     * mana diesel (shiny diesel infused with Botania mana). GT has diesel, bio_diesel and cetane_boosted_diesel; these
     * three are Ashfall's own ladder above them. Recipes: diesel.js. Spec: docs/green-chemistry.md §6
     */
    private static void diesel() {
        // Shiny diesel: hydrotreated shiny oil, desulfurized with refinery gas (GTNH's HOG)
        add("shiny_diesel", b -> b
                .liquid()
                .color(0xe8b83a)
                .formula("C12H26(S)"));

        // Chloromethane diesel: diesel with a chlorinated cetane booster, hotter ignition
        add("chloromethane_diesel", b -> b
                .liquid()
                .color(0x9ad87a)
                .formula("C12H26(CH3Cl)"));

        // Mana diesel: shiny diesel holding a mana diamond's mana (the diamond survives, emptied)
        add("mana_diesel", b -> b
                .liquid()
                .color(0x5eead4)
                .formula("C12H26(Mana)"));
    }

    /**
     * Electronics metallurgy. Circuits are built from their own tier's metals; where the real part is an alloy of that
     * metal, Ashfall adds it, melted in the EBF: Aluminium-Tranquillite bond wire and Kovar pins (MV), Platinum-Iridium fine
     * wire (EV). GT makes the parts (bolts, fine wires) and the EBF and vacuum freezer recipes from these properties.
     * Plus the Zircon heavy-mineral-sand ore, refined like the real thing: plasma dissociation, carbochlorination,
     * extractive distillation (ZrCl4 / HfCl4), Kroll process. HfCl4 is the high-k precursor of the 50 nm node.
     * Recipes: electronics_metallurgy.js. Spec: docs/semiconductor-factory.md
     */
    private static void electronicsMetallurgy() {
        // GT defines zirconium as a bare element with no items. Give it dust and ingots; the Kroll process makes the
        // dust (sponge), GT's EBF recipe melts it (2128 K = hot ingot, cooled in the vacuum freezer). It is the zircon
        // chain's main metal next to the hafnium tetrachloride; no circuit uses it (not a tier metal).
        // The ZPM and UV circuits bond with fine naquadah alloy wire (circuits_ashfall.js); GT's naquadah alloy has wires and
        // foil but no fine wire. GT makes it in the wiremill from this flag.
        // The IV Microprocessor Mainframe is built around a spool of MBCC superconductor wire; spools wind from fine
        // wire (Spooling mode of the Wiremill), and GT's MBCC has none.
        // ---- Circuit alloys (mixed in server_scripts, melted in the EBF) ----
        // MV: aluminium wedge-bonding wire (tranquillite keeps it from work-softening, where silicon did:
        // aluminium and silicon never belonged in one mixer). Aluminium is the MV metal.
        // EBF at MV voltage, which two LV hatches can supply.
        add("aluminium_tranquillite", b -> b
                .ingot()
                .color(0xc4ccd6).iconSet(MaterialIconSet.METALLIC)
                .components(GTMaterials.Aluminium, 16, tranquillite, 1)
                // plate and frame: the Void Miner MK1's structure is built of them (void_mining.js)
                .flags(MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_FRAME)
                .blastTemp(1700, GasTier.LOW, GTValues.VA[GTValues.MV], 400));

        // MV: expands like glass, so it seals into IC packages; used for the pins
        add("kovar", b -> b
                .ingot()
                .color(0x7d92ad).secondaryColor(0x3a4a66).iconSet(KOVAR)
                .components(GTMaterials.Iron, 6, GTMaterials.Nickel, 3, GTMaterials.Cobalt, 2)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_DENSE, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_RING, MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_FOIL,
                        MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_ROTOR)
                .rotorStats(110, 120, 2.5f, 600)
                .blastTemp(1720, GasTier.LOW, GTValues.VA[GTValues.MV], 600));

        // EV: hard, inert platinum wire (probe tips, electrodes). Platinum is the EV metal; iridium comes from the EV-
        // era platinum group chain, so the EV bootstrap circuit uses plain platinum wire instead.
        add("platinum_iridium", b -> b
                .ingot()
                .color(0xe6e6dc).iconSet(MaterialIconSet.SHINY)
                .components(GTMaterials.Platinum, 9, GTMaterials.Iridium, 1)
                .flags(MaterialFlags.GENERATE_FINE_WIRE)
                .blastTemp(2100, GasTier.MID, GTValues.VA[GTValues.EV], 600));

        // EV: nichrome-platinum frame alloy (the Advanced Circuit Manufacturer's controller). Mixed like the
        // other circuit alloys (circuits_ashfall.js), melted in the EBF from the blast property; 3000 K is above the
        // Kanthal coil (2700 K), so it needs a Nichrome coil. The frame flag is what the controller recipe takes
        // (gtceu:nichrome_platinum_frame).
        add("nichrome_platinum", b -> b
                .ingot()
                .color(0xb9c2cf).iconSet(MaterialIconSet.METALLIC)
                .components(GTMaterials.Nichrome, 1, GTMaterials.Platinum, 1)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_FRAME)
                .blastTemp(3000, GasTier.MID, GTValues.VA[GTValues.EV], 600));

        // ---- Zircon ----
        // Heavy mineral sand with ilmenite and monazite (no rutile: only ilmenite gives rutile). Formulas only (no components), so GT adds no
        // electrolyzer shortcut past the refining chain.
        add("zircon", b -> b
                .dust().ore()
                .color(0xb77f4f).iconSet(MaterialIconSet.ROUGH)
                .formula("ZrSiO4")
                .oreByproducts(GTMaterials.Ilmenite, GTMaterials.Monazite));

        add("zirconia", b -> b
                .dust()
                .color(0xebe4d4)
                .formula("ZrO2"));

        // Zirconium tetrachloride still carrying the hafnium (the two are chemically almost identical)
        add("crude_zirconium_tetrachloride", b -> b
                .gas()
                .color(0xd9d4c4)
                .formula("(Zr,Hf)Cl4"));

        add("zirconium_tetrachloride", b -> b
                .gas()
                .color(0xe6e2d6)
                .formula("ZrCl4"));

        add("hafnium_tetrachloride", b -> b
                .gas(ownGas())
                .color(0xc8d0c8)
                .formula("HfCl4"));
    }

    /**
     * Fab chemistry: the long, real-world supply chains behind the Photolithography Line. Every material is a real
     * compound or a real process stream. Recipes: fab_chemistry.js. Spec: docs/semiconductor-factory.md §6.11-6.15
     * <pre>
     *   1. Electronic-grade silicon (MV)  quartz, MG-Si, trichlorosilane, Siemens polysilicon, CZ boules
     *   2. Fluorochemicals (MV/HV)        fluorspar, HF, KF.2HF electrolysis, F2; Simons ECF, triflic acid
     *   3. Air gases (MV/HV)              cold box: argon, neon, krypton, xenon; KrF / ArF laser premix
     *   4. KrF resist (HV)                t-BOC polyhydroxystyrene + photoacid generator + amine quencher in PGMEA
     *   5. ArF resist (EV)                methacrylate terpolymer from the acetone cyanohydrin route
     * </pre>
     */
    private static void fabChemistry() {
        // ---- 1. Electronic-grade silicon ----
        dust("high_purity_quartz", 0xf4f2ee, "SiO2");  // acid-leached quartzite
        dust("metallurgical_grade_silicon", 0x7d8087, "Si");  // 98-99 %, from the arc furnace
        liquid("crude_chlorosilanes", 0xc9ccb8, "(SiHCl3)(SiCl4)(SiH2Cl2)");  // hydrochlorination product
        liquid("trichlorosilane", 0xdadfe0, "SiHCl3");  // TCS, bp 32 C
        liquid("silicon_tetrachloride", 0xd2d8d6, "SiCl4");  // STC, bp 58 C
        gas("dichlorosilane", 0xe2e7e4, "SiH2Cl2");  // DCS, bp 8 C
        gas("boron_trichloride", 0xd9e3d0, "BCl3");  // the boron impurity, bp 13 C
        // polysilicon is also a melt (1800 K): the High Temperature Precision Fabricator pulls its boules from it
        add("polysilicon", b -> b.ingot().iconSet(MaterialIconSet.METALLIC)
                .liquid(new FluidBuilder().temperature(1800)).color(0x8a93a3).formula("Si"));  // 11N
        gas("chlorosilane", 0xd8cb70, "SiH3Cl");  // the silane line (TFG's boule chain): Si + HCl + H2
        gas("silane", 0x8383ae, "SiH4");  // electrolysed to polysilicon + hydrogen
        add("silicon_etchant", b -> b.liquid(ownLiquid()).color(0xe8e0a8).formula("(HNO3)(HF)(CH3COOH)"));  // mixed-acid chunk etch
        dust("electronic_grade_silicon", 0x9aa6b8, "Si");  // etched poly chunks, CZ charge

        // ---- 2. Fluorochemicals ----
        liquid("crude_hydrogen_fluoride", 0xd6dccf, "(HF)(H2SO4)(H2O)");  // kiln gas, condensed
        dust("potassium_fluoride", 0xefefe8, "KF");
        liquid("potassium_bifluoride_electrolyte", 0xe0e6d8, "KF(HF)2");  // molten KF.2HF, 90 C
        gas("crude_fluorine", 0xd9e38a, "(F2)(HF)");  // cell gas, ~10 % HF
        dust("sodium_fluoride", 0xf2f2ec, "NaF");
        dust("sodium_bifluoride", 0xe6ece0, "NaHF2");  // spent HF trap
        liquid("methanesulfonic_acid", 0xe0e2d6, "CH3SO3H");
        liquid("sulfur_dichloride", 0xb33a2a, "SCl2");  // cherry-red liquid
        liquid("thionyl_chloride", 0xe8d890, "SOCl2");
        liquid("methanesulfonyl_chloride", 0xe4dcc0, "CH3SO2Cl");
        liquid("methanesulfonyl_fluoride", 0xe2e4d0, "CH3SO2F");
        liquid("simons_cell_electrolyte", 0xd8e0cc, "(CH3SO2F)(HF)3");  // substrate in anhydrous HF
        gas("trifluoromethanesulfonyl_fluoride", 0xdde6de, "CF3SO2F");
        dust("potassium_triflate", 0xf0f0ea, "CF3SO3K");

        // ---- 3. Air gases ----
        gas("crude_argon", 0xb8d8f0, "(Ar)(O2)(N2)");  // side draw, ~95 % Ar
        gas("crude_neon", 0xf0b8a8, "(Ne)(He)(N2)(H2)");  // non-condensables of the condenser
        gas("neon_helium_mixture", 0xf4c8b8, "(Ne)(He)");
        gas("krypton_xenon_concentrate", 0xc8d0f0, "(O2)(Kr)(Xe)(CH4)");  // from the oxygen sump
        gas("crude_krypton_xenon", 0xbcc4ec, "(O2)(Kr)(Xe)(CO2)(N2O)");  // hydrocarbons burnt out
        gas("purified_krypton_xenon", 0xb0b8e8, "(O2)(Kr)(Xe)");

        // ---- 4. KrF resist ----
        dust("hydroxyacetophenone", 0xece4cc, "HOC6H4COCH3");  // 4-HAP
        dust("acetoxyacetophenone", 0xe8e0c8, "CH3COOC6H4COCH3");  // 4-AAP
        dust("palladium_chloride", 0x8a5a3a, "PdCl2");
        dust("palladium_on_carbon", 0x2a2a2e, "(Pd)(C)");  // 5 % Pd/C hydrogenation catalyst
        liquid("acetoxyphenyl_methyl_carbinol", 0xe6e0cc, "CH3COOC6H4CH(OH)CH3");
        liquid("acetoxystyrene", 0xe8e4d0, "CH3COOC6H4CH=CH2");  // 4-ASM monomer
        liquid("hydrazine", 0xe4ecf2, "N2H4");  // Olin-Raschig process
        liquid("acetone_cyanohydrin", 0xe0d8b8, "(CH3)2C(OH)CN");
        dust("hydrazobisisobutyronitrile", 0xf0ecdf, "C8H14N4");
        dust("azobisisobutyronitrile", 0xf6f4ee, "C8H12N4");  // AIBN radical initiator
        dust("poly_acetoxystyrene", 0xeee8d6, "(C10H10O2)n");
        gas("isobutylene", 0xe8ecd8, "(CH3)2C=CH2");
        dust("acidic_ion_exchange_resin", 0x9a5a2a, "(C8H7SO3H)n");  // sulfonated polystyrene beads
        liquid("tert_butanol", 0xecf0ea, "(CH3)3COH");
        dust("sodium_tert_butoxide", 0xf2eee4, "(CH3)3CONa");
        gas("phosgene", 0xe8ecc8, "COCl2");
        liquid("di_tert_butyl_dicarbonate", 0xf0ece0, "((CH3)3COCO)2O");  // Boc anhydride
        dust("tboc_polyhydroxystyrene", 0xe6dcc0, "(C8H8O)n(C5H8O2)m");  // the KrF resin, ~30 % protected
        dust("aluminium_chloride", 0xf0ecd8, "AlCl3");
        dust("diphenyl_sulfoxide", 0xf2f0e8, "(C6H5)2SO");
        dust("vanadyl_pyrophosphate", 0x3c5a6a, "(VO)2P2O7");  // VPO butane oxidation catalyst
        dust("maleic_anhydride", 0xf4f2ea, "C4H2O3");
        liquid("tetrahydrofuran", 0xe6eef0, "C4H8O");
        liquid("phenylmagnesium_chloride", 0x8c7a5a, "C6H5MgCl(C4H8O)");  // Grignard reagent in THF
        dust("triphenylsulfonium_chloride", 0xf0eee6, "(C6H5)3SCl");
        liquid("butanol", 0xe8eee4, "C4H9OH");
        liquid("tributylamine", 0xe4e8d4, "(C4H9)3N");  // base quencher
        liquid("tetraethyl_orthosilicate", 0xe8ecf0, "Si(OC2H5)4");  // TEOS
        dust("titanium_silicalite", 0xeeeef4, "(TiO2)(SiO2)50");  // TS-1 epoxidation catalyst
        liquid("propylene_oxide", 0xe6ecee, "C3H6O");
        add("unfiltered_krf_photoresist", b -> b.liquid(ownLiquid()).color(0xc8a458).formula("(C8H8O)n(C5H8O2)m((C6H5)3S(CF3SO3))((C4H9)3N)(C6H12O3)"));

        // ---- 5. ArF resist ----
        liquid("methacrylamide_sulfate", 0xcfc6a0, "CH2=C(CH3)CONH2(H2SO4)");
        liquid("methacrylic_acid", 0xe6eae0, "CH2=C(CH3)COOH");
        liquid("tert_butyl_methacrylate", 0xe8ece4, "CH2=C(CH3)COOC(CH3)3");  // the acid-labile monomer
        dust("ammonium_bisulfate", 0xf2f2ea, "NH4HSO4");
        add("unfiltered_arf_photoresist", b -> b.liquid(ownLiquid()).color(0xd8cc98).formula("(C5H8O2)n(C8H14O2)m(C4H6O2)k((C6H5)3S(CF3SO3))((C4H9)3N)(C6H12O3)"));

        // ---- MUV chemistry support ----
        dust("molybdenum_trioxide", 0xe0e4a0, "MoO3");
        dust("iron_molybdate", 0xa89a4a, "Fe2(MoO4)3");  // Formox formaldehyde catalyst
        liquid("tetramethylammonium_chloride_solution", 0xd6ecf2, "(CH3)4NCl(H2O)");

        // ---- Materials the Photolithography Line consumes directly ----
        // Excimer laser premixes: about 1 % rare gas and 0.1 % fluorine in a neon buffer. The discharge slowly uses up
        // the fluorine, so the gas is topped up while the laser runs.
        add("krf_excimer_gas", b -> b.gas(ownGas()).color(0xd6c8f2).formula("(Ne)(Kr)(F2)"));
        add("arf_excimer_gas", b -> b.gas(ownGas()).color(0xc6d8f2).formula("(Ne)(Ar)(F2)"));

        // Chemically amplified resists. DNQ-novolac stops working below ~300 nm (novolac turns opaque, DNQ barely
        // bleaches); here light frees an acid from the photoacid generator (PAG) and in the post-exposure bake each
        // acid unblocks hundreds of polymer groups. The amine quencher stops the acid from wandering into dark areas.
        add("trifluoromethanesulfonic_acid", b -> b.liquid().color(0xe9edf0).formula("CF3SO3H"));
        add("triphenylsulfonium_triflate", b -> b.dust().color(0xf2f0ea).formula("(C6H5)3S(CF3SO3)"));
        // KrF polymer backbone: transparent at 248 nm; its phenol groups carry the t-BOC protection
        add("polyhydroxystyrene", b -> b.dust().color(0xefe6d2).formula("(C8H8O)n"));
        // ArF: aromatic rings absorb 193 nm, so ArF resists are built on methacrylates instead
        add("methyl_methacrylate", b -> b.liquid().color(0xe4eef2).formula("C5H8O2"));
        // ArF resin: MMA / tert-butyl methacrylate / methacrylic acid terpolymer (IBM's first 193 nm resist platform)
        add("methacrylate_resin", b -> b.dust().color(0xdfe8ea).formula("(C5H8O2)n(C8H14O2)m(C4H6O2)k"));
        add("propylene_glycol_methyl_ether", b -> b.liquid().color(0xe6f0ea).formula("C4H10O2"));
        add("propylene_glycol_methyl_ether_acetate", b -> b.liquid().color(0xdcebe6).formula("C6H12O3"));
        add("krf_photoresist", b -> b.liquid(ownLiquid()).color(0xd9b45c).formula("(C8H8O)n(C5H8O2)m((C6H5)3S(CF3SO3))((C4H9)3N)(C6H12O3)"));
        add("arf_photoresist", b -> b.liquid(ownLiquid()).color(0xe6dcaa).formula("(C5H8O2)n(C8H14O2)m(C4H6O2)k((C6H5)3S(CF3SO3))((C4H9)3N)(C6H12O3)"));

        // Immersion film for LUV: 18 MOhm cm, degassed. Water (n = 1.44 at 193 nm) lets the lens reach NA 1.35.
        add("ultrapure_water", b -> b.liquid(ownLiquid()).color(0x8cc4ff).formula("H2O"));
    }

    /**
     * The lithography process around the print: the chemistry of the wafer clean-up and of the finer coatings, the etch
     * plasma, and the functional layers of the new chip families. Recipes: litho_process.js. Spec:
     * docs/semiconductor-factory.md §18
     */
    private static void lithoProcess() {
        // GT defines germanium, selenium and tellurium as bare elements with no items. The functional layers below take
        // them as dusts (tungsten diselenide, the Ge2Sb2Te5 alloy, the CdSe quantum dots): give them one. Without it
        // those recipes name an item that does not exist, which GT 7.5 refuses (and with it every recipe after them).
        // RCA clean, the wafer cleaning every fab starts with: SC-1 (ammonia, peroxide, water, 1:1:5) lifts particles
        // and organics, SC-2 (HCl, peroxide, water, 1:1:6) takes the metal ions off. Piranha (SPM, 3:1 sulfuric acid
        // to peroxide) strips baked resist and heavy organics.
        add("sc1_solution", b -> b.liquid(ownLiquid()).color(0xcfe8f5).formula("(NH3)(H2O2)(H2O)5"));
        add("sc2_solution", b -> b.liquid(ownLiquid()).color(0xe6f0d2).formula("(HCl)(H2O2)(H2O)6"));
        add("piranha_solution", b -> b.liquid(ownLiquid()).color(0xf2e2b8).formula("(H2SO4)3(H2O2)"));
        add("spent_piranha", b -> b.liquid(ownLiquid()).color(0x6b5a3c).formula("(H2SO4)(H2O)(C)"));

        // Ethyl lactate, the green solvent of the coatings: acetaldehyde from ethanol over copper, lactonitrile with
        // hydrogen cyanide, hydrolysed to lactic acid, esterified with ethanol.
        liquid("acetaldehyde", 0xeef3e0, "CH3CHO");
        liquid("lactonitrile", 0xe8eadc, "CH3CH(OH)CN");
        liquid("lactic_acid", 0xf0ecd8, "CH3CH(OH)COOH");
        liquid("ethyl_lactate", 0xe9efe2, "CH3CH(OH)COOC2H5");

        // BARC, the bottom anti-reflective coat under the resist (KrF and ArF): an acrylic polymer with a dye that
        // soaks up the light that passed the resist, in ethyl lactate. The dye is a nitrated naphthalene.
        dust("nitronaphthalene", 0xd9b24a, "C10H7NO2");
        add("barc", b -> b.liquid(ownLiquid()).color(0xc9a447).formula("(C5H8O2)n(C10H7NO2)(C5H10O3)"));

        // TARC, the top anti-reflective coat over the resist of the immersion nodes (65 and 50 nm): a fluoropolymer in
        // PGMEA. What a coating leaves in the bowl is spent resist solvent; it is distilled back, never all of it.
        add("tarc", b -> b.liquid(ownLiquid()).color(0xbfe3e8).formula("(C2F4)n(C6H12O3)"));
        add("spent_resist_solvent", b -> b.liquid(ownLiquid()).color(0x8a7f4a).formula("(C6H12O3)(C)"));
        // Plasma etching: carbon tetrafluoride, chlorine, argon and oxygen make the etch plasma of the print
        add("tetrafluoromethane", b -> b.gas(ownGas()).color(0xdfe8ef).formula("CF4"));
        add("etch_plasma_gas", b -> b.gas(ownGas()).color(0xb48cf0).formula("(CF4)(Cl2)(Ar)4(O2)"));

        // The functional layers of the new chip families ({@code AshfallItems}): the cards that use the chips take them
        // too. Acoustic wave: the piezo films of SAW and BAW filters
        dust("aluminium_nitride", 0xb8c4d0, "AlN");
        dust("lithium_niobate", 0xdcd8e8, "LiNbO3");
        // Photonics: the silicon nitride waveguide (germanium and indium phosphide come from GT)
        dust("silicon_nitride", 0x9aa0b4, "Si3N4");
        // Spintronics: the free layer of the magnetic tunnel junction (the MgO barrier is GT's magnesia)
        dust("cobalt_iron_boron", 0x6c7a96, "(Co)(Fe)(B)");
        // 2D materials: tungsten diselenide channels, hexagonal boron nitride dielectric (MoS2 is GT's molybdenite)
        dust("tungsten_diselenide", 0x4a5260, "WSe2");
        dust("boron_nitride", 0xf0f0f4, "BN");
        // Neuromorphic: the phase-change memory material
        dust("gst_alloy", 0x8a7a96, "Ge2Sb2Te5");
        // Quantum dots: CdSe nanocrystals in solution
        liquid("quantum_dot_colloid", 0xe0503c, "(CdSe)n(C8H10)");
    }

    /**
     * Lithium brine, after the salars of the Andes (and Mekanism's and old GT's brine): salt water is pumped,
     * evaporated until halite, sylvite and borax drop out, limed and carbonated to lithium chloride, then built
     * into carbonate (the battery precursor), hydroxide (the cathode precursor), oxide (ceramics), fluoride and
     * hexafluorophosphate (the Li-ion electrolyte salt). GT's own electrolyzer splits the chloride to lithium
     * metal, which the SAW filters' lithium niobate is cut from. Recipes: lithium_brine.js (MV to LuV).
     * Spec: docs/lithium-brine.md
     */
    private static void lithiumBrine() {
        // Raw salar brine and its evaporation-pond concentrate: mixtures, so no formulas (and no GT shortcuts)
        liquid("lithium_brine", 0x7fd4c1, "(LiCl)(NaCl)(KCl)(H2O)");
        liquid("concentrated_lithium_brine", 0x2fa386, "(LiCl)(NaCl)(H2O)");
        // The battery trio and the electrolyte pair
        dust("lithium_carbonate", 0xf2f2f2, "Li2CO3");
        dust("lithium_hydroxide", 0xe9e9e9, "LiOH");
        dust("lithium_oxide", 0xe2e2e2, "Li2O");
        dust("lithium_fluoride", 0xf5f5f5, "LiF");
        dust("lithium_hexafluorophosphate", 0xe4efff, "LiPF6");
    }

    /**
     * The Moon's silicon: Artemite, the lunar borate that dopes the first silicon boules, Tranquillite, the lunar
     * silicate behind the MV bond-wire alloy, and the Moon Sand chain
     * behind every polysilicon. Artemite and Tranquillite generate only on the Moon (vein_moon.js); Moon Sand is blended from sand
     * silica and L-01, the light cut of Lunar Air, the Moon's own air (a bedrock fluid drilled there, or a far-dark
     * elevator mission). Recipes: fab_chemistry.js (sand silica, moon sand, the polysilicon bath, lunar air
     * distillation), boule_melting.js (the dopant). Spec: docs/semiconductor-factory.md
     */
    private static void moonSilicon() {
        // Artemite: a calcium-sodium borate of the lunar highlands, named for Artemis. The p-type dopant of the
        // silicon melt charges and seed crystals (a tiny pile per charge, like boron was). Formulas only (no
        // components), so GT adds no electrolyzer or centrifuge shortcut past the ore chain. Crushing gives two
        // crushed ores per ore.
        add("artemite", b -> b
                .dust().ore(2, 1)
                .color(0xcfd8ec).secondaryColor(0x7a86c8)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Ca,Na)2B4O7")
                .oreByproducts(GTMaterials.Aluminium, GTMaterials.Calcium, GTMaterials.Silicon));

        // Lesolite: an amber lunar mineral for the EV SMD substrates (the SMD recipes that take it are the
        // pack's own, still to come). Formulas only (no components), so GT adds no electrolyzer or
        // centrifuge shortcut past the ore chain. Crushing gives two crushed ores per ore; furnace-smeltable,
        // so the gate is finding the ore on the Moon, not a coil tier.
        add("lesolite", b -> b
                .ingot().dust().ore(2, 1)
                .color(0xcf8a33).secondaryColor(0x6e4218)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Ls)")
                .oreByproducts(GTMaterials.Aluminium, GTMaterials.Nickel));

        // Tranquillite: a sea-teal lunar silicate of Mare Tranquillitatis, named for the Sea of Tranquility. It
        // takes silicon's place in the MV bond-wire alloy (aluminium_tranquillite, electronicsMetallurgy()).
        // Formulas only (no components), so GT adds no electrolyzer or centrifuge shortcut past the ore chain.
        // Crushing gives two crushed ores per ore.
        tranquillite = add("tranquillite", b -> b
                .dust().ore(2, 1)
                .color(0x3fb598).secondaryColor(0x1d5f54)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Tq)")
                .oreByproducts(GTMaterials.Aluminium, GTMaterials.Silicon));

        // Moon Sand: regolith silica activated with L-01. The only polysilicon there is: a chemical bath under
        // oxygen turns it into polysilicon dust (fab_chemistry.js numbers: a sand block is 8 polysilicon).
        add("moon_sand", b -> b
                .dust()
                .color(0xb0aca4)
                .iconSet(MaterialIconSet.ROUGH)
                .formula("(SiO2)(L01)"));

        // Lunar Air: the Moon's thin exosphere, bottled by the fluid drilling rig (vein_oil.js). Distilled like the
        // other airs: argon and radon off the sides, L-01 as the light product.
        add("lunar_air", b -> b
                .gas()
                .color(0xd6e8f5)
                .formula("(Ar)(He)(L01)"));

        // L-01: Lunar Air's light cut. A chemical reactor binds it into sand silica, which is what makes Moon Sand.
        add("l_01", b -> b
                .gas()
                .color(0x7df0d0)
                .formula("L-01"));
    }

    /**
     * The planet metals: Desh, the Moon's orange structural metal (Ad Astra's Moon Desh Ore; the tier 2 rockets are
     * built from it). A plain metal with plates, rods, bolts and screws (GT makes the parts and their recipes);
     * formulas only (no components), so GT adds no electrolyzer or centrifuge shortcut past the ore. It smelts like
     * Ad Astra smelts it (no blast furnace); the rocket hulls stay Ad Astra's blocks (ad_astra:desh_block). Recipes:
     * planet_metals.js. Spec: docs/asteroid-fission.md
     */
    private static void planetMetals() {
        add("desh", b -> b
                .ingot()
                .color(0xc47a3a).iconSet(MaterialIconSet.METALLIC)
                .formula("Ds")
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_BOLT_SCREW));
    }

    /**
     * Synthetic titanium (HV to the end of EV, until Venus's ilmenite vein): the intermediates of the two ways to
     * titanium without an ore: lunar regolith (separator, hydrogen reduction, the sulfate process) and the red mud of
     * the Bayer process (hydrochloric leach, solvent extraction). Both end in GT's rutile dust, so GT's chlorination
     * and Kroll take over. Formulas only (no components), so GT adds no electrolyzer or centrifuge shortcut.
     * Recipes: titanium_synthetic.js. Spec: docs/titanium-synthetic.md
     */
    private static void syntheticTitanium() {
        roughDust("lunar_ilmenite_concentrate", 0x4d4a52, "(FeTiO3)(SiO2)");  // magnetic fraction of the regolith
        roughDust("reduced_titania_slag", 0x7c7771, "(TiO2)(SiO2)");  // after the hydrogen reduction
        liquid("crude_titanyl_sulfate_liquor", 0x6a7a52, "TiOSO4(FeSO4)(H2O)");  // sulfuric digest of the slag
        liquid("titanyl_sulfate_liquor", 0xc8d09a, "TiOSO4(H2O)");  // clarified, the copperas taken out
        roughDust("ferrous_sulfate", 0x9cc2a0, "FeSO4");  // copperas, the waste of the sulfate process
        dust("metatitanic_acid", 0xeeeee4, "H2TiO3");  // the hydrolysis precipitate
        roughDust("red_mud", 0x8a3b26, "(Fe2O3)(TiO2)(Na2O(Al2O3)(SiO2))");  // the Bayer process residue
        liquid("sodium_aluminate_liquor", 0xd4d8d2, "NaAlO2(H2O)");  // the Bayer liquor
        liquid("red_mud_leach_liquor", 0xb06a2c, "FeCl3TiOCl2(H2O)");  // hydrochloric leach of the red mud
        liquid("titanium_extractant", 0xd6c47a, "(C4H9O)3PO(C12H26)");  // tributyl phosphate in diesel
        liquid("loaded_titanium_extract", 0xa8955a, "(TiOCl2)(C4H9O)3PO(C12H26)");  // organic phase carrying the titanium
        liquid("titanium_strip_liquor", 0xe4e8c0, "TiOCl2(HCl)(H2O)");  // stripped back into acid
    }

    /**
     * The ceramics of the Ceramic Circuit Boards (MV, HV, EV; docs/ceramic-boards.md): silicon carbide, alumina and
     * beryllia, pressed into plates and fired onto a metal foil. Dusts with a plate form; the recipes are
     * ceramic_boards.js.
     */
    private static void ceramicBoards() {
        add("silicon_carbide", b -> b
                .dust()
                .color(0x3f4654)
                .iconSet(MaterialIconSet.DULL)
                .flags(MaterialFlags.GENERATE_PLATE)
                .formula("SiC"));

        add("alumina", b -> b
                .dust()
                .color(0xe9e3d6)
                .iconSet(MaterialIconSet.DULL)
                .flags(MaterialFlags.GENERATE_PLATE)
                .formula("Al2O3"));

        add("beryllia", b -> b
                .dust()
                .color(0xf4efe4)
                .iconSet(MaterialIconSet.DULL)
                .flags(MaterialFlags.GENERATE_PLATE)
                .formula("BeO"));
    }

    /**
     * The tier 2 rocket's hull and the electric implosion compressor's materials (docs/electric-implosion.md):
     * <ul>
     * <li>Desh Titanium Rocket Alloy: mixed from titanium, desh and chromium dust; the hull's dense plates are never
     * bent from plates, they are imploded from the dust (implosion compressor, or electric with the vapor).</li>
     * <li>Alumina Silicate Insulation (dust) and its liquid mixture: the rocket's insulation chain. Only the forms exist
     * for now (foil, wool and the rocket insulation are items, {@link AshfallItems}); the recipes are Janne's to come.</li>
     * <li>Twi-re-sten Insulation: made of Thermal Extra twinite, redstone and tungsten, the insulation foil of the EV nichrome coil.</li>
     * <li>Lunar Acid Vapor: the acidic cut of Lunar Air that the electric implosion compressor needs.</li>
     * </ul>
     * Formulas only (no components), so GT adds no electrolyzer or centrifuge shortcut. Recipes: rocket_hull.js,
     * electric_implosion.js
     */
    private static void rocketInsulation() {
        add("desh_titanium_rocket_alloy", b -> b
                .ingot().fluid()
                .color(0xa9856b).secondaryColor(0x4b4f5c)
                .iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_DENSE)
                .blastTemp(2800, GasTier.LOW, GTValues.VA[GTValues.HV], 1200)
                .formula("Ti2DsCr8"));

        add("alumina_silicate_insulation", b -> b
                .dust()
                .color(0xf1e6cf)
                .iconSet(MaterialIconSet.DULL)
                .formula("Al2SiO5"));

        add("alumina_silicate_insulation_mixture", b -> b
                .liquid()
                .color(0xe9d9ae)
                .formula("(Al2SiO5)(H2O)"));

        add("twiresten_insulation", b -> b
                .ingot().fluid()
                .color(0x7389a8).secondaryColor(0x263248)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_DENSE, MaterialFlags.GENERATE_FOIL,
                        MaterialFlags.GENERATE_FINE_WIRE)
                .blastTemp(4200, GasTier.HIGH, GTValues.VA[GTValues.IV], 1600)
                .formula("TwRsW"));

        // acidic: pipes and tanks that are not acid-proof refuse it
        add("lunar_acid_vapor", b -> b
                .gas(new FluidBuilder().attribute(FluidAttributes.ACID))
                .color(0xc9dc5a)
                .formula("(HF)(SO2)"));
    }

    /**
     * The new oil: the fluids of the chain Oil Regolith, Impure Oil, Shiny Oil, Desalted Oil, Oil and
     * Heavy Oil, Asphalt vacuum bottoms, and Heavy Water.
     * The regolith block is {@link com.ashfall.core.space.OilRegolithBlock}, grown in the Asteroid Field's rock. Recipes:
     * oil.js, vein_oil.js. Spec: docs/oil.md
     */
    private static void oil() {
        // Impure Oil: black and brown, thick. Its own animated texture (kubejs/assets/gtceu/textures/block/fluids/
        // fluid.impure_oil.png), no tint on top of it.
        add("impure_oil", b -> b
                .liquid(new FluidBuilder().customStill().disableColor())
                .color(0x2a1a0e)
                .formula("(CnHm)(NaCl)(S)"));

        // Shiny Oil: what the wash leaves, amber with glints running over it (fluid.shiny_oil.png, animated)
        add("shiny_oil", b -> b
                .liquid(new FluidBuilder().customStill().disableColor())
                .color(0xb87a1a)
                .formula("(CnHm)(NaCl)(S)"));

        // Desalted Oil: the salt wash leaves a deep olive crude (fluid.desalted_oil.png, animated)
        add("desalted_oil", b -> b
                .liquid(new FluidBuilder().customStill().disableColor())
                .color(0x4a5a1a)
                .formula("(CnHm)(S)"));

        // Asphalt: the vacuum bottoms, a near-black rough dust. Coked to coke and fuel gas, or burned as is
        // the bottoms of the asphalt burn like coke, the filter cake like coal
        add("asphalt", b -> b.dust(2, 3200).iconSet(MaterialIconSet.ROUGH).color(0x1f1a14).formula("(C)n"));

        // Heavy Water: D2O, from the Asteroid Field's deposits (GT has deuterium, no heavy water)
        add("heavy_water", b -> b
                .liquid()
                .color(0x8fd0ff)
                .formula("D2O"));

        // Light Naphtha: the splitter's top cut (C5-C6), straight to the gasoline pool
        add("light_naphtha", b -> b
                .liquid()
                .color(0xe6d488)
                .formula("(C5H12)(C6H14)"));

        // Heavy Naphtha: the splitter's bottom cut (C7-C9), the reformer's feed
        add("heavy_naphtha", b -> b
                .liquid()
                .color(0xd1942e)
                .formula("(C7H16)(C9H20)"));

        // Reformate: the reformer's aromatic pool (benzene, toluene and heavier aromatics), plus hydrogen
        add("reformate", b -> b
                .liquid()
                .color(0xe07038)
                .formula("(C6H6)(C7H8)(C8H10)"));

        // Isobutane: butane isomerized per pass, with the unconverted butane looping back
        add("isobutane", b -> b
                .liquid()
                .color(0xd8e8f0)
                .formula("(C4H10)"));

        // Alkylate: isobutane + butene over sulfuric acid, the high-octane blendstock
        add("alkylate", b -> b
                .liquid()
                .color(0xf0e6cc)
                .formula("(C8H18)"));
    }

    /**
     * The Particle Accelerator's quark matter: heavy-ion collisions give a quark-gluon plasma, quark synthesis
     * condenses it into strange matter, and with strange matter into chromodynium, the quark-level metal of the 1 nm
     * wafers. Recipes: particle_accelerator.js. Spec: docs/semiconductor-factory.md
     */
    private static void particleAccelerator() {
        // stable strangelets: up, down and strange quarks in one bag
        // (the plasma of strange matter and of chromodynium is what the Plasma Forge forges: dtpf.js)
        add("strange_matter", b -> b
                .dust()
                .plasma()
                .color(0x8a1e6a).secondaryColor(0x2a0033)
                .iconSet(STRANGE_MATTER)
                .formula("(uds)n"));

        // colour-charged quark matter held in a lattice: the metal of the 1 nm wafers
        add("chromodynium", b -> b
                .ingot()
                .fluid()
                .plasma()
                .color(0xff3c78).secondaryColor(0x3cffb4)
                .iconSet(CHROMODYNIUM)
                // the fine wire: the traces and bond wires of the Pico circuits
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_FRAME, MaterialFlags.GENERATE_FINE_WIRE)
                .blastTemp(12000, GasTier.HIGHEST, GTValues.VA[GTValues.UHV], 2400)
                .formula("Qc"));
    }

    /**
     * Anti-matter plasma: fused in the Mega Fusion Reactor out of niobium, sulfur and nickel plasma
     * (fusion_reactor.js), and forged with star matter plasma into Idontknowium plasma in the Plasma Forge
     * (dtpf.js). Only its plasma exists.
     */
    private static void antimatter() {
        // stabilised anti-quarks in one bag, past strange matter: plasma only, no dust
        add("anti_matter", b -> b
                // its own animated texture (fluid.anti_matter_plasma.png), no tint on top of it; tools/textures/antimatter.py
                .plasma(new FluidBuilder().state(MaterialFluidState.PLASMA).customStill().disableColor())
                .color(0xc81e1e).secondaryColor(0xffb41e)
                .iconSet(ANTI_MATTER)
                .formula("(Aq)n"));

        // Idontknowium: nobody knows what it is. Only its plasma exists, 12,000 K, forged in the Plasma Forge from star
        // matter plasma and the anti-matter plasma the Mega Fusion Reactor fuses (dtpf.js, fusion_reactor.js)
        add("idontknowium", b -> b
                .dust()
                // its own animated texture (fluid.idontknowium_plasma.png), no tint on top of it; tools/textures/idontknowium.py
                .plasma(new FluidBuilder().state(MaterialFluidState.PLASMA).temperature(12000).customStill().disableColor())
                .color(0xc01ec8).secondaryColor(0xf55aeb)
                .iconSet(IDONTKNOWIUM)
                .formula("Idk"));
    }

    /**
     * Photolithography: the extreme clean dry air of the exposure tools, the HMDS adhesion promoter, the DNQ-novolac
     * resist and its developer (350 nm), and the metal-oxide EUV resist (20 and 7 nm). The KrF and ArF resists are in
     * {@link #fabChemistry}. Recipes: photolithography.js. Spec: docs/semiconductor-factory.md
     */
    private static void photolithography() {
        // ---- Extreme clean dry air (XCDA) chain, as in a fab's clean-dry-air plant ----
        // air -> catalytic oxidation (CO, H2, hydrocarbons -> CO2 + H2O) -> CO2 scrubbing -> molecular sieve drying
        // -> cryogenic cooling (freezes out the last traces) -> re-warmed through a membrane filter = XCDA
        add("oxidized_air", b -> b
                .gas()
                .color(0xd8e4ec)
                .formula("(N2)(O2)(CO2)(H2O)"));

        add("decarbonated_air", b -> b
                .gas()
                .color(0xdfeefa)
                .formula("(N2)(O2)(H2O)"));

        add("dry_air", b -> b
                .gas()
                .color(0xe8f4ff)
                .formula("(N2)(O2)(Ar)"));

        // Held just above its liquefaction point (95 K): cryogenic, like liquid air
        add("cryogenic_supercooled_air", b -> b
                .gas(95)
                .color(0x9fd8ff)
                .formula("(N2)(O2)(Ar)"));

        // Purge gas for the exposure tool
        add("extreme_clean_dry_air", b -> b
                .gas(ownGas())
                .color(0xe6f2ff)
                .formula("(N2)(O2)"));

        // Room-temperature CO oxidation catalyst (copper manganese spinel, as in gas-mask filters)
        add("hopcalite", b -> b
                .dust()
                .color(0x2e2a28)
                .formula("CuMn2O4"));

        // HMDS adhesion promoter chain: (CH3)2SiCl2 + CH3Cl + Mg -> (CH3)3SiCl + MgCl2
        add("trimethylchlorosilane", b -> b
                .liquid()
                .color(0xdde3e8)
                .formula("(CH3)3SiCl"));

        // 2 (CH3)3SiCl + 3 NH3 -> [(CH3)3Si]2NH + 2 NH4Cl
        add("hexamethyldisilazane", b -> b
                .liquid()
                .color(0xe3e8d8)
                .formula("((CH3)3Si)2NH"));

        // HMDS vapour carried in nitrogen, as fed to a vapour prime oven
        add("hmds_vapor", b -> b
                .gas(ownGas())
                .color(0xc9d6e3)
                .formula("((CH3)3Si)2NH(N2)"));

        // Positive DNQ-novolac photoresist chain
        // C6H5OH + CH2O -> novolac repeat unit + H2O
        add("novolac_resin", b -> b
                .liquid()
                .color(0xb5651d)
                .formula("(C7H6O)n"));

        // Photoactive compound (simplified, balanced): C10H8 + HNO3 + NH3 -> C10H6N2O + 2 H2O + H2
        add("diazonaphthoquinone", b -> b
                .dust()
                .color(0xe8c547)
                .formula("C10H6N2O"));

        // Novolac + DNQ dissolved in xylene
        add("photoresist", b -> b
                .liquid(ownLiquid())
                .color(0xb04a1f)
                .formula("(C7H6O)n(C10H6N2O)(C8H10)"));

        // TMAH developer chain: (CH3)2NH + 2 CH3Cl -> (CH3)4NCl + HCl
        add("tetramethylammonium_chloride", b -> b
                .dust()
                .color(0xf5f5f0)
                .formula("(CH3)4NCl"));

        // Electrolysed out of the chloride (membrane cell), diluted to the industry standard 2.38 %
        add("tmah_developer", b -> b
                .liquid(ownLiquid())
                .color(0xcfe8f0)
                .formula("(CH3)4NOH(H2O)"));

        // ---- Metal-oxide EUV resist (20 nm and 7 nm) ----
        // Sn + 2 Cl2 -> SnCl4, the tin source of the tin-oxo clusters
        add("tin_tetrachloride", b -> b
                .liquid(ownLiquid())
                .color(0xe8e8d0)
                .formula("SnCl4"));

        // Tin-oxo carboxylate clusters (methacrylate ligands) in PGMEA: dense tin absorbs EUV far better than carbon
        add("euv_photoresist", b -> b
                .liquid(ownLiquid())
                .color(0xd9c27a)
                .formula("(Sn12O14(OH)6(C4H5O2)12)(C6H12O3)"));
    }

    /**
     * The platinum group metals line: the materials of the refinery that turns purified Cu-Ni sulfide ore and
     * cooperite into platinum, palladium, gold, rhodium, ruthenium, iridium and osmium. Every material is a real
     * compound or process stream. GT's own platinum group sludge chain stays as it is; its sludge is one more feed of
     * this line. Recipes: platinum_group.js. Spec: docs/platinum-group-metals.md
     * <pre>
     *   1. Matte        purified ore, smelted with a silica flux in oxygen: PGM matte (a smelter's converter matte)
     *   2. Leach        matte + sulfuric acid + oxygen: the nickel and copper go into solution, the PGMs stay
     *   3. Dissolution  residue + HCl + chlorine: Pt, Pd and Au go into solution; Rh, Ir, Ru and Os stay as residue
     *   4. Gold         sulfur dioxide reduces gold out of the liquor
     *   5. Platinum     ammonium chloride precipitates yellow (NH4)2PtCl6, calcined to platinum sponge
     *   6. Palladium    what stays in the filtrate: ammonia, then hydrochloric acid give Pd(NH3)2Cl2; hydrogen
     *                   reduces it
     *   7. Ru and Os    alkaline oxidising fusion, water leach, chlorine drives off RuO4 and OsO4, distillation
     *                   splits them
     *   8. Ir and Rh    chlorination of the oxide left from the leach, (NH4)2IrCl6 precipitates, Rh goes on as the
     *                   nitrite
     * </pre>
     */
    private static void platinumGroup() {
        // ---- 1-3. Matte, leach residue, dissolution ----
        roughDust("pgm_matte", 0x8a7a52, "(Ni,Cu,Fe)xSy(PGM)");  // converter matte, slowly cooled and ground
        roughDust("pgm_leach_residue", 0x5c5a4a, "(Pt,Pd,Au,Rh,Ir,Ru,Os)");  // what the acid leach leaves: ~60 % PGM
        roughDust("pgm_insoluble_residue", 0x4a4a46, "(Rh,Ir,Ru,Os)");  // refractory metals the chlorine does not take
        liquid("platinum_group_chloride_liquor", 0xc0601a, "H2PtCl6(H2PdCl4)(HAuCl4)");
        liquid("gold_free_liquor", 0xb8641e, "H2PtCl6(H2PdCl4)");

        // ---- 5-6. Platinum and palladium ----
        roughDust("ammonium_hexachloroplatinate", 0xe8c020, "(NH4)2PtCl6");  // the yellow salt
        liquid("palladium_filtrate", 0xc27a2a, "H2PdCl4");
        liquid("palladium_tetraammine_solution", 0xcfd6e8, "[Pd(NH3)4]Cl2");
        roughDust("palladium_diammine_dichloride", 0xe6d24a, "Pd(NH3)2Cl2");  // Pd "yellow salt"

        // ---- 7. Ruthenium and osmium ----
        roughDust("pgm_fusion_cake", 0x3a5a46, "(Na2RuO4)(Na2OsO4)(Rh2O3)(IrO2)");
        liquid("ruthenate_osmate_liquor", 0x2a6a5a, "(Na2RuO4)(Na2OsO4)");
        gas("platinum_group_tetroxide_vapour", 0xd8d070, "(RuO4)(OsO4)");
        gas("ruthenium_tetroxide_vapour", 0xd8c040, "RuO4");  // bp 40 C
        gas("osmium_tetroxide_vapour", 0xe6e6c8, "OsO4");  // bp 130 C
        roughDust("ammonium_hexachlororuthenate", 0x7a2a2a, "(NH4)2RuCl6");
        roughDust("ammonium_hexachloroosmate", 0x8a3a2a, "(NH4)2OsCl6");

        // ---- 8. Iridium and rhodium ----
        roughDust("rhodium_iridium_oxide", 0x3a3a3e, "(Rh2O3)(IrO2)");
        liquid("rhodium_iridium_chloride_liquor", 0x8a2a3a, "(H2IrCl6)(H3RhCl6)");
        roughDust("ammonium_hexachloroiridate", 0x6a1a1a, "(NH4)2IrCl6");  // dark red
        liquid("rhodium_chloride_filtrate", 0xc03a50, "H3RhCl6");
        roughDust("sodium_hexanitritorhodate", 0xe8e0a0, "Na3Rh(NO2)6");
        liquid("rhodium_trichloride_solution", 0xd04a60, "RhCl3");
        roughDust("zinc_chloride", 0xf0f0f0, "ZnCl2");  // the cementation of rhodium leaves it
    }

    /**
     * Sanguinite: the oxblood-garnet UHV superconductor, smelted in the Sanguinite Hearth Furnace
     * ({@code gtceu:sanguinite_hearth_furnace}, a standalone Rotary-Hearth copy running only
     * {@code gtceu:sanguinite_hearth}: the EBF cannot smelt it, the auto EBF/hot-ingot recipes are removed).
     * Tin alloy, barium, europium, titanium, electrum and crude sanguinite dusts are smelted at
     * 6000 K into molten sanguinite (normal + helium-boosted prints, circuit 8, ZPM, 60 s), which the vacuum
     * freezer casts into ingots under supercooled hydrogen. The hearth only holds its heat on coolant
     * (Coolant Hatches) plus 4A LuV heating. Recipes: uhv_superconductor.js.
     * Spec: docs/uhv-superconductor.md
     */
    private static void uhvSuperconductor() {
        // Ares gas: the rust-red noble-gas wisp of the Martian asteroid field (the field's sky is Mars orbit),
        // drilled with the Fluid Drilling Rig (vein_oil.js). Formulas only, so GT adds no shortcuts past the chain.
        add("ares_gas", b -> b
                .gas()
                .color(0xc46a3d)
                .formula("Mrs"));

        // LXA-1: the far dark's light exotic, brought home by the Space Elevator's liquid missions
        // (PlanetCatalog, planet type 9, Mk-IV). A gas at room temperature, kept as GT's fluid.
        add("lxa_1", b -> b
                .gas()
                .color(0xbfefff)
                .formula("Lx"));

        // What the Large Chemical Reactor blends out of the dusts and the three gases: 4 neutronium, 10 tritanium.
        add("crude_sanguinite", b -> b
                .dust()
                .color(0x8a2a1a)
                .iconSet(MaterialIconSet.ROUGH)
                .formula("(Nt4Ke10MrsLx)"));

        // Sanguinite: oxblood-garnet with bright veins (own icon set, tools/textures/superalloys.py), lossless at UV 4A. No blast property and no components, so GT adds no
        // dust-to-hot EBF print, no mixer/centrifuge/electrolyzer shortcut past the hearth: the hearth smelts
        // dusts straight to the molten fluid (uhv_superconductor.js, blastFurnaceTemp 6000 K on the recipe for
        // the coil display), and the vacuum freezer casts it under supercooled hydrogen. The fluid itself is
        // molten (6000 K, liquid(6000)): without a blast property GT would leave it at the 1200 K dust default.
        // GT still derives the standard molten <-> ingot solidifier/extractor prints from ingot+fluid; the
        // server scripts remove the plain solidifier so only the supercooled casting runs. The cable property
        // with no loss makes it the UHV superconductor wire.
        add("sanguinite", b -> b
                .ingot().liquid(6000)
                .color(0xe0102c).secondaryColor(0x4a0612)
                .iconSet(SANGUINITE)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_FOIL)
                .cableProperties(GTValues.VA[GTValues.UV], 4, 0, true)
                .formula("(Nt2Ke5)"));
    }

    /**
     * Vitrified waste: minor actinides and fission products locked in glass, permanently safe.
     * The end of the reprocessing line (fission_fuels.js): nothing voided, everything accounted.
     */
    private static void vitrifiedWaste() {
        roughDust("vitrified_waste", 0x3a4a3a, "(SiO2)(PbO)");
    }

    /**
     * Bacterial cultures for the Water Filtration Plant's LuV/ZPM biosorption modes: biochaff fed
     * to the Bio Vat grows the LuV culture, which feeds the ZPM one. Mixtures, so
     * no formulas (and no GT shortcuts). Recipes: bio_vat.js, water_filtration.js.
     * Spec: docs/water-filtration.md
     */
    private static void bioCultures() {
        liquid("bacteria_culture", 0x4a9a3d, "(C6H12O6)(H2O)(Bc)");
        liquid("enriched_bacteria_culture", 0x2a7a4d, "(C6H12O6)(H2O)(Bc)2");
    }

    /**
     * Star Matter Plasma Steel: the circuit-board steel of NVM. Star matter plasma and steel are forged
     * together in the Plasma Forge, but what comes out is a superstate: a plasma, not a metal. The
     * Plasma Transformer (XPS) condenses it to plates. No components and no blast property, so GT derives
     * nothing past the two recipes (dtpf.js, plasma_transformer.js).
     */
    private static void starMatterSteel() {
        add("star_matter_plasma_steel", b -> b
                .ingot().fluid().plasma()
                .color(0xdff4ff).iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE)
                .formula("(Fe)(StM)"));
    }

    /**
     * Redstone etching (TerraFirmaGreg's idea): the circuit-board etchant that replaces GT's sodium persulfate in the
     * "persulfate" board recipes. Redstone dissolved in nitric acid, turned into the chloride with salt, then bound to
     * p-toluenesulfonic acid (toluene + thionyl chloride + sulfuric acid). Recipes: circuit_etching.js
     */
    private static void circuitEtching() {
        dust("redstone_nitrate", 0xa6080d, "Rs(NO3)2");  // redstone dissolved in nitric acid, crystallised
        dust("sodium_nitrate", 0xcbf7ff, "NaNO3");  // the salt-swap by-product, back to nitric acid
        liquid("redstone_chloride", 0xb02a2a, "RsCl2");
        add("p_toluenesulfonic_acid", b -> b.liquid(new FluidBuilder().attribute(FluidAttributes.ACID))
                .color(0x872b0b).formula("CH3C6H4SO3H"));
        liquid("redstone_tri_p_toluenesulfonate", 0xa6080d, "Rs(CH3C6H4SO3)3");
    }

    /**
     * Soldering alloys: the pack's own solders beyond GT's tin and soldering alloy. Recipes: solders.js (production),
     * circuits_ashfall.js (HV-UV full replacement + wetware), plasma_soldering (UHV atomic soldering in the Orbital Array
     * Mk2). Spec: docs/solders.md
     * <pre>
     *   high_grade_solder  HV-UV circuits, replaces soldering alloy (tin stays as budget option)
     *   living_solder      UV wetware + neuron circuits, grown sterile from stem cells (bio-chain)
     *   plasma_solder      UHV+ atomic soldering, condensed from quark-gluon plasma + quantanium
     * </pre>
     */
    private static void solders() {
        // High-grade lead-free solder: SAC-InBi (tin-silver-copper-indium-bismuth family, simplified to
        // Sn9Bi1In1Ag1). Mixed at MV (one tier below its first users, the HV circuits), melted in the EBF at HV
        // like the MV circuit alloys (one tier above the mixer). GT derives the EBF recipe, parts and
        // decomposition from the components + blast property; the mixer recipe is in circuits_ashfall.js.
        add("high_grade_solder", b -> b
                .ingot().fluid()
                .color(0xd8dee8).iconSet(SOLDER)
                .components(GTMaterials.Tin, 9, GTMaterials.Bismuth, 1, GTMaterials.Indium, 1,
                        GTMaterials.Silver, 1)
                .blastTemp(1500, GasTier.LOW, GTValues.VA[GTValues.HV], 500)
                .formula("(Sn9BiInAg)"));

        // Living solder: a conductive bio-hydrogel (silver nanowires in a crosslinked protein matrix, kept alive in
        // sterilized growth medium). No components and no blast property, so GT adds no electrolyzer, centrifuge or
        // EBF shortcut past the sterile bio-chain (solders.js): stem cells + sterilized growth medium + mutagen,
        // incubated sterile at UV. Used as the fluid in all wetware / neuron circuit assembler recipes.
        add("living_solder", b -> b
                .liquid()
                .color(0x6fe8a8)
                .formula("Ag(C2H5NO2)(H2O)"));

        // Plasma solder: quark-stabilised metallic plasma for atomic-level soldering (ion-by-ion deposition, no
        // reflow). Dust + ingot + fluid, no components and no blast property, so GT adds no mixer/EBF shortcut: the
        // dust is condensed in the Particle Accelerator's quark synthesis from QGP traps + quantanium (solders.js)
        // and melts to the fluid in GT's own extractor (dust -> fluid), which is what the plasma_soldering recipe
        // type in the Orbital Lithography Array Mk2 consumes (extended pattern, in orbit).
        add("plasma_solder", b -> b
                .dust().ingot().fluid()
                .color(0xb47cff)
                .formula("(Qc)(Qn)(Ed*)"));
    }

    /**
     * Quantanium: the ore that unlocks UHV. A metal of the Asteroid Field and nothing else: it has no GT vein anywhere
     * else, no other source, and no recipe takes it yet (the UHV hulls and circuits that will need it come
     * separately). Furnace-smeltable, so the gate is finding the ore, not a coil tier. The vein: vein_field.js.
     * Spec: docs/quantanium.md
     */
    private static void quantanium() {
        // Crushing gives two crushed ores per raw ore. Byproducts: the high-tech
        // metals the ore grew with (all obtainable elsewhere already). The formula
        // uses real element symbols in brannerite's substitution notation.
        add("quantanium", b -> b
                .ingot().fluid().dust().ore(2, 1)
                .color(0x9d4edd).secondaryColor(0x3c096c)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Ti,Nb)2O3")
                .oreByproducts(GTMaterials.Titanium, GTMaterials.Trinium, GTMaterials.Niobium));
    }

    /**
     * Ceresite and Ceranium: the board metal of the Pico circuits. Ceresite is a niobium-tungsten oxide ore of the Ceres
     * belt and nothing else (a dike vein in ashfall_asteroid, vein_ceres.js: the Space Elevator's Mk-IV drone brings it home,
     * or a prospector with a rocket does). Ceranium is what it becomes with UV-tier metals in the mixer; GT melts the
     * dust in the EBF from the blast property. Formulas only (no components), so GT adds no electrolyzer or centrifuge
     * shortcut past the ore chain. Recipes: ceranium.js. Spec: docs/ceranium.md
     */
    private static void ceranium() {
        add("ceresite", b -> b
                .dust().ore(2, 1)
                .color(0x6e8f86).secondaryColor(0x24403a)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Nb,W)2Ce3O8")
                .oreByproducts(GTMaterials.Niobium, GTMaterials.Tungsten, GTMaterials.Titanium));

        // the board alloy: plates are the laminate, foil and fine wire the traces of the Pico board
        add("ceranium", b -> b
                .ingot().fluid()
                .color(0x9fd6c4).secondaryColor(0x2f6f62)
                .iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL, MaterialFlags.GENERATE_FINE_WIRE)
                .blastTemp(9000, GasTier.HIGH, GTValues.VA[GTValues.UV], 1800)
                .formula("(Cs3Nb2Tt)"));
    }

    /**
     * Ceraquadalloy: the metal of the Orbital Array Mk2's structure casings (docs/orbital-casings.md). Trinaquadalloy hardened with
     * Ceranium, Quantanium and neutronium, so every ore of the asteroid belt and the satellite's neutronium go into the
     * tower. Mixed at UHV (orbital_casings.js), melted by GT's EBF from the blast property (10800 K, UHV).
     */
    private static void orbitalStructureAlloy() {
        add("ceraquadalloy", b -> b
                .ingot().fluid()
                .color(0x6f8fa6).secondaryColor(0x1f3a4d)
                .iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FRAME, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_BOLT_SCREW)
                .blastTemp(10800, GasTier.HIGHEST, GTValues.VA[GTValues.UHV], 2400)
                .formula("(Tq4Cn2QcNt)"));
    }

    /**
     * Motor parts: Reinforced Titanium Niobium Alloy, the metal of the industrial housings, blended 1:1 out of GT's
     * niobium-titanium superconductor alloy and HSLA structural steel and melted in the EBF. The mixer recipe is in
     * motors.js; GT derives the EBF melt, the parts and the decomposition from the components, the blast property
     * and the flags. Plus the fine-wire flag on the tier metals whose motor windings need it: steel, aluminium,
     * tungsten steel, osmiridium and tritanium already have it (like naquadah alloy), stainless steel, titanium,
     * HSSS and neutronium get it here, so every tier's stator winds {@code fine_<metal>_wire}. Plus the ring flag
     * where a tier metal lacks it (aluminium, HSSS, osmiridium and tritanium have rings already): every tier's
     * housing bolts shut with its own screws and rings in the Energizing Orb (orb_recipes.js).
     * Recipes: motors.js, orb_recipes.js.
     */
    private static void motorParts() {
        // 1:1 of the LuV superconductor wire alloy and the HV structural steel: tougher than either, still
        // EBF-meltable. Plate, rod, frame, bolts/screws and rings for the two industrial housings (orb_recipes.js).
        add("reinforced_titanium_niobium_alloy", b -> b
                .ingot().fluid()
                .color(0x8a94c8).iconSet(MaterialIconSet.METALLIC)
                .components(GTMaterials.NiobiumTitanium, 1, GTMaterials.HSLASteel, 1)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_FRAME,
                        MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_RING)
                .blastTemp(3000, GasTier.MID, GTValues.VA[GTValues.EV], 800)
                .formula("(NbTi)(HSLA)"));
    }

    /**
     * The Water Filtration Plant's waste: spent filter cake, the carbonaceous sludge every cleaning
     * run cakes out (docs/water-filtration.md). It burns like coal (startup/AshfallFuels sets
     * its furnace burn time to 1600), so the cake is fuel or trash, never a dead end.
     */
    private static void waterFiltration() {
        add("filter_cake", b -> b.dust(2, 1600).iconSet(MaterialIconSet.ROUGH).color(0x4a3b28).formula("(C)(H2O)"));
    }
    /**
     * A GT element that may be a bare name without items (zirconium's case): dust, ingot and an EBF melt are added when
     * it has none, so the alloys below can take its dust. Its chemistry is in alloys_ashfall.js.
     */
    private static Material ensureMetal(String name, int kelvin, GasTier gas, int eut, int ticks) {
        Material element = lookup(name);
        if (!element.hasProperty(PropertyKey.DUST)) {
            element.setProperty(PropertyKey.DUST, new DustProperty());
        }
        if (!element.hasProperty(PropertyKey.INGOT)) {
            element.setProperty(PropertyKey.INGOT, new IngotProperty());
        }
        if (!element.hasProperty(PropertyKey.BLAST)) {
            element.setProperty(PropertyKey.BLAST, new BlastProperty(kelvin, gas, eut, ticks, eut, 200));
        }
        return element;
    }

    /**
     * The 15 alloys Janne picked from docs/alloys/alloy-proposals.md (2026-10-16), their ores and chemistry. Formulas
     * only (no components) on every alloy: GT adds no electrolyzer or centrifuge shortcut past the process chains. The
     * mixers, the Rhenium / Hafnium / Chronium chains and the hearth and forge casts are in alloys_ashfall.js; the
     * Chronite vein in vein_ceres.js; the chronite void miner circuit in miner.js. Spec: docs/alloys.md
     * <pre>
     *   EBF (blast property)   duralumin monel vanadium_spring_steel cupro_beryllium wolfram_invar rheniloy albeme
     *                          cobalt_molybdenum_supersteel titanium_aluminide hafnitinol
     *   Sanguinite Hearth      chronium_alloy triniar   (no blast property: the hearth's own type melts them)
     *   Plasma Forge           stellarium pulsium       (no blast property)
     *   dust only              zincarry (a cell paste)
     * </pre>
     */
    private static void alloys() {
        // the two elements the chains make: bare names in GT until now
        // ---- rhenium: the flue dust of molybdenite roasting ----
        roughDust("rhenium_heptoxide", 0xd9c36a, "Re2O7");
        dust("ammonium_perrhenate", 0xf0eee0, "NH4ReO4");
        roughDust("rhenium_nickel_master_alloy", 0x7a8590, "Ni3Re");

        // Rhenium-127: what the Particle Accelerator's ion collision makes of molten tungsten (its molten fluid is the
        // second collision's input, which makes osmium plasma). GT's rhenium icon set, a slight blue tint on its colour.
        // Recipes: particle_accelerator.js
        add("rhenium_127", b -> b
                .ingot().liquid(3459)
                .color(0xb4c9f0).secondaryColor(0x2b3a66)
                .iconSet(MaterialIconSet.SHINY)
                .formula("127Re"));

        // Intridium: what the Particle Accelerator's ion collision makes of molten iridium (a cell of it, like the osmium
        // chain). The Neutron Irradiation recipe dopes neutronium wafers with it into Optically Reflective Wafers.
        // Recipes: particle_accelerator.js
        add("intridium", b -> b
                .ingot().liquid(2719)
                .color(0x6fd2e0).secondaryColor(0x1e4a78)
                .iconSet(MaterialIconSet.SHINY)
                .formula("Ir*"));

        // ---- chronite and chronium: a rare-earth pyrochlore of Ceres, split in a leach and a calcium reduction ----
        add("chronite", b -> b
                .dust().ore(2, 1)
                .color(0x4fb59f).secondaryColor(0x1d4a40)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Tm,Yb)2(Nb,Ti)2O7")
                .oreByproducts(GTMaterials.Niobium, GTMaterials.Titanium, GTMaterials.Tungsten));
        liquid("rare_earth_sulfate_solution", 0xd8c8e8, "(Tm,Yb)2(SO4)3(H2O)");
        roughDust("rare_earth_carbonate", 0xe6dcef, "(Tm,Yb)2(CO3)3");
        roughDust("chronite_oxide_mix", 0xcfe8de, "(Tm,Yb)2O3");
        add("chronium", b -> b
                .ingot().fluid()
                .color(0x7be0cc).secondaryColor(0x2a6c5e)
                .iconSet(MaterialIconSet.METALLIC)
                .blastTemp(1900, GasTier.MID, GTValues.VA[GTValues.EV], 700)
                .formula("(Tm,Yb)"));

        // ---- stellarite and neutronite shard: ores of the exotic asteroid (no vein: the Space Elevator brings them) ----
        add("stellarite", b -> b
                .dust().ore(2, 1)
                .color(0xffd47a).secondaryColor(0x8a5a10)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Fe,Ir,Ti)3O4")
                .oreByproducts(GTMaterials.Iron, GTMaterials.Iridium, GTMaterials.Titanium));
        add("neutronite_shard", b -> b
                .dust().ore(2, 1)
                .color(0xcfd4ff).secondaryColor(0x4a4f80)
                .iconSet(MaterialIconSet.SHINY)
                .formula("(Nt)(Nq)")
                .oreByproducts(GTMaterials.Naquadria, GTMaterials.Trinium, GTMaterials.Osmium));

        // ---- the EBF alloys (mixed in alloys_ashfall.js, melted by GT's EBF recipe from the blast property) ----
        ebfAlloy("duralumin", 0xc9d1dc, "(Al9CuMg)", 1200, GasTier.LOW, GTValues.VA[GTValues.HV], 500,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD);
        ebfAlloy("monel", 0x9aa4a0, "(Ni2Cu)", 1750, GasTier.LOW, GTValues.VA[GTValues.HV], 600,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD);
        ebfAlloy("vanadium_spring_steel", 0x6e7686, "(Fe8VCr)", 1900, GasTier.LOW, GTValues.VA[GTValues.HV], 700,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_SPRING);
        ebfAlloy("cupro_beryllium", 0xc87a4a, "(Cu24Be)", 1500, GasTier.MID, GTValues.VA[GTValues.HV], 600,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FINE_WIRE);
        ebfAlloy("wolfram_invar", 0x8b8f96, "((Fe2Ni)6W)", 2300, GasTier.MID, GTValues.VA[GTValues.EV], 800,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FRAME);
        // the single-crystal blade alloy: the strongest rotor of the pack (power 280, efficiency 200, 7,200 durability)
        add("rheniloy", b -> b
                .ingot().fluid()
                .color(0x4f6070).iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROTOR, MaterialFlags.GENERATE_ROD)
                .rotorStats(280, 200, 7.0f, 7200)
                .blastTemp(3000, GasTier.MID, GTValues.VA[GTValues.EV], 1200)
                .formula("(Ni6Re2TaW)"));
        ebfAlloy("albeme", 0x9fd0c9, "(Al3Be2)", 1800, GasTier.MID, GTValues.VA[GTValues.EV], 700,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FRAME);
        ebfAlloy("cobalt_molybdenum_supersteel", 0x5c6cae, "(Fe8Co2Mo)", 2600, GasTier.MID, GTValues.VA[GTValues.EV],
                900, MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_GEAR,
                MaterialFlags.GENERATE_BOLT_SCREW);
        // light and hot-strong: a fast rotor that wears quickly (power 225, efficiency 185, 3,000 durability)
        add("titanium_aluminide", b -> b
                .ingot().fluid()
                .color(0xb8c2d0).iconSet(MaterialIconSet.METALLIC)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROTOR)
                .rotorStats(225, 185, 5.5f, 3000)
                .blastTemp(3200, GasTier.HIGH, GTValues.VA[GTValues.IV], 1100)
                .formula("(TiAl)"));
        ebfAlloy("hafnitinol", 0x7ad0c8, "(Ni4Ti4Hf)", 3500, GasTier.HIGH, GTValues.VA[GTValues.IV], 1200,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FINE_WIRE);

        // the cell paste: dust only (no ingot, no parts)
        add("zincarry", b -> b.dust().color(0xc9c9d6).iconSet(MaterialIconSet.DULL).formula("(Zn4AgHg)"));

        // ---- the hearth and forge alloys: no blast property, so the EBF cannot melt them (see uhv_superconductor.js) ----
        add("chronium_alloy", b -> b
                .ingot().fluid()
                .color(0x6cf0d8).secondaryColor(0x1f6a5c)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_FOIL)
                .formula("(Cs3Nb2Tt)(Tm,Yb)"));
        add("triniar", b -> b
                .ingot().fluid()
                .color(0x7ae0ff).secondaryColor(0x1a5a74)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_ROD, MaterialFlags.GENERATE_FRAME)
                .formula("(Tr5St2Nq)"));
        add("stellarium", b -> b
                .ingot().fluid()
                .color(0xffd47a).secondaryColor(0x9a6a10)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FRAME, MaterialFlags.GENERATE_ROD)
                .formula("(Fe5St2Qn)"));
        add("pulsium", b -> b
                .ingot().fluid()
                .color(0xe0ecff).secondaryColor(0x5a6aa0)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FRAME, MaterialFlags.GENERATE_RING)
                .formula("(St4Nt2StM)"));

        ebfAlloy("xps_alloy", 0xb8b0a0, "(SiO2)(SiO2)", 1200, GasTier.LOW, GTValues.VA[GTValues.LV], 400,
                MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL, MaterialFlags.GENERATE_FINE_WIRE);
    }

    /**
     * The superalloys (2026-10-18): Inconel 625, 718 and 738, Havar, Stellite 1 and 12 are new; Kovar (the circuit
     * pins, electronicsMetallurgy()) and GT's Hastelloy C-276 (GCYM) get the same parts and a look of their own.
     * Every one has plate, double plate, dense plate, fine wire, screw (and the rod, ring, foil these need) and a
     * turbine rotor with stats of its own. Mixes: alloys_ashfall.js; EBF recipes come from the blast property. Spec:
     * docs/superalloys.md
     * <pre>
     *                     K      gas   EBF    rotor (power, efficiency, damage, durability)
     *   kovar            1720   LOW   MV     110 120 2.5   600
     *   havar            2900   MID   HV     150 125 3.5  1800
     *   stellite_1       3100   MID   HV     160 120 4.0  3200
     *   inconel_625      3300   MID   HV     170 150 4.0  2400
     *   stellite_12      3400   MID   EV     175 140 4.5  4200
     *   inconel_718      3600   HIGH  EV     200 165 5.0  3600
     *   hastelloy c-276  3800   HIGH  EV     190 175 4.5  5000 (GT's blast property, kept)
     *   inconel_738      4200   HIGH  IV     260 190 6.5  5600
     * </pre>
     */
    private static void superalloys() {
        // GT's Hastelloy C-276: its blast property, recipes and red stay; it gets the parts and a rotor
        // Ni 60 / Cr 20 / Mo 10 / Fe 5 / Nb 5 (625: Ni 58+, Cr 20-23, Mo 8-10, Nb 3.2-4.2, Fe <= 5)
        superalloy("inconel_625", 0x5f7a85, 0x23363f, INCONEL_625, "Ni12Cr4Mo2FeNb", 3300, GasTier.MID,
                GTValues.HV, 1000, 170, 150, 4.0f, 2400);
        // Ni 50 / Cr 20 / Fe 20 / Nb 5 / Mo 5 (718: Ni 50-55, Cr 17-21, Fe balance 18, Nb 5, Mo 3)
        superalloy("inconel_718", 0x8a6f58, 0x3e2c20, INCONEL_718, "Ni10Cr4Fe4NbMo", 3600, GasTier.HIGH,
                GTValues.EV, 1200, 200, 165, 5.0f, 3600);
        // Ni 60 / Cr 15 / Co 10 / Al, Ti, W 5 each (738: Ni 61, Cr 16, Co 8.5, Al 3.4, Ti 3.4, W 2.6)
        superalloy("inconel_738", 0x3a3f4a, 0xc2562a, INCONEL_738, "Ni12Cr3Co2AlTiW", 4200, GasTier.HIGH,
                GTValues.IV, 1400, 260, 190, 6.5f, 5600);
        // Co 40 / Cr 20 / Ni 15 / Fe 15 / W 10 (Havar: Co 42, Cr 20, Ni 13, Fe 18, W 2.8, Mo 2)
        superalloy("havar", 0xc79a3c, 0x5c3a12, HAVAR, "Co8Cr4Ni3Fe3W2", 2900, GasTier.MID,
                GTValues.HV, 800, 150, 125, 3.5f, 1800);
        // Co 50 / Cr 30 / W 15 / C 5 (Stellite 1: Co balance 50, Cr 31, W 12.5, C 2.5)
        superalloy("stellite_1", 0xdfe6f2, 0x7c88a0, STELLITE_1, "Co10Cr6W3C", 3100, GasTier.MID,
                GTValues.HV, 900, 160, 120, 4.0f, 3200);
        // Co 55 / Cr 30 / W 10 / C 5 (Stellite 12: Co balance 56, Cr 30, W 8.5, C 1.4)
        superalloy("stellite_12", 0x3f6fb0, 0x16294a, STELLITE_12, "Co11Cr6W2C", 3400, GasTier.MID,
                GTValues.EV, 1000, 175, 140, 4.5f, 4200);
    }

    /** A superalloy: ingot and fluid, every part the pack asks of it, a rotor, and the blast property that makes GT melt its dust. */
    private static MaterialRegistryEntry superalloy(String id, int color, int secondary, Holder<MaterialIconSet> look, String formula,
            int kelvin, GasTier gas, int tier, int ticks, int power, int efficiency, float damage, int durability) {
        return add(id, b -> b
                .ingot().fluid()
                .color(color).secondaryColor(secondary).iconSet(look)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_DENSE, MaterialFlags.GENERATE_ROD,
                        MaterialFlags.GENERATE_RING, MaterialFlags.GENERATE_BOLT_SCREW, MaterialFlags.GENERATE_FOIL,
                        MaterialFlags.GENERATE_FINE_WIRE, MaterialFlags.GENERATE_ROTOR)
                .rotorStats(power, efficiency, damage, durability)
                .blastTemp(kelvin, gas, GTValues.VA[tier], ticks)
                .formula(formula));
    }

    /**
     * Lapis Butene-II-Sulfonate, the pack's "iron(III) chloride from lapis" (lapis_sulfonate.js, docs/lapis-sulfonate.md):
     * the lapis is leached in sulfuric acid, its sulfide burns to SO2 and over vanadium pentoxide to SO3, the SO3 sulfonates
     * butene, and the sulfonic acid is exchanged against the lapis liquor. Own animated texture
     * (tools/textures/lapis_sulfonate.py): lapis blue with drifting pyrite flecks.
     */
    private static void lapisSulfonate() {
        liquid("lapis_leach_liquor", 0x7a8fc4, "Na2SO4(Al2(SO4)3)(H2O)");
        roughDust("vanadium_pentoxide", 0xd9a21b, "V2O5");
        liquid("butene_sulfonic_acid", 0xe3dba8, "C4H7SO3H");
        add("lapis_butene_ii_sulfonate", b -> b.liquid(ownLiquid()).color(0x2a4aa8).formula("Na(C4H7SO3)"));
    }

    /**
     * Drilling Fluid, the water-based mud (drilling_fluid.js, docs/drilling-fluid.md): softened water, sodium-activated
     * bentonite slurry, and carboxymethyl cellulose made from wood pulp and chloroacetic acid. Plain tinted liquids.
     */
    private static void drillingMud() {
        liquid("softened_water", 0x9fd0ea, "H2O(Na+)");
        liquid("sodium_bentonite_slurry", 0x8a7a5c, "Na(Al,Mg)2Si4O10(OH)2(H2O)");
        liquid("alkali_cellulose", 0xd9d2b0, "(C6H9O4ONa)n");
        liquid("chloroacetic_acid", 0xc9e0c0, "ClCH2COOH");
        liquid("cmc_solution", 0xe8e2c8, "(C6H7O2(OH)2OCH2COONa)n");
    }

    /**
     * PCB Coolant, an askarel: polychlorinated biphenyl thinned with trichlorobenzene, dried over calcium chloride and
     * stabilised with an epoxide that mops up HCl (pcb_coolant.js, docs/pcb-coolant.md).
     */
    private static void askarel() {
        liquid("dichlorobiphenyl", 0xd8da6a, "(C6H4Cl)2");
        liquid("trichlorobenzene", 0xb9c46a, "C6H3Cl3");
        liquid("askarel", 0xc4c850, "(C6H4Cl)2(C6H3Cl3)(H2O)");
        liquid("dry_askarel", 0xd2d65c, "(C6H4Cl)2(C6H3Cl3)");
    }

    /**
     * Chemical reduction (TerraFirmaGreg's hydrogen route): tungsten is no longer a one-step electrolysis of tungstic
     * acid. The acid is calcined to the trioxide, which hydrogen reduces to the metal. Recipes: chemical_reduction.js.
     * Spec: docs/chemical-reduction.md
     */
    private static void chemicalReduction() {
        dust("tungsten_trioxide", 0xd9cc3c, "WO3");
    }

    /**
     * Annealed Bronze: bronze softened in a nitrogen atmosphere like GT's annealed copper (annealed_bronze.js); plate and
     * foil, the foil is what the pack asks of it.
     */
    private static void annealedBronze() {
        add("annealed_bronze", b -> b
                .ingot().fluid()
                .color(0xd9923a).secondaryColor(0x7a4a14)
                .iconSet(MaterialIconSet.SHINY)
                .flags(MaterialFlags.GENERATE_PLATE, MaterialFlags.GENERATE_FOIL)
                .formula("Cu3Sn"));
    }

    /** An EBF alloy: formula only, plus the blast property that makes GT melt its dust. */
    private static MaterialRegistryEntry ebfAlloy(String id, int color, String formula, int kelvin, GasTier gas, int eut, int ticks,
            MaterialFlag... flags) {
        return add(id, b -> b
                .ingot().fluid()
                .color(color).iconSet(MaterialIconSet.METALLIC)
                .flags(flags)
                .blastTemp(kelvin, gas, eut, ticks)
                .formula(formula));
    }
}
