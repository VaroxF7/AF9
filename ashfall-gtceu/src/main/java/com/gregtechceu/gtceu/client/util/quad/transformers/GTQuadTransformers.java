package com.gregtechceu.gtceu.client.util.quad.transformers;

import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

/** Changed copies of baked quads. All of them keep GregTech's quad tags ({@link BakedQuadExt}). */
public final class GTQuadTransformers {

    /** Swaps the texture, keeping the part of it that is shown. */
    public static BakedQuad setSprite(BakedQuad quad, TextureAtlasSprite sprite) {
        MutableQuad mutable = new MutableQuad().setFrom(quad);
        mutable.setSpriteAndMoveUv(new Material.Baked(sprite, false));
        return BakedQuadExt.copyTags(quad, mutable.toBakedQuad());
    }

    /** Multiplies the vertex colours by {@code argbColor}. */
    public static BakedQuad setColor(BakedQuad quad, int argbColor, boolean clearTintIndex) {
        MutableQuad mutable = new MutableQuad().setFrom(quad);
        for (int i = 0; i < 4; i++) {
            mutable.setColor(i, ARGB.multiply(mutable.color(i), argbColor));
        }
        if (clearTintIndex) {
            mutable.setTintIndex(-1);
        }
        return BakedQuadExt.copyTags(quad, mutable.toBakedQuad());
    }

    /** Moves the whole quad onto a plane that is parallel to a block face. */
    public static BakedQuad flattenTo(BakedQuad quad, Direction.Axis axis, float coordinate) {
        MutableQuad mutable = new MutableQuad().setFrom(quad);
        for (int i = 0; i < 4; i++) {
            mutable.setPosition(i,
                    axis == Direction.Axis.X ? coordinate : mutable.x(i),
                    axis == Direction.Axis.Y ? coordinate : mutable.y(i),
                    axis == Direction.Axis.Z ? coordinate : mutable.z(i));
        }
        return BakedQuadExt.copyTags(quad, mutable.toBakedQuad());
    }

    /**
     * Pushes every corner of the quad into {@code bounds}. The texture is cut, not squeezed, wherever the quad gets
     * smaller inside its own plane.
     */
    public static BakedQuad clampTo(BakedQuad quad, AABB bounds) {
        MutableQuad mutable = new MutableQuad().setFrom(quad);
        QuadUvMapping uvs = QuadUvMapping.of(mutable);
        for (int i = 0; i < 4; i++) {
            float x = Math.clamp(mutable.x(i), (float) bounds.minX, (float) bounds.maxX);
            float y = Math.clamp(mutable.y(i), (float) bounds.minY, (float) bounds.maxY);
            float z = Math.clamp(mutable.z(i), (float) bounds.minZ, (float) bounds.maxZ);
            mutable.setPosition(i, x, y, z);
        }
        uvs.apply(mutable);
        return BakedQuadExt.copyTags(quad, mutable.toBakedQuad());
    }

    private GTQuadTransformers() {}
}
