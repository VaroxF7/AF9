package com.dtteam.dynamictreesplus;


import com.dtteam.dynamictrees.block.leaves.LeavesProperties;
import com.dtteam.dynamictrees.block.soil.SoilProperties;
import com.dtteam.dynamictrees.data.GatherDataHelper;
import com.dtteam.dynamictreesplus.data.DTPModelProvider;
import com.dtteam.dynamictrees.registry.NeoForgeRegistryHandler;
import com.dtteam.dynamictrees.tree.family.Family;
import com.dtteam.dynamictrees.tree.species.Species;
import com.dtteam.dynamictrees.treepack.Resources;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import com.dtteam.dynamictreesplus.data.DTPDataGenerators;
import com.dtteam.dynamictreesplus.init.DTPConfigs;
import com.dtteam.dynamictreesplus.resources.DTPShapes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.util.List;

@Mod(DynamicTreesPlus.MOD_ID)
public class DynamicTreesPlusNeoForge {

    public DynamicTreesPlusNeoForge(IEventBus modBus, ModContainer modContainer) {
        modBus.addListener(this::gatherData);

        modContainer.registerConfig(ModConfig.Type.SYNCED, DTPConfigs.SERVER_CONFIG);
        modContainer.registerConfig(ModConfig.Type.LOCAL, DTPConfigs.COMMON_CONFIG);

        DTPShapes.setup();

        NeoForgeRegistryHandler.setup(DynamicTreesPlus.MOD_ID, modBus);
    }

    private void gatherData(final GatherDataEvent.Client event) {
        // only the mods named by --mod get this event, so Dynamic Trees does not load the tree data for us
        Resources.MANAGER.gatherData();
        DTPDataGenerators.register();
        // No language file (ours is written by hand) and no sprite source for the thick rings (we ship that texture).
        event.addProvider(output -> new DTPModelProvider(output, List.of(
                SoilProperties.REGISTRY,
                Family.REGISTRY,
                Species.REGISTRY,
                LeavesProperties.REGISTRY,
                CapProperties.REGISTRY
        )));
        GatherDataHelper.gatherTagData(DynamicTreesPlus.MOD_ID, event);
        GatherDataHelper.gatherLootData(DynamicTreesPlus.MOD_ID, event);
    }

}
