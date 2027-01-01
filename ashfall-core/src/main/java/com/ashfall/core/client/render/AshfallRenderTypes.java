package com.ashfall.core.client.render;

import com.ashfall.core.AshfallCore;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

/**
 * Ashfall's render types (client). The light ring's glow and its lightning are see-through light: they test depth (walls in
 * front hide them) but never write it, so nothing drawn after them disappears behind the glow (GT's frames, glass and
 * other see-through blocks did, with GT's light ring type).
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID, value = Dist.CLIENT)
public final class AshfallRenderTypes {

    /** A plain white texture, for coloured meshes drawn with a textured render type. */
    public static final Identifier WHITE = AshfallCore.id("textures/misc/white.png");

    private static final RenderPipeline RING_PIPELINE = light("light_ring", BlendFunction.TRANSLUCENT, false);
    private static final RenderPipeline GLOW_PIPELINE = light("light_ring_glow", BlendFunction.LIGHTNING, false);
    private static final RenderPipeline LIGHTNING_PIPELINE = light("lightning", BlendFunction.LIGHTNING, true);

    /** The ring's tori: quads, blended, both sides, colour only. */
    public static final RenderType LIGHT_RING = type("ashfall_light_ring", RING_PIPELINE);

    /**
     * A hot ring's glow ({@code ILightRingMachine.ringGlow()} above 1): as {@link #LIGHT_RING} but added light, so the
     * layers add up and burn out to the colour.
     */
    public static final RenderType LIGHT_RING_GLOW = type("ashfall_light_ring_glow", GLOW_PIPELINE);

    /**
     * The ring's tori with a shader pack: in lightning's shader, which a pack replaces with its lightning program and
     * lights up (with vanilla's colour shader, a pack draws it as plain unlit geometry).
     */
    public static final RenderType SHADER_RING = type("ashfall_shader_ring", LIGHTNING_PIPELINE);

    /** The lightning: quads, added light (vanilla lightning's blend), both sides, colour only. */
    public static final RenderType LIGHTNING = type("ashfall_lightning", LIGHTNING_PIPELINE);

    private static final EntityRenderPipelineVariant BLOOM = new EntityRenderPipelineVariant("ashfall_coil_bloom",
            new ColorTargetState(BlendFunction.LIGHTNING), new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false),
            EntityRenderPipelineVariant.Lighting.NONE, true, true, false, false, false, true, false, false, true);

    /**
     * A coil's bloom layer over the coil band: the bloom textures are opaque (black where nothing glows), so they are
     * added to the coil, never blended over it (blended, they painted the whole band black while the machine ran).
     */
    public static final RenderType COIL_BLOOM = RenderType.create("ashfall_coil_bloom",
            RenderSetup.builder(stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(BLOOM, stage)))
                    .withTexture("Sampler0", TextureAtlas.LOCATION_BLOCKS)
                    .useOverlay()
                    .sortOnUpload()
                    .createRenderSetup());

    private AshfallRenderTypes() {}

    private static RenderPipeline light(String name, BlendFunction blend, boolean lightningShader) {
        String shader = lightningShader ? "core/rendertype_lightning" : "core/position_color";
        return RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                .withLocation(AshfallCore.id("pipeline/" + name))
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull(false)
                .withColorTargetState(new ColorTargetState(blend))
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                .build();
    }

    private static RenderType type(String name, RenderPipeline pipeline) {
        return RenderType.create(name, RenderSetup.nonOitBuilder(pipeline).createRenderSetup());
    }

    @SubscribeEvent
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        event.registerStaticPipeline(RING_PIPELINE, RenderPassLayouts.COLOR_DEPTH);
        event.registerStaticPipeline(GLOW_PIPELINE, RenderPassLayouts.COLOR_DEPTH);
        event.registerStaticPipeline(LIGHTNING_PIPELINE, RenderPassLayouts.COLOR_DEPTH);
    }
}
