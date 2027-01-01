package com.dtteam.dtbop;

import com.dtteam.dynamictrees.api.registry.Registry;
import com.dtteam.dynamictrees.block.leaves.LeavesProperties;
import com.dtteam.dynamictrees.block.soil.SoilProperties;
import com.dtteam.dynamictrees.data.GatherDataHelper;
import com.dtteam.dynamictrees.registry.NeoForgeRegistryHandler;
import com.dtteam.dynamictrees.treepack.Resources;
import com.dtteam.dynamictrees.tree.family.Family;
import com.dtteam.dynamictrees.tree.species.Species;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import com.dtteam.dynamictreesplus.data.DTPDataGenerators;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.util.ArrayList;
import java.util.List;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(DynamicTreesBOP.MOD_ID)
public class DynamicTreesBOP {
    public static final String MOD_ID = "dtbop";

    public DynamicTreesBOP(IEventBus eventBus, ModContainer container) {
        eventBus.addListener(this::commonSetup);
        eventBus.addListener(this::gatherClientData);

        if (ModList.get().isLoaded("dynamictreesplus")){
            eventBus.register(DTBOPPlusRegistries.class);
        }

        NeoForgeRegistryHandler.setup(MOD_ID, eventBus);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        DTBOPRegistries.setup();
    }

    private void gatherClientData(final GatherDataEvent.Client event) {
        // only the mods named by --mod get this event, so Dynamic Trees does not load the tree data for us
        Resources.MANAGER.gatherData();
        List<Registry<?>> registries = new ArrayList<>(List.of(
                SoilProperties.REGISTRY,
                Family.REGISTRY,
                Species.REGISTRY,
                LeavesProperties.REGISTRY
        ));
        if (ModList.get().isLoaded("dynamictreesplus")) {
            registries.add(CapProperties.REGISTRY);
            DTPDataGenerators.register(); // the generators of the mushroom caps
        }
        GatherDataHelper.gatherClientData(MOD_ID, event, registries.toArray(Registry<?>[]::new));
    }

    public static Identifier location (String name){
        return Identifier.fromNamespaceAndPath(MOD_ID, name);
    }

}
