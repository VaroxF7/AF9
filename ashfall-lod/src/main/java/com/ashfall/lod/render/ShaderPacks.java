package com.ashfall.lod.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Method;

/**
 * The connection to Iris, if it is installed. The LOD pipelines are handed to Iris, which then draws them with the terrain
 * and water shaders of the active shader pack.
 *
 * <p>Everything goes through reflection, so the mod neither needs Iris nor breaks when a part of it changes.
 */
final class ShaderPacks {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/iris");

    /**
     * What a shader pack wants to know about blocks.
     *
     * @param blockIds the pack's number for block states, {@code null} if it has none
     * @param shaded   whether faces get the usual darkening by direction, which most packs do themselves
     * @param cornerDarkness  how much darker a corner gets for each block next to it
     * @param darknessInAlpha whether the pack wants that in the alpha of the colour instead of in the colour
     */
    record Look(@Nullable Object2IntMap<BlockState> blockIds, boolean shaded, float cornerDarkness, boolean darknessInAlpha) {
        int blockId(BlockState state) {
            return blockIds != null ? blockIds.getOrDefault(state, -1) : -1;
        }

        boolean same(@Nullable Look other) {
            return other != null && other.blockIds == blockIds && other.shaded == shaded
                    && other.cornerDarkness == cornerDarkness && other.darknessInAlpha == darknessInAlpha;
        }
    }

    private static @Nullable Object api;
    private static Method inUse;
    private static @Nullable Object settings;
    private static Method blockIds;
    private static Method unshaded;
    private static Method darknessLevel;
    private static Method darknessInAlpha;
    private static boolean ready;

    static {
        if (ModList.get().isLoaded("iris")) {
            try {
                Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                inUse = type.getMethod("isShaderPackInUse");
                api = type.getMethod("getInstance").invoke(null);
                Class<?> program = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
                Method assign = type.getMethod("assignPipeline", RenderPipeline.class, program);
                for (LodPipelines.Kind kind : LodPipelines.Kind.values()) {
                    String name = switch (kind) {
                        case OPAQUE -> "TERRAIN_SOLID";
                        case CUTOUT -> "TERRAIN_CUTOUT";
                        case TRANSLUCENT -> "TRANSLUCENT";
                    };
                    for (boolean masked : new boolean[] {false, true}) {
                        assign.invoke(api, LodPipelines.forPacks(kind, masked), program.getField(name).get(null));
                    }
                }
                ready = PackShaders.prepare();
                if (!ready) {
                    LOGGER.warn("This version of Iris cannot draw the LOD with shader packs, it is hidden while one is active");
                }
            } catch (ReflectiveOperationException | IOException | RuntimeException e) {
                LOGGER.warn("This version of Iris cannot draw the LOD with shader packs, it is hidden while one is active", e);
            }
            try {
                Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
                blockIds = type.getMethod("getBlockStateIds");
                unshaded = type.getMethod("shouldDisableDirectionalShading");
                darknessLevel = type.getMethod("getAmbientOcclusionLevel");
                darknessInAlpha = type.getMethod("shouldUseSeparateAo");
                settings = type.getField("INSTANCE").get(null);
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("This version of Iris does not tell the block numbers of shader packs, water and plants in the LOD may look plain", e);
            }
        }
    }

    private ShaderPacks() {}

    static boolean isActive() {
        if (api == null) {
            return false;
        }
        try {
            return (boolean) inUse.invoke(api);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** @return whether the LOD can be drawn while a pack is active */
    static boolean isSupported() {
        return ready;
    }

    @SuppressWarnings("unchecked")
    static Look look() {
        float darkness = Minecraft.getInstance().options.ambientOcclusion().get() ? ColumnMesher.CORNER_DARKNESS : 0f;
        if (settings == null) {
            return new Look(null, false, darkness, false);
        }
        try {
            return new Look((Object2IntMap<BlockState>) blockIds.invoke(settings), !(boolean) unshaded.invoke(settings),
                    darkness * (float) darknessLevel.invoke(settings), (boolean) darknessInAlpha.invoke(settings));
        } catch (ReflectiveOperationException e) {
            return new Look(null, false, darkness, false);
        }
    }
}
