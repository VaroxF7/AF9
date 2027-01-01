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

    enum Kind {
        OPAQUE, CUTOUT, TRANSLUCENT;

        /**
         * @param masked whether the faces lie next to the game's own chunks. There the LOD is cut open, so its inside has to be closed
         *               as well. Not that of plants: the dark lower side of flat ones, like leaf litter, would show through the upper one
         * @return whether faces are left out that point away from the camera
         */
        boolean culls(boolean masked) {
            return !masked || this == CUTOUT;
        }
    }

    static final VertexFormat DRAW_DATA = VertexFormat.builder(1).addAttribute("SectionOrigin", GpuFormat.RGBA32_SINT).build();
    static final GpuFormat QUAD_FORMAT = GpuFormat.RG32_UINT;
    static final GpuFormat CORNER_FORMAT = GpuFormat.R8_UINT;
    static final GpuFormat FACE_FORMAT = GpuFormat.R32_UINT;
    static final GpuFormat BIOME_FORMAT = GpuFormat.RGBA8_UNORM;
    static final GpuFormat MASK_FORMAT = GpuFormat.R32_UINT;
    static final GpuFormat VISIBLE_FORMAT = GpuFormat.RG32_UINT;
    static final GpuFormat DRAWS_FORMAT = GpuFormat.RGBA32_UINT;
    static final GpuFormat SECTION_FORMAT = GpuFormat.RGBA32_SINT;

    /** One entry per face, see {@link PackMesher}. {@link PackShaders} teaches the shaders of packs to read it. */
    static final VertexFormat PACK_QUAD = VertexFormat.builder(1)
            .addAttribute("LodQuad", GpuFormat.RGBA32_UINT)
            .addAttribute("LodQuadMore", GpuFormat.R32_UINT)
            .build();

    private static final BindGroupLayout TERRAIN = BindGroupLayout.builder()
            .withUniform("LodFrame", UniformType.UNIFORM_BUFFER)
            .withUniform("LodQuads", UniformType.TEXEL_BUFFER, QUAD_FORMAT)
            .withUniform("LodCorners", UniformType.TEXEL_BUFFER, CORNER_FORMAT)
            .withUniform("LodFaces", UniformType.TEXEL_BUFFER, FACE_FORMAT)
            .withUniform("LodBiomes", UniformType.TEXEL_BUFFER, BIOME_FORMAT)
            .withUniform("LodAtlas", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout MASK = BindGroupLayout.builder()
            .withUniform("LodMask", UniformType.TEXEL_BUFFER, MASK_FORMAT)
            .build();

    /** Only when the graphics card itself chose what to draw, see {@link GpuCulling}. */
    private static final BindGroupLayout CHOSEN = BindGroupLayout.builder()
            .withUniform("LodVisible", UniformType.TEXEL_BUFFER, VISIBLE_FORMAT)
            .withUniform("LodSections", UniformType.TEXEL_BUFFER, SECTION_FORMAT)
            .withUniform("LodDraws", UniformType.TEXEL_BUFFER, DRAWS_FORMAT)
            .build();

    /** Index: (chosen by the graphics card ? 12 : 0) + kind * 4 + (masked ? 2 : 0) + (improved fog ? 1 : 0) */
    private static final RenderPipeline[] PIPELINES = new RenderPipeline[Kind.values().length * 8];

    /** Index: kind * 2 + (masked ? 1 : 0) */
    private static final RenderPipeline[] FOR_PACKS = new RenderPipeline[Kind.values().length * 2];

    static {
        for (Kind kind : Kind.values()) {
            for (int variant = 0; variant < 4; variant++) {
                PIPELINES[kind.ordinal() * 4 + variant] = create(kind, (variant & 2) != 0, (variant & 1) != 0, false);
                PIPELINES[PIPELINES.length / 2 + kind.ordinal() * 4 + variant] = create(kind, (variant & 2) != 0, (variant & 1) != 0, true);
            }
            FOR_PACKS[kind.ordinal() * 2] = createForPacks(kind, false);
            FOR_PACKS[kind.ordinal() * 2 + 1] = createForPacks(kind, true);
        }
    }

    private LodPipelines() {}

    static ColorTargetState color(Kind kind) {
        return kind == Kind.TRANSLUCENT ? new ColorTargetState(BlendFunction.TRANSLUCENT) : ColorTargetState.DEFAULT;
    }

    private static RenderPipeline create(Kind kind, boolean masked, boolean improvedFog, boolean chosen) {
        String name = "pipeline/lod_" + kind.name().toLowerCase(java.util.Locale.ROOT) + (masked ? "_masked" : "") + (improvedFog ? "_improved_fog" : "") + (chosen ? "_chosen" : "");
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, name))
                .withVertexShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_terrain"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_terrain"))
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                .withBindGroupLayout(TERRAIN)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withColorTargetState(color(kind))
                .withCull(kind.culls(masked));
        if (chosen) {
            builder.withBindGroupLayout(CHOSEN).withShaderDefine("CHOSEN");
        } else {
            builder.withVertexBinding(0, DRAW_DATA);
        }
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

    private static RenderPipeline createForPacks(Kind kind, boolean masked) {
        String name = "pipeline/lod_pack_" + kind.name().toLowerCase(java.util.Locale.ROOT) + (masked ? "_masked" : "");
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, name))
                .withVertexShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_pack_terrain"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "core/lod_pack_terrain"))
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
                .withVertexBinding(0, PACK_QUAD)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withColorTargetState(color(kind))
                .withCull(kind.culls(masked));
        if (kind == Kind.CUTOUT) {
            builder.withShaderDefine("ALPHA_CUTOUT", 0.5f);
        }
        return builder.build();
    }

    /** @return the pipeline for use with a shader pack, which Iris draws with the shaders of the pack */
    static RenderPipeline forPacks(Kind kind, boolean masked) {
        return FOR_PACKS[kind.ordinal() * 2 + (masked ? 1 : 0)];
    }

    static RenderPipeline get(Kind kind, boolean masked, boolean improvedFog, boolean chosen) {
        return PIPELINES[(chosen ? PIPELINES.length / 2 : 0) + kind.ordinal() * 4 + (masked ? 2 : 0) + (improvedFog ? 1 : 0)];
    }

    static void register(RegisterRenderPipelinesEvent event) {
        for (RenderPipeline pipeline : PIPELINES) {
            event.registerStaticPipeline(pipeline, RenderPassLayouts.COLOR_DEPTH);
        }
        for (RenderPipeline pipeline : FOR_PACKS) {
            event.registerStaticPipeline(pipeline, RenderPassLayouts.COLOR_DEPTH);
        }
    }
}
