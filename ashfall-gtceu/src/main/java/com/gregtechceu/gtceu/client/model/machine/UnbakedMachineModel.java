package com.gregtechceu.gtceu.client.model.machine;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.client.model.BakedModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.GTUnbakedGeometry;
import com.gregtechceu.gtceu.client.model.machine.multipart.MultiPartBakedModel;
import com.gregtechceu.gtceu.client.model.machine.multipart.MultiPartUnbakedModel;
import com.gregtechceu.gtceu.client.model.machine.variant.MultiVariantModel;
import com.gregtechceu.gtceu.client.renderer.machine.DynamicRender;

import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.cuboid.MissingCuboidModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.model.AbstractUnbakedModel;
import net.neoforged.neoforge.client.model.StandardModelParameters;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class UnbakedMachineModel extends AbstractUnbakedModel implements GTUnbakedGeometry {

    private final MachineDefinition definition;
    /** The models by state. The value is null if the model file has no valid model for a state. */
    private final Map<MachineRenderState, @Nullable MultiVariantModel> models;
    private final @Nullable MultiPartUnbakedModel multiPart;
    private final List<DynamicRender<?, ?>> dynamicRenders;

    private final Set<String> replaceableTextures;
    private final Map<String, Identifier> textureOverrides;

    public UnbakedMachineModel(StandardModelParameters parameters,
                               MachineDefinition definition,
                               Map<MachineRenderState, @Nullable MultiVariantModel> models,
                               @Nullable MultiPartUnbakedModel multiPart,
                               List<DynamicRender<?, ?>> dynamicRenders,
                               Set<String> replaceableTextures,
                               Map<String, Identifier> textureOverrides) {
        super(parameters);
        this.definition = definition;
        this.models = models;
        this.multiPart = multiPart;
        this.dynamicRenders = dynamicRenders;
        this.replaceableTextures = replaceableTextures;
        this.textureOverrides = textureOverrides;
    }

    @Override
    public UnbakedGeometry geometry() {
        return this;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
        if (this.multiPart != null) {
            this.multiPart.resolveDependencies(resolver);
        }
        this.models.values().stream().filter(Objects::nonNull).distinct()
                .forEach(model -> model.resolveDependencies(resolver));
    }

    @Override
    public BakedModel bakeDynamic(ResolvedModel resolved, ModelBaker baker, ModelState modelState) {
        Map<String, TextureAtlasSprite> textureOverrides = new HashMap<>();
        this.textureOverrides.forEach((key, texture) -> textureOverrides.put(key,
                baker.materials().get(new Material(texture), resolved).sprite()));

        // the states of a machine that look the same share one model
        Map<MultiVariantModel, BakedModel> bakedModels = new IdentityHashMap<>();
        Map<MachineRenderState, BakedModel> baseModels = new IdentityHashMap<>();
        this.models.forEach((machineState, unbaked) -> baseModels.put(machineState, unbaked == null ?
                GTModelBaking.bake(baker, MissingCuboidModel.LOCATION, modelState) :
                bakedModels.computeIfAbsent(unbaked, model -> model.bake(baker, modelState))));

        MultiPartBakedModel multiPart = this.multiPart == null ? null : this.multiPart.bake(baker, modelState);

        MachineModel model = new MachineModel(this.definition, baseModels, multiPart, this.dynamicRenders,
                resolved.getTopTransforms(), resolved.getTopGuiLight().lightLikeBlock(),
                resolved.getTopAmbientOcclusion());
        TextureSlots textures = resolved.getTopTextureSlots();
        if (textures.getMaterial(PARTICLE_TEXTURE_REFERENCE) != null) {
            model.setParticleIcon(resolved.resolveParticleMaterial(textures, baker).sprite());
        }
        model.setReplaceableTextures(this.replaceableTextures);
        model.setTextureOverrides(textureOverrides);
        return model;
    }
}
