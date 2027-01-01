package com.ashfall.core;

import com.ashfall.core.ai.MobTweaks;
import com.ashfall.core.blast.BouleMelting;
import com.ashfall.core.client.AshfallClient;
import com.ashfall.core.common.AshfallSounds;
import com.ashfall.core.compat.xei.StagedRecipeUI;
import com.ashfall.core.common.OxygenatedCondition;
import com.ashfall.core.compat.MergedMods;
import com.ashfall.core.compat.adastra.AdAstraCompat;
import com.ashfall.core.compat.adastra.logistics.AdAstraLogistics;
import com.ashfall.core.compat.adastra.logistics.client.AdAstraLogisticsClient;
import com.ashfall.core.machine.MEResonanceFabricatorMachine;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;
import com.gregtechceu.gtceu.common.data.GCYMRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.ashfall.core.compat.powah.OrbMk2;
import com.ashfall.core.compat.powah.client.OrbMk2Client;
import com.ashfall.core.compat.extremereactors.ExtremeReactorsCompat;
import com.ashfall.core.elevator.SpaceMissionMachine;
import com.ashfall.core.fab.FabModes;
import com.ashfall.core.fab.SpoolingMode;
import com.ashfall.core.fab.FabRecipeInfo;
import com.ashfall.core.machine.FiltrationPlantMachine;
import com.ashfall.core.machine.ParticleAcceleratorMachine;
import com.ashfall.core.machine.PhotolithographyLineMachine;
import com.ashfall.core.machine.PlasmaForgeRecipeUI;
import com.ashfall.core.machine.SanguiniteHearthRecipeUI;
import com.ashfall.core.machine.StagedAssemblyMachine;
import com.ashfall.core.machine.VoidMinerMachine;
import com.ashfall.core.network.AshfallNetwork;
import com.ashfall.core.pattern.AshfallFilters;
import com.ashfall.core.registry.AshfallBlocks;
import com.ashfall.core.registry.AshfallDimensionMarkers;
import com.ashfall.core.registry.AshfallItems;
import com.ashfall.core.registry.AshfallMaterials;
import com.ashfall.core.registry.AshfallTabs;
import com.ashfall.core.snow.SnowUnderTrees;
import com.ashfall.core.space.AshfallSpace;
import com.ashfall.core.startup.AshfallMachineList;
import com.ashfall.core.startup.AshfallMachines;
import com.ashfall.core.startup.machines.LargeChemicalReactor;
import com.ashfall.core.startup.AshfallRecipeTypes;

import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.neoforged.fml.loading.FMLEnvironment;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Ashfall Core: the Ashfall modpack's own content and its Java-side machine logic.
 * It registers the pack's blocks, items and materials ({@code com.ashfall.core.registry}); machines, recipe types and
 * recipes are defined in KubeJS, and this mod supplies the behaviour KubeJS cannot
 * (consoles, module detection, recipe gating, the lithography vacuum and break roll, wafer and chip contamination,
 * the EBF's Boule Melting mode, the Plascrete Filter Casing as a cleanroom filter, fluids inside running machines, Jade
 * tooltips, the asteroids of the Asteroid Field, the radiation warning). Settings: {@link AshfallConfig}.
 */
@Mod(AshfallCore.MOD_ID)
public class AshfallCore {

