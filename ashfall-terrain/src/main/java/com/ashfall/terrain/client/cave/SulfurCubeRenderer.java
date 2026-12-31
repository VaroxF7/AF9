package com.ashfall.terrain.client.cave;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.slime.SlimeModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.joml.Quaternionf;
import com.ashfall.terrain.entity.SulfurCube;
import com.ashfall.terrain.entity.TerraCaveAnimals;

/** Draws the Sulfur Cube: the boxes of a slime in its own skin, with the swallowed block in the place of the core. */
public final class SulfurCubeRenderer extends MobRenderer<SulfurCube, SulfurCubeRenderer.State, SlimeModel> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("ashfall_terrain", "textures/entity/sulfur_cube.png");
    /** the core of the slime model: its middle, in blocks from the model's top, and its width */
    private static final float CORE = 1.25F, CORE_WIDTH = 0.375F;
    private static final BlockDisplayContext INSIDE = BlockDisplayContext.create();

    /** What the picture of a cube is made from. */
    public static final class State extends LivingEntityRenderState {
        final BlockModelRenderState block = new BlockModelRenderState();
        boolean ball;
        int size = 1;
        float squish, fuse;
        Quaternionf roll = new Quaternionf();

        /** Lit TNT flashes white. */
        boolean flash() {
            return this.fuse > 0F && (int) Math.ceil(this.fuse) / 5 % 2 == 0;
        }
    }

    private final BlockModelResolver blocks;

    private SulfurCubeRenderer(EntityRendererProvider.Context context) {
        super(context, new Core(context.bakeLayer(ModelLayers.SLIME)), 0.25F);
        this.blocks = context.getBlockModelResolver();
        addLayer(new BlockInside(this));
        addLayer(new Jelly(this, context.getModelSet()));
    }

    public static void onRegister(RegisterEvent event) {
        EntityRendererProvider<SulfurCube> renderer = SulfurCubeRenderer::new;
        event.register(ClientRegistries.ENTITY_RENDERER, TerraCaveAnimals.SULFUR_CUBE.getId(), () -> renderer);
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return TEXTURE;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SulfurCube cube, State state, float partialTicks) {
        super.extractRenderState(cube, state, partialTicks);
        state.ball = cube.isBall();
        state.size = cube.getSize();
        state.squish = Mth.lerp(partialTicks, cube.oSquish, cube.squish);
        state.fuse = cube.fuse() > 0 ? cube.fuse() - partialTicks : 0F;
        if (state.ball) {
            state.roll = cube.roll(partialTicks);
            this.blocks.update(state.block, cube.block().get(), INSIDE);
        } else {
            state.block.clear();
        }
    }

    @Override
    protected float getShadowRadius(State state) {
        return 0.25F * state.size;
    }

    @Override
    protected void setupRotations(State state, PoseStack pose, float yaw, float scale) {
        if (state.ball) {
            float middle = state.boundingBoxHeight / 2F;
            pose.translate(0F, middle, 0F);
            pose.rotate(state.roll);
            pose.translate(0F, -middle, 0F);
        }
        super.setupRotations(state, pose, yaw, scale);
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        float size = state.size * 0.98F, squish = state.squish / (size * 0.5F + 1F), wide = 1F / (squish + 1F);
        if (state.fuse > 0F) wide *= 1F + 0.08F * Mth.square(1F - state.fuse / 120F); // about to go off
        pose.scale(wide * size, size / wide, wide * size);
    }

    @Override
    protected float getWhiteOverlayProgress(State state) {
        return state.flash() ? 0.7F : 0F;
    }

    /** Eyes, mouth and core; the swallowed block takes the place of the core. */
    private static final class Core extends SlimeModel {
        Core(ModelPart root) {
            super(root);
        }

        @Override
        public void setupAnim(EntityRenderState state) {
            super.setupAnim(state);
            root().getChild("cube").visible = !(state instanceof State cube && cube.ball);
        }
    }

    private static final class BlockInside extends RenderLayer<State, SlimeModel> {
        BlockInside(RenderLayerParent<State, SlimeModel> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector nodes, int light, State state, float yaw, float pitch) {
            if (!state.ball || state.isInvisible) return;
            pose.pushPose();
            pose.translate(0F, CORE, 0F);
            pose.scale(-CORE_WIDTH, -CORE_WIDTH, CORE_WIDTH);
            pose.translate(-0.5F, -0.5F, -0.5F);
            state.block.submit(pose, nodes, light, state.flash() ? OverlayTexture.pack(OverlayTexture.u(1F), 10) : OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
    }

    /** The see-through skin round it all, drawn after what is inside. */
    private static final class Jelly extends RenderLayer<State, SlimeModel> {
        private final SlimeModel model;

        Jelly(RenderLayerParent<State, SlimeModel> parent, EntityModelSet models) {
            super(parent);
            this.model = new SlimeModel(models.bakeLayer(ModelLayers.SLIME_OUTER));
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector nodes, int light, State state, float yaw, float pitch) {
            boolean outline = state.isInvisible && state.appearsGlowing();
            if (state.isInvisible && !outline) return;
            nodes.order(1).submitModel(this.model, state, pose, outline ? RenderTypes.outline(TEXTURE) : RenderTypes.entityTranslucent(TEXTURE), light,
                    LivingEntityRenderer.getOverlayCoords(state, 0F), state.outlineColor);
        }
    }
}
