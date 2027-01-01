package com.dtteam.dynamictreesplus.data;

import com.dtteam.dynamictrees.data.Generator;
import com.dtteam.dynamictrees.data.GeneratorHelper;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import com.dtteam.dynamictreesplus.block.mushroom.DynamicCapBlock;
import com.mojang.math.Quadrant;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.ConditionBuilder;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.model.ModelLocationUtils;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class CapStateGenerator implements Generator<BlockModelGenerators, CapProperties> {

    public static final DependencyKey<DynamicCapBlock> CAP = new DependencyKey<>("cap");
    public static final DependencyKey<Block> PRIMITIVE_CAP = new DependencyKey<>("primitive_cap");

    static final Identifier INSIDE = Identifier.withDefaultNamespace("block/mushroom_block_inside");

    /** The models of the outside and of the inside of a cap, for one side of the block (north). */
    record Faces(Identifier outside, Identifier inside) {

        static Faces of(CapProperties input, Block primitiveCap) {
            Identifier outside = ModelLocationUtils.getModelLocation(primitiveCap);
            Identifier inside = INSIDE;
            if (input.shouldGenerateFaceModels()) {
                outside = input.getRegistryName().withPath(input.getCapFaceModelName());
                inside = input.getRegistryName().withPath(input.getCapInsideFaceModelName());
            }
            return new Faces(
                    input.getModelPath(CapProperties.OUTSIDE_FACE).orElse(outside),
                    input.getModelPath(CapProperties.INSIDE_FACE).orElse(inside)
            );
        }
    }

    @Override
    public void generate(BlockModelGenerators generators, CapProperties input, Dependencies dependencies) {
        final Block primitiveCap = dependencies.get(PRIMITIVE_CAP);
        final Faces faces;
        if (input.shouldGenerateFaceModels()) {
            faces = new Faces(
                    createFaceModel(generators, input, input.getCapFaceModelName(), ModelLocationUtils.getModelLocation(primitiveCap), false),
                    createFaceModel(generators, input, input.getCapInsideFaceModelName(), INSIDE, true)
            );
        } else {
            faces = Faces.of(input, primitiveCap);
        }

        MultiPartGenerator generator = MultiPartGenerator.multiPart(dependencies.get(CAP));
        addSide(generator, faces, DynamicCapBlock.NORTH, Quadrant.R0, Quadrant.R0);
        addSide(generator, faces, DynamicCapBlock.EAST, Quadrant.R0, Quadrant.R90);
        addSide(generator, faces, DynamicCapBlock.SOUTH, Quadrant.R0, Quadrant.R180);
        addSide(generator, faces, DynamicCapBlock.WEST, Quadrant.R0, Quadrant.R270);
        addSide(generator, faces, DynamicCapBlock.UP, Quadrant.R270, Quadrant.R0);
        addSide(generator, faces, DynamicCapBlock.DOWN, Quadrant.R90, Quadrant.R0);
        generators.blockStateOutput.accept(generator);
    }

    private static Identifier createFaceModel(BlockModelGenerators generators, CapProperties input, String name, Identifier texture, boolean inside) {
        final Map<String, Identifier> textures = new HashMap<>();
        input.addCapFaceTextures(textures::put, texture, inside);
        return createModel(generators, input, name, input.getFaceModelParent(), textures);
    }

    static Identifier createModel(BlockModelGenerators generators, CapProperties input, String name, Identifier parent, Map<String, Identifier> textures) {
        TextureSlot[] slots = GeneratorHelper.createSlots(textures);
        return new ModelTemplate(Optional.of(parent), Optional.empty(), slots).create(
                input.getRegistryName().withPath(name), GeneratorHelper.createMapping(textures, slots), generators.modelOutput);
    }

    private static void addSide(MultiPartGenerator generator, Faces faces, BooleanProperty side, Quadrant x, Quadrant y) {
        generator.with(new ConditionBuilder().term(side, true), face(faces.outside(), x, y, true));
        generator.with(new ConditionBuilder().term(side, false), face(faces.inside(), x, y, false));
    }

    /** Turns the model of the north side. */
    static MultiVariant face(Identifier model, Quadrant x, Quadrant y, boolean uvLock) {
        return BlockModelGenerators.variant(new Variant(model, Variant.SimpleModelState.DEFAULT.withX(x).withY(y).withUvLock(uvLock)));
    }

    @Override
    public Dependencies gatherDependencies(CapProperties input) {
        return new Dependencies()
                .append(CAP, input.getDynamicCapBlock())
                .append(PRIMITIVE_CAP, input.getPrimitiveCapBlock());
    }

}
