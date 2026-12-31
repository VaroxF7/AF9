package com.gregtechceu.gtceu.core.util.extensions;

import com.gregtechceu.gtceu.client.model.FaceLayer;

import net.minecraft.client.resources.model.geometry.BakedQuad;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Extra information that GregTech attaches to quads.
 * {@link com.gregtechceu.gtceu.core.mixins.client.BakedQuadMixin} adds the fields. Quads are records, so every changed
 * copy of a quad starts without them. Use {@link #copyTags} to keep them.
 */
public interface BakedQuadExt {

    @ApiStatus.Internal
    void gtceu$setTextureKey(@Nullable String key);

    @ApiStatus.Internal
    @Nullable
    String gtceu$getTextureKey();

    @ApiStatus.Internal
    void gtceu$setFaceLayer(FaceLayer layer);

    @ApiStatus.Internal
    FaceLayer gtceu$getFaceLayer();

    private static BakedQuadExt of(BakedQuad quad) {
        return (BakedQuadExt) (Object) quad;
    }

    /** The texture slot (such as {@code #front}) that the model used for this quad. */
    static @Nullable String getTextureKey(BakedQuad quad) {
        return of(quad).gtceu$getTextureKey();
    }

    static BakedQuad setTextureKey(BakedQuad quad, @Nullable String key) {
        of(quad).gtceu$setTextureKey(key);
        return quad;
    }

    static FaceLayer getFaceLayer(BakedQuad quad) {
        return of(quad).gtceu$getFaceLayer();
    }

    static BakedQuad setFaceLayer(BakedQuad quad, FaceLayer layer) {
        of(quad).gtceu$setFaceLayer(layer);
        return quad;
    }

    static BakedQuad copyTags(BakedQuad from, BakedQuad to) {
        if (from != to) {
            of(to).gtceu$setTextureKey(getTextureKey(from));
            of(to).gtceu$setFaceLayer(getFaceLayer(from));
        }
        return to;
    }
}
