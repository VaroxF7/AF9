package com.gregtechceu.gtceu.client.util;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.model.GTBlockStateModel;
import com.gregtechceu.gtceu.client.model.ctm.CTMBlockStateModel;
import com.gregtechceu.gtceu.client.model.machine.MachineModel;
import com.gregtechceu.gtceu.client.renderer.cover.ICoverableRenderer;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Helps with everything that has to be done again when resource packs are reloaded.
 */
@UtilityClass
@EventBusSubscriber(modid = GTCEu.MOD_ID, value = Dist.CLIENT)
public class ModelEventHelper {

    private record AtlasListener(Identifier atlas, AssetEventListener listener) {}

    private static final List<AtlasListener> ATLAS_LISTENERS = new CopyOnWriteArrayList<>();

    /** The connected version of every texture that has one. */
    @ApiStatus.Internal
    public static final Map<Identifier, TextureAtlasSprite> CTM_SPRITE_CACHE = new ConcurrentHashMap<>();

    public static void registerAtlasStitchedEventListener(Identifier atlasLocation, AssetEventListener listener) {
        ATLAS_LISTENERS.add(new AtlasListener(atlasLocation, listener));
    }

    /** Called before models and textures are loaded. */
    @ApiStatus.Internal
    public static void onReloadStarted() {
        TextureMetadataHelper.invalidateCaches();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAtlasStitched(TextureAtlasStitchedEvent event) {
        for (AtlasListener listener : ATLAS_LISTENERS) {
            if (listener.atlas().equals(event.getAtlas().location())) {
                listener.listener().accept(event.getAtlas());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        // many block states share a model
        Map<BlockStateModel, BlockStateModel> wrapped = new IdentityHashMap<>();
        event.getBakingResult().blockStateModels().replaceAll((state, model) -> wrapped.computeIfAbsent(model,
                original -> usesConnectedTextures(original) ? new CTMBlockStateModel(original) : original));
    }

    @SuppressWarnings("deprecation")
    private static boolean usesConnectedTextures(BlockStateModel model) {
        // GregTech's own models connect their textures themselves
        if (model instanceof GTBlockStateModel || model instanceof CTMBlockStateModel) return false;
        List<BlockStateModelPart> parts = new ArrayList<>();
        try {
            model.collectParts(RandomSource.createThreadLocalInstance(42L), parts);
            for (BlockStateModelPart part : parts) {
                for (Direction side : Direction.values()) {
                    for (BakedQuad quad : part.getQuads(side)) {
                        var metadata = TextureMetadataHelper.getMetadata(quad.materialInfo().sprite());
                        if (metadata.isPresent() && metadata.get().connectionTexture().isPresent()) return true;
                    }
                }
            }
        } catch (RuntimeException e) {
            GTCEu.LOGGER.debug("Could not look for connected textures in {}", model, e);
        }
        return false;
    }

    // INTERNAL ASSET RELOAD LISTENER REGISTRATION

    @ApiStatus.Internal
    public static void initInternalAssetReloadListeners() {
        registerAtlasStitchedEventListener(TextureAtlas.LOCATION_BLOCKS, atlas -> {
            CTM_SPRITE_CACHE.clear();
            for (Identifier location : atlas.getTextures().keySet()) {
                TextureMetadataHelper.getMetadataFromRelativeLocation(location)
                        .flatMap(metadata -> metadata.connectionTexture())
                        .ifPresent(texture -> CTM_SPRITE_CACHE.put(location, atlas.getSprite(texture)));
            }

            MachineModel.initSprites(atlas);
            ICoverableRenderer.initSprites(atlas);
        });
    }
}
