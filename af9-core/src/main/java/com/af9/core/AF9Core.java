package com.af9.core;

import com.af9.core.ai.MobTweaks;
import com.af9.core.blast.BouleMelting;
import com.af9.core.client.AF9Client;
import com.af9.core.common.AF9Sounds;
import com.af9.core.compat.xei.StagedRecipeUI;
import com.af9.core.common.OxygenatedCondition;
import com.af9.core.compat.MergedMods;
import com.af9.core.compat.adastra.AdAstraCompat;
import com.af9.core.compat.adastra.logistics.AdAstraLogistics;
import com.af9.core.compat.adastra.logistics.client.AdAstraLogisticsClient;
import com.af9.core.machine.MEResonanceFabricatorMachine;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;
import com.gregtechceu.gtceu.common.data.GCYMRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.af9.core.compat.powah.OrbMk2;
import com.af9.core.compat.powah.client.OrbMk2Client;
import com.af9.core.compat.extremereactors.ExtremeReactorsCompat;
import com.af9.core.elevator.SpaceMissionMachine;
import com.af9.core.fab.FabModes;
import com.af9.core.fab.SpoolingMode;
import com.af9.core.fab.FabRecipeInfo;
import com.af9.core.machine.FiltrationPlantMachine;
import com.af9.core.machine.ParticleAcceleratorMachine;
import com.af9.core.machine.PhotolithographyLineMachine;
import com.af9.core.machine.PlasmaForgeRecipeUI;
import com.af9.core.machine.SanguiniteHearthRecipeUI;
import com.af9.core.machine.StagedAssemblyMachine;
import com.af9.core.machine.VoidMinerMachine;
import com.af9.core.network.AF9Network;
import com.af9.core.pattern.AF9Filters;
import com.af9.core.registry.AF9Blocks;
import com.af9.core.registry.AF9DimensionMarkers;
import com.af9.core.registry.AF9Items;
import com.af9.core.registry.AF9Materials;
import com.af9.core.registry.AF9Tabs;
import com.af9.core.snow.SnowUnderTrees;
import com.af9.core.space.AF9Space;
import com.af9.core.startup.AF9MachineList;
import com.af9.core.startup.AF9Machines;
import com.af9.core.startup.machines.LargeChemicalReactor;
import com.af9.core.startup.AF9RecipeTypes;

import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * AF9 Core: the AF9 modpack's own content and its Java-side machine logic.
 * It registers the pack's blocks, items and materials ({@code com.af9.core.registry}); machines, recipe types and
 * recipes are defined in KubeJS, and this mod supplies the behaviour KubeJS cannot
 * (consoles, module detection, recipe gating, the lithography vacuum and break roll, wafer and chip contamination,
 * the EBF's Boule Melting mode, the Plascrete Filter Casing as a cleanroom filter, fluids inside running machines, Jade
 * tooltips, the asteroids of the Asteroid Field, the radiation warning). Settings: {@link AF9Config}.
 */
@Mod(AF9Core.MOD_ID)
public class AF9Core {

