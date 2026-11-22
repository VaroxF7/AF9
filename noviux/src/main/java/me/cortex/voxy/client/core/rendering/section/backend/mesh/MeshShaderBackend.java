package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import me.cortex.voxy.client.RenderStatistics;
import me.cortex.voxy.client.VoxyClient;
import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.gl.Capabilities;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlVertexArray;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.model.ModelStore;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.util.DownloadStream;
import me.cortex.voxy.client.core.rendering.util.LightmapLutUbo;
import me.cortex.voxy.client.core.rendering.util.SharedIndexBuffer;
import me.cortex.voxy.client.core.rendering.util.UploadStream;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.forge.VanillaCull;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import java.util.List;

import static org.lwjgl.opengl.ARBIndirectParameters.GL_PARAMETER_BUFFER_ARB;
import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL14C.glBlendFuncSeparate;
import static org.lwjgl.opengl.GL15C.GL_ELEMENT_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL30C.glBindBufferBase;
import static org.lwjgl.opengl.GL30C.glBindBufferRange;
import static org.lwjgl.opengl.GL30C.glBindVertexArray;
import static org.lwjgl.opengl.GL31C.GL_UNIFORM_BUFFER;
import static org.lwjgl.opengl.GL32C.GL_FIRST_VERTEX_CONVENTION;
import static org.lwjgl.opengl.GL32C.glProvokingVertex;
import static org.lwjgl.opengl.GL33C.glBindSampler;
import static org.lwjgl.opengl.GL33C.glDeleteSamplers;
import static org.lwjgl.opengl.GL33C.glGenSamplers;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.*;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.NVRepresentativeFragmentTest.GL_REPRESENTATIVE_FRAGMENT_TEST_NV;

/**
 * Hardware Mesh Shader backend targeting NVIDIA RTX GPUs (GL_NV_mesh_shader)
 * and supporting opportunistic GL_EXT_mesh_shader dispatch. Features:
 * <ul>
 *     <li>32-run Warp32 task batching + 3D Morton-clustered per-meshlet AABB frustum &amp; 1-tap ARB_texture_filter_minmax Hi-Z culling;</li>
 *     <li>GL_NV_fragment_shader_barycentric UV attribute stripping (-33% vertex export bandwidth, optional -Dnoviux.meshSingleTri=true);</li>
 *     <li>Zero-LDS Warp32 per-quad backface, 6-plane frustum (Standard-Z + Reverse-Z), and conservative sub-pixel culling;</li>
 *     <li>True hardware Early-Z Far-Solid pass ({@code layout(early_fragment_tests) in;}, zero discard, zero depthTex/alpha fetch);</li>
 *     <li>Full compatibility with both NormalRenderPipeline and Iris/Neovis shader packs (voxy_emitFragment + TAA_PATCH).</li>
 * </ul>
 */
public class MeshShaderBackend extends AbstractSectionRenderer<MeshViewport, BasicSectionGeometryData> {
    private static final int TRANSLUCENT_WRITE_BASE = 1024;
    private static final int STATISTICS_BUFFER_BINDING = 8;

    private final AbstractRenderPipeline pipeline;
    private final boolean useExtMesh;
    private final int meshletQuads;
    private final boolean useFarSplit;
    private final boolean useSubpixelCull;
    private final boolean useBarycentricUv;
    private final boolean useSingleTri;
    private final boolean useHizMinmax;
    private final int maxTaskChunk;

    private final Shader prepShader;
    private final Shader cullShader;
    private final Shader commandGenShader;
    private final Shader prefixSumShader;
    private final Shader finalizeShader;
    private final Shader translucentGenShader;

    private final Shader nearOpaqueShader;
    private final Shader farSolidOpaqueShader;
    private final Shader farCutoutOpaqueShader;
    private final Shader translucentShader;
    private final boolean nearOpaquePatched;
    private final boolean farSolidPatched;
    private final boolean farCutoutPatched;
    private final boolean translucentPatched;
    private final LightmapLutUbo lightmapLut;
    private final int hizSampler = glGenSamplers();

