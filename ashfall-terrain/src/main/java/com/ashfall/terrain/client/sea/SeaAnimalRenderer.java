package com.ashfall.terrain.client.sea;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.entity.SeaAnimal;
import com.ashfall.terrain.entity.TerraSeaAnimals;

/** Draws an animal of {@link TerraSeaAnimals} with a {@link SeaAnimalModel}, larger or smaller than its texture says. */
public class SeaAnimalRenderer<T extends Mob> extends MobRenderer<T, SeaAnimalModel.State, SeaAnimalModel> {

    private final Identifier texture;
    private final float size;

    SeaAnimalRenderer(EntityRendererProvider.Context context, String name, float size, boolean seeThrough) {
        super(context, new SeaAnimalModel(context.bakeLayer(layer(name)), name, seeThrough), 0.0F);
        this.texture = Identifier.fromNamespaceAndPath(TerraApi.MOD_ID, "textures/entity/sea/" + name + ".png");
        this.size = size;
    }

    static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(Identifier.fromNamespaceAndPath(TerraApi.MOD_ID, name), "main");
    }

    @Override
    public Identifier getTextureLocation(SeaAnimalModel.State state) {
        return this.texture;
    }

    @Override
    public SeaAnimalModel.State createRenderState() {
        return new SeaAnimalModel.State();
    }

    @Override
    public void extractRenderState(T mob, SeaAnimalModel.State state, float part) {
        super.extractRenderState(mob, state, part);
        state.id = mob.getId();
        state.wet = mob.isInWater();
        if (mob instanceof SeaAnimal animal) {
            state.way = animal.traits().way();
            state.beat = Mth.lerp(part, animal.beatBefore, animal.beat);
            state.bend = Mth.lerp(part, animal.bendBefore, animal.bend);
            state.effort = animal.effort;
        } else {
            state.way = null;
        }
    }

    /** The big ones are far longer than their hit box. */
    @Override
    protected AABB getBoundingBoxForCulling(T mob, float part) {
        return mob instanceof SeaAnimal animal ? animal.sightBox() : super.getBoundingBoxForCulling(mob, part);
    }

    @Override
    protected void scale(SeaAnimalModel.State state, PoseStack pose) {
        float s = state.isBaby ? this.size * 0.5F : this.size;
        pose.scale(s, s, s);
    }
}
