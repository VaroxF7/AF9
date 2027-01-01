package com.gregtechceu.gtceu.client.model.quad;

import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;

import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

import com.mojang.math.Quadrant;
import org.joml.Vector3f;
import org.joml.Vector3fc;



public class StaticFaceBakery {

    public static final AABB BLOCK = new AABB(0, 0, 0, 1, 1, 1);

    public static final AABB COVER_OVERLAY = BLOCK.inflate(0.014);
    public static final AABB OUTPUT_OVERLAY = BLOCK.inflate(0.018);
    public static final AABB AUTO_OUTPUT_OVERLAY = BLOCK.inflate(0.022);

    public static AABB createFaceCube(Direction face, double thickness) {
        return switch (face) {
            case DOWN -> new AABB(0, 0, 0, 1, thickness, 1);
            case UP -> new AABB(0, 1.0 - thickness, 0, 1, 1, 1);
            case NORTH -> new AABB(0, 0, 0, 1, 1, thickness);
            case SOUTH -> new AABB(0, 0, 1.0 - thickness, 1, 1, 1);
            case WEST -> new AABB(0, 0, 0, thickness, 1, 1);
            case EAST -> new AABB(1.0 - thickness, 0, 0, 1, 1, 1);
        };
    }

    /** Vanilla shares equal vertices between models through this. Quads made here are few and short-lived. */
    private static final ModelBaker.Interner NO_INTERNER = new ModelBaker.Interner() {

        @Override
        public Vector3fc vector(Vector3fc vector) {
            return vector;
        }

        @Override
        public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) {
            return material;
        }
    };

    /**
     * bake a quad of specific face.
     * 
     * @param cube       cube model
     * @param face       face of the quad
     * @param sprite     texture
     * @param rotation   additional rotation
     * @param tintIndex  tint color index
     * @param emissivity emissivity
     * @param cull       whether cull the face
     * @param shade      whether shade the face
     */
    public static BakedQuad bakeFace(AABB cube, Direction face, TextureAtlasSprite sprite, boolean cubeUV,
                                     ModelState rotation, int tintIndex, int emissivity, boolean cull, boolean shade) {
        Vector3f posFrom = new Vector3f((float) cube.minX * 16f, (float) cube.minY * 16f, (float) cube.minZ * 16f);
        Vector3f posTo = new Vector3f((float) cube.maxX * 16f, (float) cube.maxY * 16f, (float) cube.maxZ * 16f);
        CuboidFace.UVs uvs;
        if (cubeUV) {
            uvs = switch (face) {
                case UP -> new CuboidFace.UVs(posFrom.x(), posFrom.z(), posTo.x(), posTo.z());
                case DOWN -> new CuboidFace.UVs(posFrom.x(), posTo.z(), posTo.x(), posFrom.z());
                case NORTH -> new CuboidFace.UVs(posTo.x(), posTo.y(), posFrom.x(), posFrom.y());
                case SOUTH -> new CuboidFace.UVs(posFrom.x(), posTo.y(), posTo.x(), posFrom.y());
                case WEST -> new CuboidFace.UVs(posFrom.z(), posTo.y(), posTo.z(), posFrom.y());
                case EAST -> new CuboidFace.UVs(posTo.z(), posTo.y(), posFrom.z(), posFrom.y());
            };
        } else {
            uvs = new CuboidFace.UVs(0.0F, 0.0F, 16.0F, 16.0F);
        }
        // Light from above is what "no shading" means to the game now
        BakedQuad.MaterialInfo material = BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false),
                sprite.contents().transparency(), tintIndex, shade ? null : Direction.UP, emissivity, true);
        BakedQuad quad = FaceBakery.bakeQuad(NO_INTERNER, posFrom, posTo, uvs, Quadrant.R0, material, face,
                rotation, null);
        return BakedQuadExt.setTextureKey(quad, sprite.contents().name().toString());
    }

    public static BakedQuad bakeFace(AABB cube, Direction face, TextureAtlasSprite sprite, ModelState rotation,
                                     int tintIndex, int emissivity, boolean cull, boolean shade) {
        return bakeFace(cube, face, sprite, false, rotation, tintIndex, emissivity, cull, shade);
    }

    public static BakedQuad bakeFace(Direction face, TextureAtlasSprite sprite, ModelState rotation, int tintIndex,
                                     int emissivity, boolean cull, boolean shade) {
        return bakeFace(BLOCK, face, sprite, rotation, tintIndex, emissivity, cull, shade);
    }

    public static BakedQuad bakeFace(Direction face, TextureAtlasSprite sprite, ModelState rotation,
                                     int tintIndex, int emissivity) {
        return bakeFace(face, sprite, rotation, tintIndex, emissivity, true, true);
    }

    public static BakedQuad bakeFace(Direction face, TextureAtlasSprite sprite, ModelState rotation, int tintIndex) {
        return bakeFace(face, sprite, rotation, tintIndex, 0);
    }

    public static BakedQuad bakeFace(Direction face, TextureAtlasSprite sprite, ModelState rotation) {
        return bakeFace(face, sprite, rotation, -1);
    }

    public static BakedQuad bakeFace(Direction face, TextureAtlasSprite sprite) {
        return bakeFace(face, sprite, BlockModelRotation.IDENTITY);
    }

    public static BakedQuad bakeFace(AABB cube, Direction face, TextureAtlasSprite sprite, boolean cubeUV) {
        return bakeFace(cube, face, sprite, cubeUV, BlockModelRotation.IDENTITY, -1, 0, true, true);
    }

    public static BakedQuad bakeFace(AABB cube, Direction face, TextureAtlasSprite sprite) {
        return bakeFace(cube, face, sprite, false);
    }
}