    private final GlBuffer uniform = new GlBuffer(1024).zero();
    private final GlBuffer distanceCountBuffer = new GlBuffer((long) (TRANSLUCENT_WRITE_BASE + MeshViewport.TRANSLUCENT_CAP) * 4L).zero();
    private final GlBuffer statisticsBuffer = new GlBuffer(1024).zero();

    public MeshShaderBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(modelStore, geometryData);
        this.pipeline = pipeline;

        boolean nvAvail = ExtMeshShaderDispatch.isNvMeshShaderAvailable();
        boolean extAvail = ExtMeshShaderDispatch.isExtMeshShaderAvailable();
        if (!nvAvail && !extAvail) {
            throw new IllegalStateException("Neither GL_NV_mesh_shader nor GL_EXT_mesh_shader is available");
        }
        this.useExtMesh = !nvAvail && extAvail;

        this.meshletQuads = parseMeshletQuads(System.getProperty("noviux.meshletQuads"));
        this.useFarSplit = parseBoolProperty("noviux.meshFarSplit", true);
        this.useSubpixelCull = parseBoolProperty("noviux.meshSubpixelCull", true);
        this.useBarycentricUv = Capabilities.INSTANCE.nvBarryCoords && parseBoolProperty("noviux.meshBarycentric", true);
        this.useSingleTri = this.useBarycentricUv && parseBoolProperty("noviux.meshSingleTri", false);
        this.useHizMinmax = HierarchicalOcclusionTraverser.isHizMinmaxEnabled();
        int maxTasks = ExtMeshShaderDispatch.maxDrawMeshTasksCount();
        this.maxTaskChunk = maxTasks > 0 ? Math.min(65_535, maxTasks) : 65_535;

        HierarchicalOcclusionTraverser.configureHizSampler(this.hizSampler, pipeline.isReverseZ());

        this.prepShader = Shader.make()
                .add(ShaderType.COMPUTE, "voxy:lod/mesh/mesh_prep.comp")
                .compile();

        this.cullShader = Shader.make()
                .add(ShaderType.VERTEX, "voxy:lod/gl46/cull/raster.vert")
                .add(ShaderType.FRAGMENT, "voxy:lod/gl46/cull/raster.frag")
                .compile();

        this.commandGenShader = Shader.make()
                .defineIf("HAS_SUBGROUP", Capabilities.INSTANCE.subgroup)
                .define("FAR_SOLID_BASE", MeshViewport.FAR_SOLID_BASE)
                .define("FAR_SOLID_CAP", MeshViewport.FAR_SOLID_CAP)
                .define("FAR_CUTOUT_BASE", MeshViewport.FAR_CUTOUT_BASE)
                .define("FAR_CUTOUT_CAP", MeshViewport.FAR_CUTOUT_CAP)
                .define("NEAR_OPAQUE_BASE", MeshViewport.NEAR_OPAQUE_BASE)
                .define("NEAR_OPAQUE_CAP", MeshViewport.NEAR_OPAQUE_CAP)
                .define("TEMPORAL_FAR_SOLID_BASE", MeshViewport.TEMPORAL_FAR_SOLID_BASE)
                .define("TEMPORAL_FAR_SOLID_CAP", MeshViewport.TEMPORAL_FAR_SOLID_CAP)
                .define("TEMPORAL_FAR_CUTOUT_BASE", MeshViewport.TEMPORAL_FAR_CUTOUT_BASE)
                .define("TEMPORAL_FAR_CUTOUT_CAP", MeshViewport.TEMPORAL_FAR_CUTOUT_CAP)
                .define("TEMPORAL_NEAR_BASE", MeshViewport.TEMPORAL_NEAR_BASE)
                .define("TEMPORAL_NEAR_CAP", MeshViewport.TEMPORAL_NEAR_CAP)
                .define("TRANSLUCENT_WRITE_BASE", TRANSLUCENT_WRITE_BASE)
                .define("TRANSLUCENT_CAP", MeshViewport.TRANSLUCENT_CAP)
                .define("TRANSLUCENT_DISTANCE_BUFFER_BINDING", 6)
                .defineIf("HAS_STATISTICS", RenderStatistics.enabled)
                .defineIf("STATISTICS_BUFFER_BINDING", RenderStatistics.enabled, STATISTICS_BUFFER_BINDING)
                .add(ShaderType.COMPUTE, "voxy:lod/mesh/mesh_cmdgen.comp")
                .compile();

