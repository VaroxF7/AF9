package novigen.client.sea;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import novigen.api.NovigenApi;
import novigen.entity.NovigenSeaAnimals;

/** Draws an animal of {@link NovigenSeaAnimals} with a {@link SeaAnimalModel}, larger or smaller than its texture says. */
public class SeaAnimalRenderer<T extends Mob> extends MobRenderer<T, SeaAnimalModel<T>> {

    private final ResourceLocation texture;
    private final float size;

    SeaAnimalRenderer(EntityRendererProvider.Context context, String name, float size, boolean seeThrough) {
        super(context, new SeaAnimalModel<>(context.bakeLayer(layer(name)), name, seeThrough), 0.0F);
        this.texture = new ResourceLocation(NovigenApi.MOD_ID, "textures/entity/sea/" + name + ".png");
        this.size = size;
    }

    static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(new ResourceLocation(NovigenApi.MOD_ID, name), "main");
    }

    @Override
    public ResourceLocation getTextureLocation(T mob) {
        return this.texture;
    }

    @Override
    protected void scale(T mob, PoseStack pose, float part) {
        float s = mob.isBaby() ? this.size * 0.5F : this.size;
        pose.scale(s, s, s);
    }
}
