package com.ashfall.lod.render;

import com.ashfall.lod.neoforge.AshfallLodMod;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

/**
 * The render pipelines of the LOD terrain. They go through the game's own renderer, so the same code draws on its
 * Vulkan and on its OpenGL backend.
 */
final class LodPipelines {

    enum Kind { OPAQUE, CUTOUT, TRANSLUCENT }

    static final VertexFormat DRAW_DATA = VertexFormat.builder(1).addAttribute("SectionOrigin", GpuFormat.RGBA32_SINT).build();
    static final GpuFormat QUAD_FORMAT = GpuFormat.RG32_UINT;
    static final GpuFormat FACE_FORMAT = GpuFormat.R32_UINT;
    static final GpuFormat BIOME_FORMAT = GpuFormat.RGBA8_UNORM;
    static final GpuFormat MASK_FORMAT = GpuFormat.R32_UINT;

    private static final BindGroupLayout TERRAIN = BindGroupLayout.builder()
            .withUniform("LodFrame", UniformType.UNIFORM_BUFFER)
            .withUniform("LodQuads", UniformType.TEXEL_BUFFER, QUAD_FORMAT)
            .withUniform("LodFaces", UniformType.TEXEL_BUFFER, FACE_FORMAT)
            .withUniform("LodBiomes", UniformType.TEXEL_BUFFER, BIOME_FORMAT)
            .withUniform("LodAtlas", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout MASK = BindGroupLayout.builder()
            .withUniform("LodMask", UniformType.TEXEL_BUFFER, MASK_FORMAT)
            .build();

    /** Index: kind * 4 + (masked ? 2 : 0) + (improved fog ? 1 : 0) */
    private static final RenderPipeline[] PIPELINES = new RenderPipeline[Kind.values().length * 4];

    static {
        for (Kind kind : Kind.values()) {
            for (int variant = 0; variant < 4; variant++) {
                PIPELINES[kind.ordinal() * 4 + variant] = create(kind, (variant & 2) != 0, (variant & 1) != 0);
            }
        }
    }

    private LodPipelines() {}

    private static RenderPipeline create(Kind kind, boolean masked, boolean improvedFog) {
        String name = "pipeline/lod_" + kind.name().toLowerCase(java.util.Locale.ROOT) + (masked ? "_masked" : "") + (improvedFog ? "_improved_fog" : "");
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, name))
                .withVertexShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_terrain"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_terrain"))
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                .withBindGroupLayout(TERRAIN)
                .withVertexBinding(0, DRAW_DATA)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withColorTargetState(kind == Kind.TRANSLUCENT ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT)
                // Next to the game's own chunks the LOD is cut open, so its inside has to be closed as well.
                .withCull(!masked);
        if (masked) {
            builder.withBindGroupLayout(MASK).withShaderDefine("VANILLA_MASK");
        }
        if (kind != Kind.OPAQUE) {
            builder.withShaderDefine("SEE_THROUGH");
        }
        if (kind == Kind.CUTOUT) {
            builder.withShaderDefine("ALPHA_CUTOUT", 0.5f);
        }
        if (improvedFog) {
            builder.withSnippet(RenderPipelines.IMPROVED_FOG_SNIPPET);
        }
        return builder.build();
    }

    static RenderPipeline get(Kind kind, boolean masked, boolean improvedFog) {
        return PIPELINES[kind.ordinal() * 4 + (masked ? 2 : 0) + (improvedFog ? 1 : 0)];
    }

    static void register(RegisterRenderPipelinesEvent event) {
        for (RenderPipeline pipeline : PIPELINES) {
            event.registerStaticPipeline(pipeline, RenderPassLayouts.COLOR_DEPTH);
        }
    }
}