        this.prefixSumShader = Shader.make()
                .add(ShaderType.COMPUTE, Capabilities.INSTANCE.subgroup ? "voxy:util/prefixsum/inital3.comp" : "voxy:util/prefixsum/simple.comp")
                .define("IO_BUFFER", 0)
                .compile();

        this.finalizeShader = Shader.make()
                .defineIf("USE_EXT_MESH_SHADER", this.useExtMesh)
                .define("MAX_TASK_CHUNK", this.maxTaskChunk)
                .define("FAR_SOLID_BASE", MeshViewport.FAR_SOLID_BASE)
                .define("FAR_SOLID_CAP", MeshViewport.FAR_SOLID_CAP)
                .define("FAR_CUTOUT_BASE", MeshViewport.FAR_CUTOUT_BASE)
                .define("FAR_CUTOUT_CAP", MeshViewport.FAR_CUTOUT_CAP)
                .define("NEAR_OPAQUE_BASE", MeshViewport.NEAR_OPAQUE_BASE)
                .define("NEAR_OPAQUE_CAP", MeshViewport.NEAR_OPAQUE_CAP)
                .define("TEMPORAL_FAR_SOLID_BASE", MeshViewport.TEMPORAL_FAR_SOLID_BASE)
                .define("TEMPORAL_FAR_SOLID_CAP", MeshViewport.TEMPORAL_FAR_SOLID_CAP)
                .define("TEMPORAL_FAR_CUTOUT_BASE", MeshViewport.TEMPORAL_FAR_CUTOUT_BASE)
                .define("TEMPORAL_FAR_CUTOUT_CAP", MeshViewport.TEMPORAL_FAR_CUTOUT_CAP)
                .define("TEMPORAL_NEAR_BASE", MeshViewport.TEMPORAL_NEAR_BASE)
                .define("TEMPORAL_NEAR_CAP", MeshViewport.TEMPORAL_NEAR_CAP)
                .define("TRANSLUCENT_BASE", MeshViewport.TRANSLUCENT_BASE)
                .define("TRANSLUCENT_CAP", MeshViewport.TRANSLUCENT_CAP)
                .add(ShaderType.COMPUTE, "voxy:lod/mesh/mesh_finalize.comp")
                .compile();

        this.translucentGenShader = Shader.make()
                .define("TRANSLUCENT_WRITE_BASE", TRANSLUCENT_WRITE_BASE)
                .define("TRANSLUCENT_DISTANCE_BUFFER_BINDING", 5)
                .define("TRANSLUCENT_BASE", MeshViewport.TRANSLUCENT_BASE)
                .define("TRANSLUCENT_CAP", MeshViewport.TRANSLUCENT_CAP)
                .add(ShaderType.COMPUTE, "voxy:lod/mesh/mesh_buildtranslucents.comp")
                .compile();

        String taskSrc = ShaderLoader.parse("voxy:lod/mesh/meshlet.task");
        String meshSrc = ShaderLoader.parse("voxy:lod/mesh/meshlet.mesh");
        String taa = pipeline.taaFunction("taaShift");
        if (taa != null) {
            meshSrc = meshSrc + "\n" + taa;
        }
        var level = Minecraft.getInstance().level;
        boolean darkenedTinting = level != null && level.effects().constantAmbientLight();
        boolean reverseZ = pipeline.isReverseZ();

