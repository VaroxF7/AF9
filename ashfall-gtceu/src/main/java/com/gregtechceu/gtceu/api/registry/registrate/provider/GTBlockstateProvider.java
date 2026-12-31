package com.gregtechceu.gtceu.api.registry.registrate.provider;

import com.gregtechceu.gtceu.api.block.property.GTBlockStateProperties;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.client.util.ExtendedBlockModelRotation;
import com.gregtechceu.gtceu.data.model.state.*;

import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.block.Block;
import com.tterrag.registrate.providers.json.IGeneratedBlockState;
import com.tterrag.registrate.providers.json.ExistingFileHelper;
import com.tterrag.registrate.providers.json.ExistingFileHelper.ResourceType;

import com.google.gson.JsonObject;
import com.tterrag.registrate.AbstractRegistrate;
import com.tterrag.registrate.providers.ProviderType;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class GTBlockstateProvider extends RegistrateBlockstateProvider {

    public static final ResourceType TEXTURE = new ResourceType(PackType.CLIENT_RESOURCES, ".png", "textures");
    public static final ResourceType MODEL = new ResourceType(PackType.CLIENT_RESOURCES, ".json", "models");

    public GTBlockstateProvider(ProviderType.Context<GTBlockstateProvider> context) {
        this(context.parent(), context.output(), context.fileHelper());
        // replace the default blockstate provider with this one
        context.existing().put(ProviderType.BLOCKSTATE_JSON, this);
    }

    public GTBlockstateProvider(AbstractRegistrate<?> parent, PackOutput packOutput, ExistingFileHelper exFileHelper) {
        super(parent, packOutput, exFileHelper);
    }

    private static GTBlockstateProvider CURRENT_PROVIDER = null;

    public static GTBlockstateProvider getCurrentProvider() {
        return CURRENT_PROVIDER;
    }

    @Override
    public @NotNull CompletableFuture<?> run(CachedOutput cache) {
        CURRENT_PROVIDER = this;
        var value = super.run(cache);

        CURRENT_PROVIDER = null;
        return value;
    }

    public ExistingFileHelper getExistingFileHelper() {
        return this.models().existingFileHelper;
    }

    public MultiVariantGenerator multiVariantGenerator(Block block) {
        var multiVariant = MultiVariantGenerator.multiVariant(block);
        registeredBlocks.put(block, new BlockStateGeneratorWrapper(multiVariant));
        return multiVariant;
    }

    public MultiVariantGenerator multiVariantGenerator(Block block, Variant baseVariant) {
        var multiVariant = MultiVariantGenerator.multiVariant(block, baseVariant);
        return addVanillaGenerator(block, multiVariant);
    }

    public <T extends BlockStateGenerator> T addVanillaGenerator(Block block, T generator) {
        registeredBlocks.put(block, new BlockStateGeneratorWrapper(generator));
        return generator;
    }

    public static @Nullable PropertyDispatch createFacingDispatch(MachineDefinition definition) {
        return createFacingDispatch(definition.getRotationState(), definition.isAllowExtendedFacing());
    }

    public static @Nullable PropertyDispatch createFacingDispatch(RotationState rotationState,
                                                                  boolean allowExtendedFacing) {
        // doesn't have a rotation property.
        if (rotationState == RotationState.NONE) return null;

        if (!allowExtendedFacing) {
            return PropertyDispatch.of(rotationState.property,
                    front -> applyOrientation(Variant.variant(), ExtendedBlockModelRotation.get(front)));
        }
        return PropertyDispatch.of(rotationState.property, GTBlockStateProperties.UPWARDS_FACING,
                (front, up) -> applyOrientation(Variant.variant(), ExtendedBlockModelRotation.getExtended(front, up)));
    }

    public static Variant applyOrientation(Variant variant, ExtendedBlockModelRotation orientation) {
        return variant.withRotation(orientation.getAngleX(), orientation.getAngleY(), orientation.getAngleZ());
    }

    protected Optional<BlockStateGeneratorWrapper> getExistingBlockStateGenerator(Block block) {
        return Optional.ofNullable(registeredBlocks.get(block))
                .filter(g -> g instanceof BlockStateGeneratorWrapper)
                .map(g -> (BlockStateGeneratorWrapper) g);
    }

    public Optional<MultiVariantGenerator> getExistingMultiVariantGenerator(Block block) {
        return getExistingBlockStateGenerator(block)
                .filter(g -> g.generator() instanceof MultiVariantGenerator)
                .map(g -> (MultiVariantGenerator) g.generator());
    }

    public record BlockStateGeneratorWrapper(BlockStateGenerator generator) implements IGeneratedBlockState {

        @Override
        public @NotNull JsonObject toJson() {
            return generator.get().getAsJsonObject();
        }
    }
}
