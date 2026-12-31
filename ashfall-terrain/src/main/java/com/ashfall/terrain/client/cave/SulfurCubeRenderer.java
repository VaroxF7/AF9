package com.ashfall.terrain.client.cave;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.SlimeModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SlimeOuterLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.model.data.ModelData;
import com.ashfall.terrain.entity.TerraCaveAnimals;
import com.ashfall.terrain.entity.SulfurCube;

/** Draws the Sulfur Cube: the boxes of a slime in its own skin, with the swallowed block in the place of the core. */
public final class SulfurCubeRenderer extends MobRenderer<SulfurCube, SlimeModel<SulfurCube>> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("ashfall_terrain", "textures/entity/sulfur_cube.png");
    /** the core of the slime model: its middle, in blocks from the model's top, and its width */
    private static final float CORE = 1.25F, CORE_WIDTH = 0.375F;

    private SulfurCubeRenderer(EntityRendererProvider.Context context) {
        super(context, new SlimeModel<>(context.bakeLayer(ModelLayers.SLIME)), 0.25F);
        addLayer(new BlockInside(this)); // before the jelly, which would hide what is drawn after it
        addLayer(new SlimeOuterLayer<>(this, context.getModelSet()));
    }

    public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TerraCaveAnimals.SULFUR_CUBE.get(), SulfurCubeRenderer::new);
    }

    @Override
    public ResourceLocation getTextureLocation(SulfurCube cube) {
        return TEXTURE;
    }

    @Override
    public void render(SulfurCube cube, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
        this.shadowRadius = 0.25F * cube.getSize();
        getModel().root().getChild("cube").visible = !cube.isBall();
        super.render(cube, yaw, partialTicks, pose, buffers, light);
    }

    @Override
    protected void setupRotations(SulfurCube cube, PoseStack pose, float age, float yaw, float partialTicks) {
        if (cube.isBall()) {
            float middle = cube.getBbHeight() / 2F;
            pose.translate(0F, middle, 0F);
            pose.mulPose(cube.roll(partialTicks));
            pose.translate(0F, -middle, 0F);
        }
        super.setupRotations(cube, pose, age, yaw, partialTicks);
    }

    @Override
    protected void scale(SulfurCube cube, PoseStack pose, float partialTicks) {
        float size = cube.getSize() * 0.98F, squish = Mth.lerp(partialTicks, cube.oSquish, cube.squish) / (size * 0.5F + 1F), wide = 1F / (squish + 1F);
        if (cube.fuse() > 0) wide *= 1F + 0.08F * Mth.square(1F - (cube.fuse() - partialTicks) / 120F); // about to go off
        pose.scale(wide * size, size / wide, wide * size);
    }

    /** Lit TNT flashes white. */
    @Override
    protected float getWhiteOverlayProgress(SulfurCube cube, float partialTicks) {
        return cube.fuse() > 0 && cube.fuse() / 5 % 2 == 0 ? 0.7F : 0F;
    }

    private static final class BlockInside extends RenderLayer<SulfurCube, SlimeModel<SulfurCube>> {
        BlockInside(RenderLayerParent<SulfurCube, SlimeModel<SulfurCube>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, SulfurCube cube, float limbSwing, float limbSwingAmount, float partialTicks, float age,
                float headYaw, float headPitch) {
            if (!cube.isBall() || cube.isInvisible()) return;
            pose.pushPose();
            pose.translate(0F, CORE, 0F);
            pose.scale(-CORE_WIDTH, -CORE_WIDTH, CORE_WIDTH);
            pose.translate(-0.5F, -0.5F, -0.5F);
            // a type of its own: the game draws its shared block types after all others, which would be behind the jelly
            RenderType type = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
            int overlay = cube.fuse() > 0 && cube.fuse() / 5 % 2 == 0 ? OverlayTexture.pack(OverlayTexture.u(1F), 10) : OverlayTexture.NO_OVERLAY;
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(cube.block().get(), pose, any -> buffers.getBuffer(type), light, overlay, ModelData.EMPTY, null);
            pose.popPose();
        }
    }
}
