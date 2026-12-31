package com.gregtechceu.gtceu.client.model.ctm;

import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

import java.util.ArrayList;
import java.util.List;

import static com.gregtechceu.gtceu.client.util.ModelEventHelper.CTM_SPRITE_CACHE;

/**
 * Cuts block faces into quarters and gives each quarter the part of the connected texture that fits its neighbours.
 */
public class CTMMeshBuilder {

    private static final float EPSILON = 1.0E-4f;

    public static List<BakedQuad> buildCTMQuads(BlockAndTintGetter level, BlockPos pos, BlockState state,
                                                List<BakedQuad> quads, Direction cullFace) {
        // most faces have no connected textures, looking at the neighbours is not needed for them
        boolean connected = false;
        for (BakedQuad quad : quads) {
            if (getConnectionSprite(quad) != null) {
                connected = true;
                break;
            }
        }
        if (!connected) return quads;

        TextureConnections connections = TextureConnections.getInstance();
        connections.fillSubmapCache(level, pos, state, cullFace);
        return buildCTMQuads(connections, quads, cullFace);
    }

    public static List<BakedQuad> buildCTMQuads(TextureConnections connections, List<BakedQuad> base,
                                                Direction cullFace) {
        List<BakedQuad> result = new ArrayList<>(base.size() + 3);
        for (BakedQuad quad : base) {
            TextureAtlasSprite connectionSprite = getConnectionSprite(quad);
            if (connectionSprite == null || !isOnPlane(quad, cullFace.getAxis())) {
                result.add(quad);
            } else {
                slice(result, connections, quad, connectionSprite, cullFace);
            }
        }
        return result;
    }

    private static TextureAtlasSprite getConnectionSprite(BakedQuad quad) {
        return CTM_SPRITE_CACHE.get(quad.materialInfo().sprite().contents().name());
    }

    private static boolean isOnPlane(BakedQuad quad, Direction.Axis axis) {
        float plane = quad.position(0).get(axis.ordinal());
        for (int i = 1; i < 4; i++) {
            if (Math.abs(quad.position(i).get(axis.ordinal()) - plane) > EPSILON) return false;
        }
        return true;
    }

    private static void slice(List<BakedQuad> result, TextureConnections connections, BakedQuad quad,
                              TextureAtlasSprite connectionSprite, Direction face) {
        TextureAtlasSprite originalSprite = quad.materialInfo().sprite();
        MutableQuad mutable = new MutableQuad();
        float[] across = new float[4], down = new float[4];
        float minAcross = 1, maxAcross = 0, minDown = 1, maxDown = 0;
        for (int i = 0; i < 4; i++) {
            across[i] = across(face, quad.position(i).x(), quad.position(i).z());
            down[i] = down(face, quad.position(i).y(), quad.position(i).z());
            minAcross = Math.min(minAcross, across[i]);
            maxAcross = Math.max(maxAcross, across[i]);
            minDown = Math.min(minDown, down[i]);
            maxDown = Math.max(maxDown, down[i]);
        }

        for (int row = 0; row < 2; row++) {
            float top = Math.max(minDown, row * 0.5f), bottom = Math.min(maxDown, row * 0.5f + 0.5f);
            // the outermost quarters also take what sticks out of the block
            if (row == 0) top = minDown;
            else bottom = maxDown;
            if (bottom - top < EPSILON) continue;

            for (int column = 0; column < 2; column++) {
                float left = column == 0 ? minAcross : Math.max(minAcross, 0.5f);
                float right = column == 1 ? maxAcross : Math.min(maxAcross, 0.5f);
                if (right - left < EPSILON) continue;

                boolean defaultTexture = connections.isDefaultTexture(row, column);
                TextureAtlasSprite sprite = defaultTexture ? originalSprite : connectionSprite;
                ISubmap submap = connections.getSubmapFor(row, column).unitScale();

                mutable.setFrom(quad);
                if (!defaultTexture) {
                    mutable.setSprite(new Material.Baked(sprite, false));
                }
                for (int i = 0; i < 4; i++) {
                    float a = Mth.clamp(across[i], left, right);
                    float d = Mth.clamp(down[i], top, bottom);
                    float u = submap.getXOffset() + Mth.clamp(a * 2 - column, 0, 1) * submap.getWidth();
                    float v = submap.getYOffset() + Mth.clamp(d * 2 - row, 0, 1) * submap.getHeight();
                    setPosition(mutable, i, face, a, d);
                    mutable.setUv(i, sprite.getU(u), sprite.getV(v));
                }
                result.add(BakedQuadExt.copyTags(quad, mutable.toBakedQuad()));
            }
        }
    }

    /** How far right a position is on a block face, when looking at the face from outside. */
    private static float across(Direction face, float x, float z) {
        return switch (face) {
            case DOWN, UP, SOUTH -> x;
            case WEST -> z;
            case NORTH -> 1 - x;
            case EAST -> 1 - z;
        };
    }

    /** How far down a position is on a block face. */
    private static float down(Direction face, float y, float z) {
        return switch (face) {
            case UP -> z;
            case DOWN -> 1 - z;
            default -> 1 - y;
        };
    }

    private static void setPosition(MutableQuad quad, int vertex, Direction face, float across, float down) {
        switch (face) {
            case UP -> quad.setPosition(vertex, across, quad.y(vertex), down);
            case DOWN -> quad.setPosition(vertex, across, quad.y(vertex), 1 - down);
            case SOUTH -> quad.setPosition(vertex, across, 1 - down, quad.z(vertex));
            case NORTH -> quad.setPosition(vertex, 1 - across, 1 - down, quad.z(vertex));
            case WEST -> quad.setPosition(vertex, quad.x(vertex), 1 - down, across);
            case EAST -> quad.setPosition(vertex, quad.x(vertex), 1 - down, 1 - across);
        }
    }
}
