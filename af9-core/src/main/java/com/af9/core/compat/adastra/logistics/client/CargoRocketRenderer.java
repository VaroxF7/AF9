package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.CargoRocket;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Draws the Cargo Rocket: the AF9 Saturn V style model ({@code assets/af9/models/rocket/af9/saturn_t6.obj}, loaded through the
 * {@code forge:obj} model {@code af9:entity/cargo_rocket_obj}), drawn 19.2 blocks tall (4 times Ad Astra's rocket). The drawing of the
 * shake, yaw and pitch follows Ad Astra's {@code RocketRenderer}, MIT.
 */
public class CargoRocketRenderer extends EntityRenderer<CargoRocket> {

    /** The baked OBJ model; registered with {@link AdAstraLogisticsClient}. */
    public static final ResourceLocation MODEL = new ResourceLocation("af9", "entity/cargo_rocket_obj");
    /** The model is 16.4 blocks tall; the entity is drawn 4 times Ad Astra's rocket size (19.2 blocks). */
    private static final float SCALE = 4.0F * 4.8F / 16.4F;
    /** The item keeps the old size, its display transforms were made for a 4.8 block rocket. */
    private static final float ITEM_SCALE = 4.8F / 16.4F;

    public CargoRocketRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5F;
    }

    private static void drawModel(PoseStack poseStack, MultiBufferSource buffer, int packedLight, int packedOverlay, float scale) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(MODEL);
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);
        mc.getBlockRenderer().getModelRenderer().renderModel(poseStack.last(), consumer, null, model, 1.0F, 1.0F, 1.0F, packedLight, packedOverlay);
        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(CargoRocket entity) {
        return InventoryMenu.BLOCK_ATLAS;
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
        poseStack.translate(0.0F, -1.5F, 0.0F);   // the pivot sits 1.5 blocks above the base, as in Ad Astra's model
        drawModel(poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY, SCALE);
        poseStack.popPose();
    }

    /** The item in the inventory, the hand and on the ground: the same model. */
    public static class ItemRenderer extends BlockEntityWithoutLevelRenderer {

        public ItemRenderer() {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffer,
                                 int packedLight, int packedOverlay) {
            poseStack.pushPose();
            drawModel(poseStack, buffer, packedLight, packedOverlay, ITEM_SCALE);
            poseStack.popPose();
        }
    }
}