        int maxVerts = this.useSingleTri ? this.meshletQuads * 3 : this.meshletQuads * 4;
        int maxPrims = this.useSingleTri ? this.meshletQuads : this.meshletQuads * 2;

        Shader.Builder<Shader> baseBuilder = Shader.make()
                .defineIf("USE_EXT_MESH_SHADER", this.useExtMesh)
                .defineIf("USE_REVERSE_Z", reverseZ)
                .defineIf("USE_HIZ_MINMAX", this.useHizMinmax)
                .defineIf("SUBPIXEL_CULL", this.useSubpixelCull)
                .defineIf("USE_BARYCENTRIC_UV", this.useBarycentricUv)
                .defineIf("USE_SINGLE_TRI", this.useSingleTri)
                .define("MESHLET_QUADS", this.meshletQuads)
                .define("MESHLET_VERTICES", maxVerts)
                .define("MESHLET_PRIMITIVES", maxPrims)
                .define("MAX_TASK_CHUNK", this.maxTaskChunk)
                .defineIf("TAA_PATCH", taa != null)
                .defineIf("DARKENED_TINTING", darkenedTinting)
                .addSource(ShaderType.TASK, taskSrc)
                .addSource(ShaderType.MESH, meshSrc);

        String baseFrag = ShaderLoader.parse("voxy:lod/mesh/meshlet.frag");
        String opaqueFrag = pipeline.patchOpaqueShader(this, baseFrag);
        opaqueFrag = opaqueFrag == null ? baseFrag : opaqueFrag;

        CompiledVariant nearCompiled = compileMeshProgram(baseBuilder, opaqueFrag, baseFrag, true, false);
        this.nearOpaqueShader = nearCompiled.shader;
        this.nearOpaquePatched = nearCompiled.patched;

        if (this.useFarSplit) {
            CompiledVariant farSolidCompiled = compileMeshProgram(baseBuilder, opaqueFrag, baseFrag, false, true);
            this.farSolidOpaqueShader = farSolidCompiled.shader;
            this.farSolidPatched = farSolidCompiled.patched;

            CompiledVariant farCutoutCompiled = compileMeshProgram(baseBuilder, opaqueFrag, baseFrag, false, false);
            this.farCutoutOpaqueShader = farCutoutCompiled.shader;
            this.farCutoutPatched = farCutoutCompiled.patched;
        } else {
            this.farSolidOpaqueShader = this.nearOpaqueShader;
            this.farSolidPatched = this.nearOpaquePatched;
            this.farCutoutOpaqueShader = this.nearOpaqueShader;
            this.farCutoutPatched = this.nearOpaquePatched;
        }

        String transFrag = pipeline.patchTranslucentShader(this, baseFrag);
        if (transFrag != null) {
            CompiledVariant transCompiled = compileMeshProgram(baseBuilder, transFrag, baseFrag, true, false);
            this.translucentShader = transCompiled.shader;
            this.translucentPatched = transCompiled.patched;
        } else {
            this.translucentShader = this.nearOpaqueShader;
            this.translucentPatched = this.nearOpaquePatched;
        }

        boolean needsLut = !this.nearOpaquePatched || !this.farSolidPatched || !this.farCutoutPatched || !this.translucentPatched;
        this.lightmapLut = needsLut ? new LightmapLutUbo() : null;

