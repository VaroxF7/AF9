package com.dtteam.dynamictrees.data.generator;

import com.dtteam.dynamictrees.block.leaves.DynamicLeavesBlock;
import com.dtteam.dynamictrees.block.leaves.LeavesProperties;
import com.dtteam.dynamictrees.block.leaves.PalmLeavesProperties;
import com.dtteam.dynamictrees.data.Generator;
import com.dtteam.dynamictrees.data.builder.BasicLoaderBuilder;
import com.dtteam.dynamictrees.event.handler.ClientModEventHandler;
import com.dtteam.dynamictrees.model.blockstate.UnbakedPalmFrondsModel;
import com.google.gson.JsonObject;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.ConditionBuilder;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.model.ModelLocationUtils;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * @author Harley O'Connor
 */
public class PalmLeavesStateGenerator implements Generator<BlockModelGenerators, LeavesProperties> {

    public static final DependencyKey<DynamicLeavesBlock> LEAVES = new DependencyKey<>("leaves");
    public static final DependencyKey<Block> PRIMITIVE_LEAVES = new DependencyKey<>("primitive_leaves");

    @Override
    public void generate(BlockModelGenerators generators, LeavesProperties input, Dependencies dependencies) {
        final PalmLeavesProperties palm = (PalmLeavesProperties) input;
        final Identifier defaultFronds = palm.getRegistryName().withPath(path -> "block/" + path + "_frond");
        final Identifier defaultCore = palm.getRegistryName().withPath(path -> "block/" + path + "_base");

        final Identifier[] frond = {defaultFronds};
        palm.addFrondTextures((name, texture) -> frond[0] = texture, defaultFronds);
        final UnbakedPalmFrondsModel.Size size = size(palm.getFrondLoader());

        final Identifier coreTop = model(generators, palm, palm.getCoreTopModelName(), palm.getCoreTopSmartModelLocation(),
                textures -> palm.addFrondTextures(textures, defaultFronds));
        final Identifier coreBottom = model(generators, palm, palm.getCoreBottomModelName(), palm.getCoreBottomSmartModelLocation(),
                textures -> palm.addCoreTextures(textures, defaultCore));
        final MultiVariant leaves = BlockModelGenerators.variant(new Variant(input.getModelPath(LeavesProperties.LEAVES)
                .orElse(ModelLocationUtils.getModelLocation(dependencies.get(PRIMITIVE_LEAVES)))));

        final IntegerProperty distance = DynamicLeavesBlock.DISTANCE;
        final IntegerProperty direction = PalmLeavesProperties.DynamicPalmLeavesBlock.DIRECTION;
        final MultiPartGenerator parts = MultiPartGenerator.multiPart(dependencies.get(LEAVES));
        for (int side = 1; side <= 8; side++) {
            final int fronds = side;
            parts.with(new ConditionBuilder().term(distance, 1, 2).term(direction, side),
                    MultiVariant.of(new BasicLoaderBuilder(() -> new UnbakedPalmFrondsModel(size, frond[0], fronds))));
        }
        parts.with(new ConditionBuilder().term(distance, 3), BlockModelGenerators.variant(new Variant(coreTop)));
        parts.with(new ConditionBuilder().term(distance, 4), BlockModelGenerators.variant(new Variant(coreBottom)));
        // leaves of no crown: they are drawn as the plain leaves block
        parts.with(new ConditionBuilder().term(distance, 1, 2).term(direction, 0), leaves);
        parts.with(new ConditionBuilder().term(distance, 5, 6, 7), leaves);
        generators.blockStateOutput.accept(parts);
    }

    private static UnbakedPalmFrondsModel.Size size(Identifier loader) {
        if (loader.equals(ClientModEventHandler.MEDIUM_PALM_FRONDS)) return UnbakedPalmFrondsModel.Size.MEDIUM;
        return loader.equals(ClientModEventHandler.SMALL_PALM_FRONDS) ? UnbakedPalmFrondsModel.Size.SMALL : UnbakedPalmFrondsModel.Size.LARGE;
    }

    private static Identifier model(BlockModelGenerators generators, PalmLeavesProperties palm, String name, Identifier parent,
                                    Consumer<BiConsumer<String, Identifier>> addTextures) {
        final JsonObject textures = new JsonObject();
        addTextures.accept((key, texture) -> textures.addProperty(key, texture.toString()));
        final JsonObject model = new JsonObject();
        model.addProperty("parent", parent.toString());
        model.add("textures", textures);
        final Identifier location = palm.getRegistryName().withPath(name);
        generators.modelOutput.accept(location, () -> model);
        return location;
    }

    @Override
    public Dependencies gatherDependencies(LeavesProperties input) {
        return new Dependencies()
                .append(LEAVES, input.getDynamicLeavesBlock())
                .append(PRIMITIVE_LEAVES, input.getPrimitiveLeavesBlock());
    }

}
