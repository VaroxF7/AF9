package me.cortex.voxy.seedgen.core;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.fml.ModList;

/**
 * What mods change in the worldgen registries when a server starts, made on SeedGen's own copy of them: they add houses to the villages in code and not in their data
 * files. A village picks its houses by their number in the pool, so without these every village of the far terrain would be another one than the real village.
 *
 * <p>The mods' own methods are called, in the order the game calls them, with SeedGen's registries. The events are not posted: other listeners would take them for the
 * start of a real server.
 */
public final class SeedServerStart {
    private SeedServerStart() {}

    private interface Call {
        void run() throws ReflectiveOperationException;
    }

    public static void apply(RegistryAccess.Frozen access, ResourceManager resources) {
        List<String> done = new ArrayList<>();
        SeedServer server = SeedServer.create(null, access, null, resources, null);
        run("immersiveengineering", done, () -> call("blusunrize.immersiveengineering.common.world.Villages", "onTagsUpdated", TagsUpdatedEvent.class, new TagsUpdatedEvent(access, false, false)));
        run("blueprint", done, () -> call("com.teamabnormals.blueprint.core.util.DataUtil", "onServerAboutToStart", ServerAboutToStartEvent.class, new ServerAboutToStartEvent(server)));
        run("citadel", done, () -> call("com.github.alexthe666.citadel.server.generation.VillageHouseManager", "addAllHouses", RegistryAccess.class, access));
        run("farmersdelight", done, () -> call("vectorwing.farmersdelight.common.world.VillageStructures", "addNewVillageBuilding", ServerAboutToStartEvent.class, new ServerAboutToStartEvent(server)));
        if (!done.isEmpty()) VoxySeedGen.LOGGER.info("Voxy SeedGen let {} add their village houses to its copy of the structure pools", String.join(", ", done));
    }

    private static void run(String mod, List<String> done, Call call) {
        if (ModList.get() == null || !ModList.get().isLoaded(mod)) return;
        try {
            call.run();
            done.add(mod);
        } catch (LinkageError | RuntimeException | ReflectiveOperationException e) {
            Throwable cause = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not add the village houses of {}: villages of the far terrain may differ from the real ones", mod, cause);
        }
    }

    private static <T> void call(String type, String method, Class<T> parameter, T argument) throws ReflectiveOperationException {
        Class.forName(type).getMethod(method, parameter).invoke(null, argument);
    }
}
