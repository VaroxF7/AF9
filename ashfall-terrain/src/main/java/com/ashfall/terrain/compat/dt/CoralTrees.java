package com.ashfall.terrain.compat.dt;

import com.dtteam.dynamictrees.registry.NeoForgeRegistryHandler;
import com.dtteam.dynamictrees.event.TypeRegistryEvent;
import com.dtteam.dynamictrees.block.soil.SoilHelper;
import com.dtteam.dynamictrees.tree.family.Family;
import com.dtteam.dynamictrees.tree.species.Species;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Terra's corals as an add-on to Dynamic Trees (MIT, by the Dynamic Trees team; only its API is used). Families, species and the reef soil are the data files in
 * {@code trees/ashfall_terrain}. Nothing outside this package names a class of the mod, and this package is only loaded when the mod is installed.
 */
public final class CoralTrees {

    private CoralTrees() {}

    /** From the mod constructor, before Dynamic Trees reads its tree packs. */
    public static void register(IEventBus modBus) {
        NeoForgeRegistryHandler.setup("ashfall_terrain", modBus);
        modBus.register(CoralTrees.class);
    }

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public static void types(TypeRegistryEvent<?> event) {
        // the one event comes for every registry of Dynamic Trees: only their own type tells them apart
        if (event.isEntryOfType(Family.class)) familyTypes((TypeRegistryEvent<Family>) event);
        if (event.isEntryOfType(Species.class)) speciesTypes((TypeRegistryEvent<Species>) event);
    }

    private static void familyTypes(TypeRegistryEvent<Family> event) {
        SoilHelper.createNewAdjective(CoralSpecies.SOIL); // here and not in the mod constructor, where the add-ons run side by side
        event.registerType(Identifier.fromNamespaceAndPath("ashfall_terrain", "coral"), CoralFamily.TYPE);
    }

    private static void speciesTypes(TypeRegistryEvent<Species> event) {
        event.registerType(Identifier.fromNamespaceAndPath("ashfall_terrain", "coral"), CoralSpecies.TYPE);
    }

    /** Sets a coral of a species ("staghorn", "rose", ...) with its foot at a block, full grown or as a twig that grows. */
    public static boolean plant(LevelAccessor level, long seed, BlockPos foot, String coral, boolean grown) {
        return Species.REGISTRY.get(Identifier.fromNamespaceAndPath("ashfall_terrain", coral + "_coral")) instanceof CoralSpecies species && species.plant(level, seed, foot, grown);
    }
}
