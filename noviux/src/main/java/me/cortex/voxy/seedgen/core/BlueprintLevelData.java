package me.cortex.voxy.seedgen.core;

import java.util.List;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;

/**
 * The Blueprint library (Environmental's) gives every {@link ServerLevel} a list of data objects when it is constructed. The constructor of a {@link SeedLevel} never
 * runs, so the list is made here: Environmental's dwarf spruces ask for theirs while they grow.
 */
final class BlueprintLevelData {
    private BlueprintLevelData() {}

    static void fill(SeedLevel level) {
        if (ModList.get() == null || !ModList.get().isLoaded("blueprint")) return;
        try {
            Class<?> receiver = Class.forName("com.teamabnormals.blueprint.common.world.storage.receiver.LevelDataReceiver");
            List<?> receivers = (List<?>) receiver.getMethod("getReceivers").invoke(null);
            Object[] data = new Object[receivers.size()];
            for (int i = 0; i < data.length; i++) data[i] = receiver.getMethod("create", ServerLevel.class).invoke(receivers.get(i), level);
            Phantom.setFields(level, ServerLevel.class, Object[].class, data);
        } catch (LinkageError | RuntimeException | ReflectiveOperationException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not make the level data of the Blueprint library: some plants of Environmental will be missing from the far terrain", e);
        }
    }
}
