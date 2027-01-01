package com.gregtechceu.gtceu.client.model;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/** Quads that were built for one block, in the form Minecraft draws them. */
public final class QuadListPart implements BlockStateModelPart {

    private static final int SIDES = Direction.values().length;

    private final List<BakedQuad>[] quads;
    private final boolean ambientOcclusion;
    private final Material.Baked particleMaterial;
    private final int materialFlags;

    /** @param quadsOfSide the quads by cull face, called once for each side and once for null */
    @SuppressWarnings("unchecked")
    public QuadListPart(Function<@Nullable Direction, List<BakedQuad>> quadsOfSide, boolean ambientOcclusion,
                        Material.Baked particleMaterial) {
        this.quads = new List[SIDES + 1];
        int flags = 0;
        for (int i = 0; i <= SIDES; i++) {
            List<BakedQuad> sideQuads = quadsOfSide.apply(i == SIDES ? null : Direction.from3DDataValue(i));
            this.quads[i] = sideQuads;
            for (BakedQuad quad : sideQuads) {
                flags |= quad.materialInfo().flags();
            }
        }
        this.ambientOcclusion = ambientOcclusion;
        this.particleMaterial = particleMaterial;
        this.materialFlags = flags;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable Direction direction) {
        return this.quads[direction == null ? SIDES : direction.get3DDataValue()];
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean useAmbientOcclusion() {
        return this.ambientOcclusion;
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.particleMaterial;
    }

    @Override
    public int materialFlags() {
        return this.materialFlags;
    }
}
