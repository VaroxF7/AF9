package novigen.worldgen;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/** Switches {@link NovigenTreeSpacing} on when Dynamic Trees is installed (that class names classes of the mod and must not be loaded without it). */
public final class NovigenTreeSeeding {
    private static volatile boolean installed;

    private NovigenTreeSeeding() {}

    public static void install() {
        if (installed || ModList.get() == null || !ModList.get().isLoaded("dynamictrees")) return;
        installed = true;
        try {
            NovigenTreeSpacing.install();
        } catch (LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Novigen: this version of Dynamic Trees cannot be tied to the world seed ({})", e.toString());
        }
    }

    /** see {@link NovigenTreeSpacing#warmUp}; to be called before several threads generate a world at once */
    public static void warmUp(NovigenBiomeSource biomes, ResourceLocation dimension) {
        if (!installed) return;
        try {
            NovigenTreeSpacing.warmUp(biomes, dimension);
        } catch (LinkageError | RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().debug("Novigen: no Dynamic Trees data to look up yet ({})", e.toString());
        }
    }
}