    public static final String MOD_ID = "af9";
    public static final Logger LOGGER = LogManager.getLogger();
    /** GregTech's registrate for this mod: what is registered through GregTech's builders goes through it. */
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID);

    @SuppressWarnings("removal")
    public AF9Core() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(this::commonSetup);
        AF9Sounds.register(FMLJavaModLoadingContext.get().getModEventBus());
        REGISTRATE.registerRegistrate();
        // the pack's materials, in GregTech's material phase
        FMLJavaModLoadingContext.get().getModEventBus().addListener(AF9Materials::register);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(AF9Materials::modify);
        // the pack's plain blocks and items
        AF9Blocks.register(FMLJavaModLoadingContext.get().getModEventBus());
        AF9Items.register(FMLJavaModLoadingContext.get().getModEventBus());
        // dynamic recipes: blueprints in dungeon chests (docs/dynamic-recipes.md)
        com.af9.core.dynamic.DynLoot.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the cube planets of GregTech's dimension slots (bound to their dimensions in AF9Addon.initializeAddon)
        AF9DimensionMarkers.register(FMLJavaModLoadingContext.get().getModEventBus());
        AF9Tabs.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the Asteroid Field's feature
        AF9Space.register(FMLJavaModLoadingContext.get().getModEventBus());
        // the recipe condition "in oxygenated air" (the ME Resonance Fabricator's recipes), in GregTech's condition registry
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(RecipeConditionType.class,
                (GTCEuAPI.RegisterEvent<String, RecipeConditionType<?>> event) -> OxygenatedCondition.register(event));
        // AF9's recipe types and machines (they were KubeJS startup scripts), in GregTech's own registry events
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(GTRecipeType.class,
                (GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) -> AF9RecipeTypes.register());
        FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(MachineDefinition.class,
                (GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) -> AF9MachineList.register());
        if (FMLEnvironment.dist == Dist.CLIENT) {
            FMLJavaModLoadingContext.get().getModEventBus().addListener(AF9Machines::onDynamicResources);
        }
        // after every registry is filled (what the scripts did in StartupEvents.postInit): the Large Chemical Reactor's structure
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(LargeChemicalReactor::postInit));
        // supercritical steam in Extreme Reactors' turbines (only with Extreme Reactors loaded)
        FMLJavaModLoadingContext.get().getModEventBus().addListener(ExtremeReactorsCompat::enqueue);
        // Powah's Energizing Orb takes counted ingredients (the mixins in com.af9.core.mixin.powah) and has a Mk2 with a screen
        if (ModList.get().isLoaded("powah")) {
            OrbMk2.register(FMLJavaModLoadingContext.get().getModEventBus());
            if (FMLEnvironment.dist == Dist.CLIENT) OrbMk2Client.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
        // rocket logistics: the Fuel Loader and what is built on it (extends Ad Astra's classes)
        if (ModList.get().isLoaded("ad_astra")) {
            AdAstraLogistics.register(FMLJavaModLoadingContext.get().getModEventBus());
            if (FMLEnvironment.dist == Dist.CLIENT) AdAstraLogisticsClient.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
        // snow below trees and cheaper mobs: small mods that became part of AF9 Core (MergedMods)
        SnowUnderTrees.register(FMLJavaModLoadingContext.get().getModEventBus());
        MobTweaks.init();
        MergedMods.logLeftovers();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, AF9Config.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, AF9ClientConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) AF9Client.init();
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
        // the fab modes: AF9's semiconductor chemistry as modes of the normal GT machines (before any machine is created)
        event.enqueueWork(FabModes::install);
        event.enqueueWork(SpoolingMode::install);
        // Boule Melting: second mode of GT's Electric Blast Furnace (before any machine is created)
        event.enqueueWork(BouleMelting::install);
        // Quantum Computer: its time and fluid discount on GT's Assembly Line
        event.enqueueWork(com.af9.core.machine.QuantumLink::install);
        // Void Miner, rebuilt: GT's controller block and structure stay, AF9 takes over the definition
        event.enqueueWork(VoidMinerMachine::install);
        event.enqueueWork(VoidMinerMachine::registerRecipeInfo);
        // Staged Assembly: the staged recipe pages and their JEI / EMI look (the cover registers earlier, in
        // AF9Addon.registerCovers, while GregTech still accepts covers)
        event.enqueueWork(StagedAssemblyMachine::registerRecipeInfo);
        event.enqueueWork(StagedRecipeUI::install);
        event.enqueueWork(FiltrationPlantMachine::registerRecipeInfo);
        // the Alloy Blast Smelter has no sound of its own and played the fusion reactor's: a furnace roar like the EBF
        event.enqueueWork(() -> GCYMRecipeTypes.ALLOY_BLAST_RECIPES.setSound(GTSoundEntries.FURNACE));
        // the blocks exist now; structures are only checked later
        event.enqueueWork(AF9Filters::register);
        // the orbital station's magnetic field sets gravity through Ad Astra
        event.enqueueWork(AdAstraCompat::init);
        if (ModList.get().isLoaded("powah")) event.enqueueWork(OrbMk2::verify);
        // the orbital ring's death screen
        event.enqueueWork(AF9Network::register);
    }
}