    public static final String MOD_ID = "ashfall";
    public static final Logger LOGGER = LogManager.getLogger();
    /** GregTech's registrate for this mod: what is registered through GregTech's builders goes through it. */
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID);

    @SuppressWarnings("removal")
    public AshfallCore() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(this::commonSetup);
        AshfallSounds.register(FMLJavaModLoadingContext.get().getModEventBus());
        REGISTRATE.registerRegistrate();
        // the pack's materials, in GregTech's material phase
        FMLJavaModLoadingContext.get().getModEventBus().addListener(AshfallMaterials::register);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(AshfallMaterials::modify);
        // the pack's plain blocks and items
        AshfallBlocks.register(FMLJavaModLoadingContext.get().getModEventBus());
        AshfallItems.register(FMLJavaModLoadingContext.get().getModEventBus());
        // dynamic recipes: blueprints in dungeon chests (docs/dynamic-recipes.md)
        com.ashfall.core.dynamic.DynLoot.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the cube planets of GregTech's dimension slots (bound to their dimensions in AshfallAddon.initializeAddon)
        AshfallDimensionMarkers.register(FMLJavaModLoadingContext.get().getModEventBus());
        AshfallTabs.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the Asteroid Field's feature
        AshfallSpace.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the recipe condition "in oxygenated air" (the ME Resonance Fabricator's recipes), in GregTech's condition registry
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(RecipeConditionType.class,
                (GTCEuAPI.RegisterEvent<String, RecipeConditionType<?>> event) -> OxygenatedCondition.register(event));
        // Ashfall's recipe types and machines (they were KubeJS startup scripts), in GregTech's own registry events
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(GTRecipeType.class,
                (GTCEuAPI.RegisterEvent<Identifier, GTRecipeType> event) -> AshfallRecipeTypes.register());
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(MachineDefinition.class,
                (GTCEuAPI.RegisterEvent<Identifier, MachineDefinition> event) -> AshfallMachineList.register());
        if (FMLEnvironment.dist == Dist.CLIENT) {
            FMLJavaModLoadingContext.get().getModEventBus().addListener(AshfallMachines::onDynamicResources);
        }
        // after every registry is filled (what the scripts did in StartupEvents.postInit): the Large Chemical Reactor's structure
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(LargeChemicalReactor::postInit));
        // supercritical steam in Extreme Reactors' turbines (only with Extreme Reactors loaded)
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ExtremeReactorsCompat::enqueue);
        // Powah's Energizing Orb takes counted ingredients (the mixins in com.ashfall.core.mixin.powah) and has a Mk2 with a screen
        if (ModList.get().isLoaded("powah")) {
            OrbMk2.register(FMLJavaModLoadingContext.get().getModEventBus());
            if (FMLEnvironment.dist == Dist.CLIENT) OrbMk2Client.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
        // rocket logistics: the Fuel Loader and what is built on it (extends Ad Astra's classes)
        if (ModList.get().isLoaded("ad_astra")) {
            AdAstraLogistics.register(FMLJavaModLoadingContext.get().getModEventBus());
            if (FMLEnvironment.dist == Dist.CLIENT) AdAstraLogisticsClient.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
        // snow below trees and cheaper mobs: small mods that became part of Ashfall Core (MergedMods)
        SnowUnderTrees.register(FMLJavaModLoadingContext.get().getModEventBus());
        MobTweaks.init();
        MergedMods.logLeftovers();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AshfallConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, AshfallClientConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) AshfallClient.init();
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // GT recipe types are registered (by KubeJS) before common setup; touch them on the main thread
        event.enqueueWork(PhotolithographyLineMachine::registerRecipeInfo);
        event.enqueueWork(ParticleAcceleratorMachine::registerRecipeInfo);
        event.enqueueWork(SanguiniteHearthRecipeUI::install);
        event.enqueueWork(PlasmaForgeRecipeUI::install);
        event.enqueueWork(MEResonanceFabricatorMachine::configureRecipeType);
        event.enqueueWork(SpaceMissionMachine::registerRecipeInfo);
        event.enqueueWork(FabRecipeInfo::register);
        // the fab modes: Ashfall's semiconductor chemistry as modes of the normal GT machines (before any machine is created)
        event.enqueueWork(FabModes::install);
        event.enqueueWork(SpoolingMode::install);
        // Boule Melting: second mode of GT's Electric Blast Furnace (before any machine is created)
        event.enqueueWork(BouleMelting::install);
        // Quantum Computer: its time and fluid discount on GT's Assembly Line
        event.enqueueWork(com.ashfall.core.machine.QuantumLink::install);
        // Void Miner, rebuilt: GT's controller block and structure stay, Ashfall takes over the definition
        event.enqueueWork(VoidMinerMachine::install);
        event.enqueueWork(VoidMinerMachine::registerRecipeInfo);
        // Staged Assembly: the staged recipe pages and their JEI / EMI look (the cover registers earlier, in
        // AshfallAddon.registerCovers, while GregTech still accepts covers)
        event.enqueueWork(StagedAssemblyMachine::registerRecipeInfo);
        event.enqueueWork(StagedRecipeUI::install);
        event.enqueueWork(FiltrationPlantMachine::registerRecipeInfo);
        // the Alloy Blast Smelter has no sound of its own and played the fusion reactor's: a furnace roar like the EBF
        event.enqueueWork(() -> GCYMRecipeTypes.ALLOY_BLAST_RECIPES.setSound(GTSoundEntries.FURNACE));
        // the blocks exist now; structures are only checked later
        event.enqueueWork(AshfallFilters::register);
        // the orbital station's magnetic field sets gravity through Ad Astra
        event.enqueueWork(AdAstraCompat::init);
        if (ModList.get().isLoaded("powah")) event.enqueueWork(OrbMk2::verify);
        // the orbital ring's death screen
        event.enqueueWork(AshfallNetwork::register);
    }
}
