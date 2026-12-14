package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.AF9Config;

import earth.terrarium.adastra.client.models.entities.vehicles.RocketModel;
import earth.terrarium.adastra.client.renderers.entities.vehicles.RocketRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import com.af9.core.compat.adastra.logistics.CargoRocket;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Draws the Cargo Rocket: Ad Astra's rocket model of the tier it counts as, tinted amber so that it is told apart on the
 * pad. (The model and its texture are Ad Astra's and are used from its own jar; only the tint is ours. The drawing follows
 * Ad Astra's {@code RocketRenderer}, MIT.)
 */
public class CargoRocketRenderer extends EntityRenderer<CargoRocket> {

    private static final float RED = 1.0F, GREEN = 0.72F, BLUE = 0.42F;

    private final EntityModel<?> model;

    public CargoRocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5F;
        this.model = rocketModel(context.bakeLayer(layer()));
    }

    /** Ad Astra's model class is declared for its own Rocket entity; the model itself only draws boxes. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static EntityModel<?> rocketModel(net.minecraft.client.model.geom.ModelPart root) {
        return new RocketModel(root);
    }

    private static ModelLayerLocation layer() {
        return switch (AF9Config.CARGO_ROCKET_TIER.get()) {
            case 1 -> RocketModel.TIER_1_LAYER;
            case 3 -> RocketModel.TIER_3_LAYER;
            case 4 -> RocketModel.TIER_4_LAYER;
            default -> RocketModel.TIER_2_LAYER;
        };
    }

    private static ResourceLocation texture() {
        return switch (AF9Config.CARGO_ROCKET_TIER.get()) {
            case 1 -> RocketRenderer.TIER_1_TEXTURE;
            case 3 -> RocketRenderer.TIER_3_TEXTURE;
            case 4 -> RocketRenderer.TIER_4_TEXTURE;
            default -> RocketRenderer.TIER_2_TEXTURE;
        };
    }

    @Override
    public ResourceLocation getTextureLocation(CargoRocket entity) {
        return texture();
    }

    @Override
    public void render(CargoRocket entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
        poseStack.pushPose();
        // the rocket shakes while it counts down and flies
        if (!Minecraft.getInstance().isPaused() && (entity.isLaunching() || entity.hasLaunched())) {
            entityYaw += (float) (entity.level().random.nextGaussian() * 0.3);
        }
        poseStack.translate(0.0F, 1.55F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - entityYaw));
        float xRot = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        poseStack.mulPose(Axis.ZP.rotationDegrees(-xRot));
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(entity)));
        model.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, RED, GREEN, BLUE, 1.0F);
        poseStack.popPose();
    }

    /** The item in the inventory, the hand and on the ground: the same model, the same tint. */
    public static class ItemRenderer extends BlockEntityWithoutLevelRenderer {

        private EntityModel<?> model;

        public ItemRenderer() {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffer,
                                 int packedLight, int packedOverlay) {
            if (model == null) model = new RocketModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(layer()));
            VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCullZOffset(texture()));
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(180));
            poseStack.translate(0.0, -1.501, 0.0);
            model.renderToBuffer(poseStack, consumer, packedLight, packedOverlay, RED, GREEN, BLUE, 1.0F);
            poseStack.popPose();
        }
    }
}
