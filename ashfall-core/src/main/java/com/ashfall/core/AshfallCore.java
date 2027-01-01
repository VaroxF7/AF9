package com.ashfall.core;

import com.ashfall.core.common.AshfallSounds;
import com.ashfall.core.common.OxygenatedCondition;
import com.ashfall.core.registry.AshfallBlocks;
import com.ashfall.core.registry.AshfallDimensionMarkers;
import com.ashfall.core.registry.AshfallItems;
import com.ashfall.core.registry.AshfallMaterials;
import com.ashfall.core.registry.AshfallRegistrate;
import com.ashfall.core.compat.powah.OrbMk2;
import com.ashfall.core.registry.AshfallTabs;
import com.ashfall.core.registry.OldIds;
import com.ashfall.core.registry.AshfallTagPrefixes;
import com.ashfall.core.ai.MobTweaks;
import com.ashfall.core.compat.MergedMods;
import com.ashfall.core.snow.SnowUnderTrees;
import com.ashfall.core.space.AshfallSpace;
import com.ashfall.core.staged.StagedCovers;
import com.ashfall.core.startup.AshfallRecipeTypes;

import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.ashfall.core.startup.RecipeInfo;
import com.ashfall.core.startup.machines.LargeChemicalReactor;
import com.ashfall.core.machine.QuantumLink;
import com.ashfall.core.pattern.AshfallFilters;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Ashfall Core: the Ashfall modpack's own content on top of Ashfall GT. Blocks, items and materials
 * ({@code com.ashfall.core.registry}), recipe types and machines ({@code com.ashfall.core.startup}), the machines'
 * behaviour and screens, and the recipes ({@code com.ashfall.core.recipes}). Settings: {@link AshfallConfig}.
 * <p>
 * Everything under {@code ashfall:} was {@code af9:} on 1.20.1; worlds and recipes that still say so are understood
 * ({@link com.ashfall.core.registry.OldIds}).
 */
@Mod(AshfallCore.MOD_ID)
public class AshfallCore {

    public static final String MOD_ID = "ashfall";
    public static final Logger LOGGER = LogManager.getLogger();
    /** GregTech's registrate for this mod's own ids. What lives under {@code gtceu:} goes through {@link AshfallRegistrate#GT}. */
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID, false);

    public AshfallCore(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.LOCAL, AshfallConfig.SPEC);

        AshfallSounds.register(modBus);
        AshfallTagPrefixes.init();
        AshfallMaterials.register();
        modBus.addListener(AshfallMaterials::modify);
        AshfallRecipeTypes.register();
        com.ashfall.core.startup.AshfallMachineList.register();
        OxygenatedCondition.init();
        StagedCovers.init();
        AshfallBlocks.register(modBus);
        AshfallItems.register(modBus);
        com.ashfall.core.dynamic.DynLoot.register(modBus);
        AshfallDimensionMarkers.register(modBus);
        AshfallSpace.register(modBus);
        AshfallTabs.register(modBus);
        if (ModList.get().isLoaded("powah")) OrbMk2.register(modBus);
        OldIds.register(modBus);
        SnowUnderTrees.register(modBus);
        MobTweaks.init();
        MergedMods.logLeftovers();
        // before any machine is created
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            RecipeInfo.install();
            QuantumLink.install();
            AshfallFilters.register();
        }));
        // after every registry is filled: the Large Chemical Reactor's structure
        modBus.addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(LargeChemicalReactor::postInit));

        REGISTRATE.registerEventListeners(modBus);
        AshfallRegistrate.GT.registerEventListeners(modBus);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
