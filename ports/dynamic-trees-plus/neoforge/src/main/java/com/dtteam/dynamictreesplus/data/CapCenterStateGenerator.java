package com.dtteam.dynamictreesplus.data;

import com.dtteam.dynamictrees.data.Generator;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import com.dtteam.dynamictreesplus.block.mushroom.DynamicCapCenterBlock;
import com.mojang.math.Quadrant;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.blockstates.ConditionBuilder;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.model.ModelLocationUtils;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

import java.util.HashMap;
import java.util.Map;

public class CapCenterStateGenerator implements Generator<BlockModelGenerators, CapProperties> {

    public static final DependencyKey<DynamicCapCenterBlock> CAP_CENTER = new DependencyKey<>("cap_center");
    public static final DependencyKey<Block> PRIMITIVE_CAP = new DependencyKey<>("primitive_cap");

    @Override
    public void generate(BlockModelGenerators generators, CapProperties input, Dependencies dependencies) {
        final Block primitiveCap = dependencies.get(PRIMITIVE_CAP);
        final CapStateGenerator.Faces faces = CapStateGenerator.Faces.of(input, primitiveCap);

        final Map<String, Identifier> textures = new HashMap<>();
        input.addCapCenterAgeZeroTextures(textures::put, ModelLocationUtils.getModelLocation(primitiveCap), CapStateGenerator.INSIDE);
        final Identifier ageZeroModel = CapStateGenerator.createModel(generators, input,
                input.getCapCenterAgeZeroModelName(), input.getCapCenterAgeZeroModelParent(), textures);

        generators.blockStateOutput.accept(MultiPartGenerator.multiPart(dependencies.get(CAP_CENTER))
                .with(new ConditionBuilder().term(DynamicCapCenterBlock.AGE, 0), BlockModelGenerators.variant(new Variant(ageZeroModel)))
                .with(grown(), CapStateGenerator.face(faces.outside(), Quadrant.R270, Quadrant.R0, true))
                .with(grown(), CapStateGenerator.face(faces.inside(), Quadrant.R0, Quadrant.R0, false))
                .with(grown(), CapStateGenerator.face(faces.inside(), Quadrant.R0, Quadrant.R90, false))
                .with(grown(), CapStateGenerator.face(faces.inside(), Quadrant.R0, Quadrant.R180, false))
                .with(grown(), CapStateGenerator.face(faces.inside(), Quadrant.R0, Quadrant.R270, false))
                .with(grown(), CapStateGenerator.face(faces.inside(), Quadrant.R90, Quadrant.R0, false)));
    }

    private static ConditionBuilder grown() {
        return new ConditionBuilder().negatedTerm(DynamicCapCenterBlock.AGE, 0);
    }

    @Override
    public Dependencies gatherDependencies(CapProperties input) {
        return new Dependencies()
                .append(CAP_CENTER, input.getDynamicCapCenterBlock())
                .append(PRIMITIVE_CAP, input.getPrimitiveCapBlock());
    }

}
