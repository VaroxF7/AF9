package novigen.compat.dt;

import com.ferreusveritas.dynamictrees.api.registry.RegistryHandler;
import com.ferreusveritas.dynamictrees.api.registry.TypeRegistryEvent;
import com.ferreusveritas.dynamictrees.block.rooty.SoilHelper;
import com.ferreusveritas.dynamictrees.tree.family.Family;
import com.ferreusveritas.dynamictrees.tree.species.Species;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Novigen's corals as an add-on to Dynamic Trees (MIT, by the Dynamic Trees team; only its API is used). Families, species and the reef soil are the data files in
 * {@code trees/novigen}. Nothing outside this package names a class of the mod, and this package is only loaded when the mod is installed.
 */
public final class CoralTrees {

    private CoralTrees() {}

    /** From the mod constructor, before Dynamic Trees reads its tree packs. */
    public static void register(IEventBus modBus) {
        RegistryHandler.setup("novigen");
        modBus.register(CoralTrees.class);
    }

    @SubscribeEvent
    public static void familyTypes(TypeRegistryEvent<Family> event) {
        SoilHelper.createNewAdjective(CoralSpecies.SOIL); // here and not in the mod constructor, where the add-ons run side by side
        event.registerType(new ResourceLocation("novigen", "coral"), CoralFamily.TYPE);
    }

    @SubscribeEvent
    public static void speciesTypes(TypeRegistryEvent<Species> event) {
        event.registerType(new ResourceLocation("novigen", "coral"), CoralSpecies.TYPE);
    }

    /** Sets a coral of a species ("staghorn", "rose", ...) with its foot at a block, full grown or as a twig that grows. */
    public static boolean plant(LevelAccessor level, long seed, BlockPos foot, String coral, boolean grown) {
        return Species.REGISTRY.get(new ResourceLocation("novigen", coral + "_coral")) instanceof CoralSpecies species && species.plant(level, seed, foot, grown);
    }
}
