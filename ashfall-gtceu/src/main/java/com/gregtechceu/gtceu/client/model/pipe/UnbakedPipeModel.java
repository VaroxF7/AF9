package com.gregtechceu.gtceu.client.model.pipe;

import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.GTUnbakedGeometry;
import com.gregtechceu.gtceu.client.model.machine.variant.MultiVariantModel;

import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.cuboid.MissingCuboidModel;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.AbstractUnbakedModel;
import net.neoforged.neoforge.client.model.StandardModelParameters;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public class UnbakedPipeModel extends AbstractUnbakedModel implements GTUnbakedGeometry {

    /** The pipe by side, with the center at null. */
    private final Map<@Nullable Direction, MultiVariantModel> parts;
    private final Map<Direction, MultiVariantModel> restrictors;

    public UnbakedPipeModel(StandardModelParameters parameters,
                            Map<@Nullable Direction, MultiVariantModel> parts,
                            Map<Direction, MultiVariantModel> restrictors) {
        super(parameters);
        this.parts = parts;
        this.restrictors = restrictors;
    }

    @Override
    public UnbakedGeometry geometry() {
        return this;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
        this.parts.values().forEach(model -> model.resolveDependencies(resolver));
        this.restrictors.values().forEach(model -> model.resolveDependencies(resolver));
    }

    @Override
    public BakedModel bakeDynamic(ResolvedModel model, ModelBaker baker, ModelState modelState) {
        BakedModel missing = GTModelBaking.bake(baker, MissingCuboidModel.LOCATION, modelState);
        Map<Direction, BakedModel> bakedParts = new HashMap<>();
        Map<Direction, BakedModel> bakedRestrictors = new HashMap<>();
        bakedParts.put(null, missing);
        for (Direction side : Direction.values()) {
            bakedParts.put(side, missing);
            bakedRestrictors.put(side, missing);
        }
        this.parts.forEach((side, unbaked) -> bakedParts.put(side, unbaked.bake(baker, modelState)));
        this.restrictors.forEach((side, unbaked) -> bakedRestrictors.put(side, unbaked.bake(baker, modelState)));

        return new BakedPipeModel(bakedParts, bakedRestrictors, model.getTopTransforms());
    }
}
