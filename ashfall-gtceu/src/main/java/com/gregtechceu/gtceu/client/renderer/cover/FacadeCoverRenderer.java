package com.gregtechceu.gtceu.client.renderer.cover;

import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.FaceLayer;
import com.gregtechceu.gtceu.client.model.quad.StaticFaceBakery;
import com.gregtechceu.gtceu.client.util.RenderUtil;
import com.gregtechceu.gtceu.client.util.quad.transformers.GTQuadTransformers;
import com.gregtechceu.gtceu.common.cover.FacadeCover;
import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;
import com.gregtechceu.gtceu.utils.GTUtil;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.model.data.ModelData;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Draws a slice of another block's model on the side of a pipe or machine. */
public class FacadeCoverRenderer implements ICoverRenderer {

    private static final double FACADE_PLANE_BACK = 1.0 / 16;

    // All faces are slightly under a full block's size to never show the beginning of
    // the second row of pixels of the block's texture and to combat Z-fighting.
    private static final Map<Direction, AABB> FACADE_PLANES = createFacadePlanes(FACADE_PLANE_BACK);
    private static final Map<Direction, AABB> FULL_BLOCK_HOLDER_FACADE_PLANES = createFacadePlanes(0);

    private static Map<Direction, AABB> createFacadePlanes(double thickness) {
        Map<Direction, AABB> planes = new EnumMap<>(Direction.class);
        for (Direction dir : GTUtil.DIRECTIONS) {
            planes.put(dir, StaticFaceBakery.createFaceCube(dir, thickness));
        }
        return planes;
    }

    public static final FacadeCoverRenderer INSTANCE = new FacadeCoverRenderer();

    private FacadeCoverRenderer() {}

    @Override
    public void renderCover(List<BakedQuad> quads, @Nullable Direction cullFace, RandomSource rand,
                            CoverBehavior coverBehavior, BlockPos pos, BlockAndTintGetter level,
                            ModelData modelData) {
        if (!(coverBehavior instanceof FacadeCover facadeCover)) {
            return;
        }
        BlockState facadeState = facadeCover.getFacadeState();
        if (facadeState.getRenderShape() != RenderShape.MODEL) {
            return;
        }

        Direction attachedSide = coverBehavior.attachedSide;
        if (cullFace != attachedSide && (cullFace != null || !coverBehavior.coverHolder.shouldRenderBackSide())) {
            return;
        }

        BakedModel facadeModel = RenderUtil.getModelForState(facadeState);
        ModelData facadeData = facadeModel.getModelData(level, pos, facadeState, modelData);

        boolean fullBlockHolder = coverBehavior.coverHolder.getCoverPlateThickness() <= 0;
        AABB plane = (fullBlockHolder ? FULL_BLOCK_HOLDER_FACADE_PLANES : FACADE_PLANES).get(attachedSide);

        // clamp all quads of the facade into a box and bake their tint color into the vertices
        for (BakedQuad quad : collectFacadeQuads(facadeModel, facadeState, cullFace, rand, facadeData)) {
            // skip quads that aren't oriented correctly
            if (quad.direction() != attachedSide && (fullBlockHolder || coverBehavior.shouldRenderPlate() ||
                    !coverBehavior.coverHolder.shouldRenderBackSide())) {
                continue;
            }
            quads.add(toFacade(quad, plane, facadeState, level, pos));
        }
    }

    /** The quads of a facade item: the block's front, on a plate that covers the north side. */
    public static List<BakedQuad> createItemQuads(BlockState facadeState) {
        List<BakedQuad> quads = new ArrayList<>();
        if (facadeState.getRenderShape() != RenderShape.MODEL) {
            return quads;
        }
        BakedModel facadeModel = RenderUtil.getModelForState(facadeState);
        for (BakedQuad quad : collectFacadeQuads(facadeModel, facadeState, null,
                RandomSource.createThreadLocalInstance(42L), ModelData.EMPTY)) {
            if (quad.direction() == Direction.NORTH) {
                quads.add(toFacade(quad, FACADE_PLANES.get(Direction.NORTH), facadeState, null, null));
            }
        }
        return quads;
    }

    /** The unculled quads and those of the cull face, or all quads if no cull face is given. */
    private static List<BakedQuad> collectFacadeQuads(BakedModel facadeModel, BlockState facadeState,
                                                      @Nullable Direction cullFace, RandomSource rand,
                                                      ModelData facadeData) {
        List<BakedQuad> quads = new ArrayList<>(facadeModel.getQuads(facadeState, null, rand, facadeData));
        if (cullFace != null) {
            quads.addAll(facadeModel.getQuads(facadeState, cullFace, rand, facadeData));
        } else {
            for (Direction face : GTUtil.DIRECTIONS) {
                quads.addAll(facadeModel.getQuads(facadeState, face, rand, facadeData));
            }
        }
        return quads;
    }

    private static BakedQuad toFacade(BakedQuad quad, AABB plane, BlockState facadeState,
                                      @Nullable BlockAndTintGetter level, @Nullable BlockPos pos) {
        FaceLayer layer = BakedQuadExt.getFaceLayer(quad) == FaceLayer.EMISSIVE ? FaceLayer.COVER_EMISSIVE :
                FaceLayer.COVER;
        if (quad.materialInfo().isTinted()) {
            int color = RenderUtil.getBlockTint(facadeState, level, pos, quad.materialInfo().tintIndex());
            quad = GTQuadTransformers.setColor(quad, color, true);
        }
        return BakedQuadExt.setFaceLayer(GTQuadTransformers.clampTo(quad, plane), layer);
    }

    @Override
    public ModelData getModelData(CoverBehavior coverBehavior, BlockPos pos, BlockAndTintGetter level,
                                  ModelData holderModelData) {
        if (!(coverBehavior instanceof FacadeCover facadeCover)) {
            return ModelData.EMPTY;
        }
        BlockState facadeState = facadeCover.getFacadeState();
        if (facadeState.getRenderShape() != RenderShape.MODEL) {
            return ModelData.EMPTY;
        }
        BakedModel facadeModel = RenderUtil.getModelForState(facadeState);
        return facadeModel.getModelData(level, pos, facadeState, holderModelData);
    }

    /** Whether the face of a full block can be left out because nobody can see it through the facade. */
    static boolean occludesFullBlockFace(FacadeCover facade, BlockPos pos, BlockAndTintGetter level,
                                         RandomSource rand, ModelData modelData) {
        if (!facade.shouldRenderPlate()) return false;
        List<BakedQuad> quads = new ArrayList<>();
        INSTANCE.renderCover(quads, facade.attachedSide, rand, facade, pos, level, modelData);
        if (quads.isEmpty()) return false;
        for (BakedQuad quad : quads) {
            if (quad.materialInfo().layer() != ChunkSectionLayer.SOLID) return false;
        }
        return true;
    }

    @Override
    public boolean shouldRenderBackPlateForSide(CoverBehavior coverBehavior, BlockPos pos, BlockAndTintGetter level,
                                                @Nullable Direction side) {
        // skip rendering the cover baseplate for the attachment side
        return side != coverBehavior.attachedSide;
    }
}