        Logger.info("MeshShaderBackend active: api=" + (this.useExtMesh ? "EXT" : "NV")
                + " warp32TaskBatch=32"
                + " meshletQuads=" + this.meshletQuads
                + " farEarlyZ=" + this.useFarSplit
                + " subpixelCull=" + this.useSubpixelCull
                + " barycentricUv=" + this.useBarycentricUv
                + " singleTri=" + this.useSingleTri
                + " hizMinmax=" + this.useHizMinmax
                + " reverseZ=" + reverseZ
                + " patched=" + this.nearOpaquePatched);
    }

    private record CompiledVariant(Shader shader, boolean patched) {}

    private static CompiledVariant compileMeshProgram(
            Shader.Builder<Shader> baseBuilder,
            String candidateFrag,
            String fallbackFrag,
            boolean checkDepthBound,
            boolean farSolidEarlyZ
    ) {
        boolean patched = candidateFrag != fallbackFrag;
        try {
            Shader compiled = baseBuilder.clone()
                    .defineIf("PATCHED_SHADER", patched)
                    .defineIf("CHECK_DEPTH_BOUND", checkDepthBound)
                    .defineIf("FAR_SOLID_EARLYZ", farSolidEarlyZ)
                    .addSource(ShaderType.FRAGMENT, candidateFrag)
                    .compile();
            return new CompiledVariant(compiled, patched);
        } catch (RuntimeException e) {
            if (patched) {
                Logger.error("Failed to compile patched mesh fragment shader, falling back to unpatched normal path", e);
                return compileMeshProgram(baseBuilder, fallbackFrag, fallbackFrag, checkDepthBound, farSolidEarlyZ);
            }
            throw e;
        }
    }

    public static int parseMeshletQuads(String raw) {
        if (raw == null || raw.isBlank()) {
            return 32;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return 32;
        }
        return (parsed == 16 || parsed == 32) ? parsed : 32;
    }

    private static boolean parseBoolProperty(String key, boolean defaultVal) {
        String raw = System.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return defaultVal;
        }
        return Boolean.parseBoolean(raw.trim());
    }

    public static float computeFarSplitDistanceSq(float vanillaRdBlocks, boolean farSplitEnabled, boolean depthBoundEmpty) {
        if (!farSplitEnabled) {
            return 1.0e30f;
        }
        if (depthBoundEmpty) {
            return -1.0f;
        }
        double h = Math.max(0.0f, vanillaRdBlocks) + 17.0 * Math.sqrt(2.0);
        double v = Math.max(0.0f, vanillaRdBlocks) + 17.0;
        double d = Math.sqrt(h * h + v * v) + 32.0;
        return (float) (d * d);
    }

    private void uploadUniformBuffer(MeshViewport viewport, boolean enableHizCull) {
        long ptr = UploadStream.INSTANCE.upload(this.uniform, 0, 1024);

        var mat = new Matrix4f(viewport.MVP);
        mat.translate(-viewport.innerTranslation.x, -viewport.innerTranslation.y, -viewport.innerTranslation.z);
        mat.getToAddress(ptr);
        ptr += 64L;

        viewport.section.getToAddress(ptr);
        ptr += 12L;

        if (viewport.frameId < 0) {
            Logger.error("Frame ID negative, this will cause things to break, wrapping around");
            viewport.frameId &= 0x7fffffff;
        }
        MemoryUtil.memPutInt(ptr, viewport.frameId & 0x7fffffff);
        ptr += 4L;
        viewport.innerTranslation.getToAddress(ptr);
        ptr += 12L;

        // offset 92: B19 vanillaCullRadius (matches gl46/bindings.glsl)
        MemoryUtil.memPutFloat(ptr, VanillaCull.radiusBlocks());
        ptr += 4L;

        boolean depthBoundEmpty = VoxyClient.disableSodiumChunkRender() || IrisUtil.irisShadowActive();
        float dMaxSq = computeFarSplitDistanceSq(VoxyRenderSystem.getVanillaRenderDistance(), this.useFarSplit, depthBoundEmpty);
        int rows = Math.max(1, this.modelStore.getAtlasRows());
        int packedHiz = (enableHizCull && viewport.hiZBuffer.isAllocated()) ? viewport.hiZBuffer.getPackedLevels() : 0;
        int hizMaxLvl = (packedHiz != 0) ? viewport.hiZBuffer.getMaxLevel() : 0;

        // offset 96..127
        MemoryUtil.memPutFloat(ptr, 1.0f / (3.0f * ModelStore.ATLAS_COLS));
        MemoryUtil.memPutFloat(ptr + 4L, 1.0f / (2.0f * rows));
        MemoryUtil.memPutFloat(ptr + 8L, (float) rows);
        MemoryUtil.memPutFloat(ptr + 12L, dMaxSq);
        MemoryUtil.memPutFloat(ptr + 16L, (float) viewport.width);
        MemoryUtil.memPutFloat(ptr + 20L, (float) viewport.height);
        MemoryUtil.memPutInt(ptr + 24L, packedHiz);
        MemoryUtil.memPutInt(ptr + 28L, hizMaxLvl);

        UploadStream.INSTANCE.commit();
    }

    private void bindSharedRenderResources(MeshViewport viewport, boolean patched, boolean bindHiz) {
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
        if (!patched && this.lightmapLut != null) {
            this.lightmapLut.bindUbo(1);
        }
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.geometryManager.getGeometryBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, this.geometryManager.getMeshletAabbBuffer().id);
        this.modelStore.bind(3, 4, 0);
        glBindSampler(2, 0);
        glBindTextureUnit(2, viewport.depthBoundingBuffer.getDepthTex().id);
        if (bindHiz && viewport.hiZBuffer.isAllocated()) {
            glBindTextureUnit(3, viewport.hiZBuffer.getHizTextureId());
            glBindSampler(3, this.hizSampler);
        }

        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, viewport.meshControlBuffer.id);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, viewport.meshControlBuffer.id);
    }

    private void drawRegion(MeshViewport viewport, Shader shader, boolean patched, int region, int baseRun, int capRuns) {
        shader.bind();
        glBindBufferRange(
                GL_SHADER_STORAGE_BUFFER,
                5,
                viewport.meshRunBuffer.id,
                (long) baseRun * MeshViewport.RUN_STRIDE_BYTES,
                (long) capRuns * MeshViewport.RUN_STRIDE_BYTES
        );
        if (!patched && this.lightmapLut != null) {
            this.lightmapLut.bindUbo(1);
        }
        long countOffset = MeshViewport.CTRL_DRAW_COUNT_BASE + region * 4L;
        if (this.useExtMesh) {
            long cmdOffset = MeshViewport.CTRL_INDIRECT_CMD_BASE + region * (MeshViewport.MAX_CHUNKS_PER_REGION * 12L);
            ExtMeshShaderDispatch.multiDrawMeshTasksIndirectCountEXT(cmdOffset, countOffset, MeshViewport.MAX_CHUNKS_PER_REGION, 0);
        } else {
            long cmdOffset = MeshViewport.CTRL_INDIRECT_CMD_BASE + region * (MeshViewport.MAX_CHUNKS_PER_REGION * 8L);
            ExtMeshShaderDispatch.multiDrawMeshTasksIndirectCountNV(cmdOffset, countOffset, MeshViewport.MAX_CHUNKS_PER_REGION, 0);
        }
    }

    private void unbindAfterDraw() {
        glBindVertexArray(0);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(2, 0);
        glBindTextureUnit(2, 0);
        glBindSampler(3, 0);
        glBindTextureUnit(3, 0);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, 0);
        glBindBuffer(GL_PARAMETER_BUFFER_ARB, 0);
    }

    @Override
    public void renderOpaque(MeshViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) {
            return;
        }
        this.uploadUniformBuffer(viewport, false);
        if (this.lightmapLut != null) {
            this.lightmapLut.update();
        }

        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glProvokingVertex(GL_FIRST_VERTEX_CONVENTION);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindOpaque(viewport);
        this.bindSharedRenderResources(viewport, this.nearOpaquePatched, false);

        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT);

        // Front-to-back ordering: Near -> Far Solid (Hardware Early-Z) -> Far Cutout
        this.drawRegion(viewport, this.nearOpaqueShader, this.nearOpaquePatched,
                MeshViewport.REGION_NEAR_OPAQUE, MeshViewport.NEAR_OPAQUE_BASE, MeshViewport.NEAR_OPAQUE_CAP);
        this.drawRegion(viewport, this.farSolidOpaqueShader, this.farSolidPatched,
                MeshViewport.REGION_FAR_SOLID_OPAQUE, MeshViewport.FAR_SOLID_BASE, MeshViewport.FAR_SOLID_CAP);
        this.drawRegion(viewport, this.farCutoutOpaqueShader, this.farCutoutPatched,
                MeshViewport.REGION_FAR_CUTOUT_OPAQUE, MeshViewport.FAR_CUTOUT_BASE, MeshViewport.FAR_CUTOUT_CAP);

        glEnable(GL_CULL_FACE);
        this.unbindAfterDraw();
    }

    @Override
    public void buildDrawCalls(MeshViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) {
            return;
        }
        this.uploadUniformBuffer(viewport, false);

        {
            this.prepShader.bind();
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.meshControlBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.getRenderList().id);
            glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);
            glDispatchCompute(1, 1, 1);
            glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);
        }

        {
            this.cullShader.bind();
            if (Capabilities.INSTANCE.repFragTest) {
                glEnable(GL_REPRESENTATIVE_FRAGMENT_TEST_NV);
            }
            glBindVertexArray(GlVertexArray.STATIC_VAO);
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, this.geometryManager.getMetadataBuffer().id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.visibilityBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, viewport.indirectLookupBuffer.id);
            glBindBuffer(GL_DRAW_INDIRECT_BUFFER, viewport.meshControlBuffer.id);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, SharedIndexBuffer.INSTANCE.id());
            glEnable(GL_DEPTH_TEST);
            glColorMask(false, false, false, false);
            glDepthMask(false);
            glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);
            glDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_BYTE, MeshViewport.CTRL_CULL_CMD_OFFSET);
            glDepthMask(true);
            glColorMask(true, true, true, true);
            glDisable(GL_DEPTH_TEST);
            glBindVertexArray(0);
            if (Capabilities.INSTANCE.repFragTest) {
                glDisable(GL_REPRESENTATIVE_FRAGMENT_TEST_NV);
            }
        }

        {
            this.distanceCountBuffer.zeroRange(0, TRANSLUCENT_WRITE_BASE * 4L);
            this.commandGenShader.bind();
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.meshRunBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.meshControlBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, viewport.visibilityBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.indirectLookupBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, this.distanceCountBuffer.id);

            if (RenderStatistics.enabled) {
                this.statisticsBuffer.zero();
                glBindBufferBase(GL_SHADER_STORAGE_BUFFER, STATISTICS_BUFFER_BINDING, this.statisticsBuffer.id);
            }

            glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, viewport.meshControlBuffer.id);
            glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);
            glDispatchComputeIndirect(0);
            glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);

            if (RenderStatistics.enabled) {
                DownloadStream.INSTANCE.download(this.statisticsBuffer, down -> {
                    final int layers = WorldEngine.MAX_LOD_LAYER + 1;
                    for (int i = 0; i < layers; i++) {
                        RenderStatistics.visibleSections[i] = MemoryUtil.memGetInt(down.address + i * 4L);
                    }
                    for (int i = 0; i < layers; i++) {
                        RenderStatistics.quadCount[i] = MemoryUtil.memGetInt(down.address + layers * 4L + i * 4L);
                    }
                });
            }
        }

        {
            this.prefixSumShader.bind();
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, this.distanceCountBuffer.id);
            glDispatchCompute(1, 1, 1);

            this.finalizeShader.bind();
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.meshControlBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.meshRunBuffer.id);
            glDispatchCompute(1, 1, 1);
            glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);

            this.translucentGenShader.bind();
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.meshRunBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.meshControlBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, viewport.indirectLookupBuffer.id);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, this.distanceCountBuffer.id);
            glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, viewport.meshControlBuffer.id);
            glDispatchComputeIndirect(MeshViewport.CTRL_TRANSLUCENT_DISPATCH_OFFSET);
            glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
            glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, 0);
        }
    }

    @Override
    public void renderTemporal(MeshViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) {
            return;
        }
        // Fresh current-frame Hi-Z pyramid is live here -> enable per-meshlet 1-tap ARB_texture_filter_minmax Hi-Z culling!
        this.uploadUniformBuffer(viewport, true);

        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glProvokingVertex(GL_FIRST_VERTEX_CONVENTION);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindOpaque(viewport);
        this.bindSharedRenderResources(viewport, this.nearOpaquePatched, true);

        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);

        this.drawRegion(viewport, this.nearOpaqueShader, this.nearOpaquePatched,
                MeshViewport.REGION_TEMPORAL_NEAR, MeshViewport.TEMPORAL_NEAR_BASE, MeshViewport.TEMPORAL_NEAR_CAP);
        this.drawRegion(viewport, this.farSolidOpaqueShader, this.farSolidPatched,
                MeshViewport.REGION_TEMPORAL_FAR_SOLID, MeshViewport.TEMPORAL_FAR_SOLID_BASE, MeshViewport.TEMPORAL_FAR_SOLID_CAP);
        this.drawRegion(viewport, this.farCutoutOpaqueShader, this.farCutoutPatched,
                MeshViewport.REGION_TEMPORAL_FAR_CUTOUT, MeshViewport.TEMPORAL_FAR_CUTOUT_BASE, MeshViewport.TEMPORAL_FAR_CUTOUT_CAP);

        glEnable(GL_CULL_FACE);
        this.unbindAfterDraw();
    }

    @Override
    public void renderTranslucent(MeshViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) {
            return;
        }
        this.uploadUniformBuffer(viewport, false);

        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glProvokingVertex(GL_FIRST_VERTEX_CONVENTION);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindTranslucent(viewport);
        this.bindSharedRenderResources(viewport, this.translucentPatched, false);

        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT);

        this.drawRegion(viewport, this.translucentShader, this.translucentPatched,
                MeshViewport.REGION_TRANSLUCENT, MeshViewport.TRANSLUCENT_BASE, MeshViewport.TRANSLUCENT_CAP);

        glEnable(GL_CULL_FACE);
        this.unbindAfterDraw();
        glDisable(GL_BLEND);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Backend: MeshShader (" + (this.useExtMesh ? "EXT" : "NV")
                + ", 32r-task, " + this.meshletQuads + "q"
                + (this.useFarSplit ? "+farEarlyZ" : "")
                + (this.useSubpixelCull ? "+subpx" : "")
                + (this.useBarycentricUv ? (this.useSingleTri ? "+bary1tri" : "+bary") : "")
                + (this.useHizMinmax ? "+hiz1tap" : "") + ")");
    }

    @Override
    public MeshViewport createViewport() {
        return new MeshViewport(this.geometryManager.getMaxSectionCount());
    }

    @Override
    public void free() {
        if (this.translucentShader != this.nearOpaqueShader
                && this.translucentShader != this.farSolidOpaqueShader
                && this.translucentShader != this.farCutoutOpaqueShader) {
            this.translucentShader.free();
        }
        if (this.farCutoutOpaqueShader != this.nearOpaqueShader && this.farCutoutOpaqueShader != this.farSolidOpaqueShader) {
            this.farCutoutOpaqueShader.free();
        }
        if (this.farSolidOpaqueShader != this.nearOpaqueShader) {
            this.farSolidOpaqueShader.free();
        }
        this.nearOpaqueShader.free();
        this.prepShader.free();
        this.cullShader.free();
        this.commandGenShader.free();
        this.prefixSumShader.free();
        this.finalizeShader.free();
        this.translucentGenShader.free();
        this.uniform.free();
        this.distanceCountBuffer.free();
        this.statisticsBuffer.free();
        glDeleteSamplers(this.hizSampler);
        if (this.lightmapLut != null) {
            this.lightmapLut.free();
        }
    }
}
