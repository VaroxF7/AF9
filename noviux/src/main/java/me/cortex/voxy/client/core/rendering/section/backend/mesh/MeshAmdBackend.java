package me.cortex.voxy.client.core.rendering.section.backend.mesh;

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
import me.cortex.voxy.client.core.rendering.section.MDICSectionRenderer;
import me.cortex.voxy.client.core.rendering.section.MDICViewport;
import me.cortex.voxy.client.core.rendering.section.geometry.BasicSectionGeometryData;
import me.cortex.voxy.client.core.rendering.util.LightmapLutUbo;
import me.cortex.voxy.client.core.rendering.util.UploadStream;
import me.cortex.voxy.client.core.util.IrisUtil;
import me.cortex.voxy.common.Logger;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;

import java.util.List;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL20C.glUniform1f;
import static org.lwjgl.opengl.GL20C.glUniform2f;
import static org.lwjgl.opengl.GL30C.glUniform1ui;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.GL_R32UI;
import static org.lwjgl.opengl.GL30C.GL_RED_INTEGER;
import static org.lwjgl.opengl.GL31C.GL_UNIFORM_BUFFER;
import static org.lwjgl.opengl.GL33.glBindSampler;
import static org.lwjgl.opengl.GL40C.GL_DRAW_INDIRECT_BUFFER;
import static org.lwjgl.opengl.GL42.glMemoryBarrier;
import static org.lwjgl.opengl.GL43.*;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.nglClearNamedBufferSubData;

/**
 * AMD RDNA mesh shader backend ({@code GL_EXT_mesh_shader}, auto-enabled on AMD RX 9000 / RDNA 4 without shader packs).
 * Upgraded with:
 * <ul>
 *     <li>3-bucket Near / Far-Solid (hardware {@code early_fragment_tests}, zero discard) / Far-Cutout worklist split;</li>
 *     <li>Wave64 subgroup-aggregated worklist allocation and zero-LDS-atomic subgroup ballot compaction in the mesh shader;</li>
 *     <li>1x {@code mat4*vec4} + 2 axis-column scales (75% less vertex transform VALU);</li>
 *     <li>4 KB {@code LightmapLutUbo} in L0 scalar cache instead of VMEM {@code lightSampler} fetches;</li>
 *     <li>Early per-quad backface culling, full 6-plane frustum culling (Standard-Z + Reverse-Z), and conservative sub-pixel culling.</li>
 * </ul>
 */
public class MeshAmdBackend extends MDICSectionRenderer {
    // 3 buckets: [0]=NEAR, [1]=FAR_SOLID (Early-Z), [2]=FAR_CUTOUT; header = 80 bytes (3*16 ctrl + 3*4 base + 3*4 cap + 8 pad)
    private static final long WORK_HEADER_BYTES = 80L;
    private static final int[] OPAQUE_CAPS = {1 << 19, 1 << 20, 1 << 19};     // 2M items total (32 MB)
    private static final int[] TEMPORAL_CAPS = {1 << 17, 1 << 18, 1 << 17};   // 512K items total (8 MB)
    private static final int OPAQUE_MAX_DRAWS = 400_000;
    private static final int TEMPORAL_MAX_DRAWS = 100_000;

    private static final boolean PER_LANE = "perlane".equalsIgnoreCase(System.getProperty("noviux.meshamd.layout", "perlane").trim());
    private static final boolean USE_FAR_SPLIT = Boolean.parseBoolean(System.getProperty("noviux.meshFarSplit", "true").trim());
    private static final boolean USE_SUBPIXEL_CULL = Boolean.parseBoolean(System.getProperty("noviux.meshSubpixelCull", "true").trim());

    private final long drawMeshTasksIndirect;
    private final Shader worklistShader;
    private final Shader dispatchShader;
    private final Shader nearMeshShader;
    private final Shader farSolidMeshShader;
    private final Shader farCutoutMeshShader;
    private final LightmapLutUbo lightmapLut = new LightmapLutUbo();
    private final GlBuffer opaqueWork;
    private final GlBuffer temporalWork;

    public static long drawFunction() {
        try {
            return GL.getFunctionProvider().getFunctionAddress("glDrawMeshTasksIndirectEXT");
        } catch (Throwable t) {
            return 0;
        }
    }

    private static GlBuffer allocateWorkBuffer(int[] caps) {
        long totalItems = 0L;
        for (int c : caps) totalItems += c;
        GlBuffer buf = new GlBuffer(WORK_HEADER_BYTES + totalItems * 16L).zero();
        long ptr = UploadStream.INSTANCE.upload(buf, 48L, 32L);
        int base = 0;
        for (int i = 0; i < 3; i++) {
            MemoryUtil.memPutInt(ptr + i * 4L, base);
            base += caps[i];
        }
        for (int i = 0; i < 3; i++) {
            MemoryUtil.memPutInt(ptr + 12L + i * 4L, caps[i]);
        }
        MemoryUtil.memPutInt(ptr + 24L, 0);
        MemoryUtil.memPutInt(ptr + 28L, 0);
        UploadStream.INSTANCE.commit();
        return buf;
    }

    public MeshAmdBackend(AbstractRenderPipeline pipeline, ModelStore modelStore, BasicSectionGeometryData geometryData) {
        super(pipeline, modelStore, geometryData);
        this.drawMeshTasksIndirect = drawFunction();
        if (this.drawMeshTasksIndirect == 0) {
            throw new IllegalStateException("glDrawMeshTasksIndirectEXT not exported by the driver");
        }
        this.opaqueWork = allocateWorkBuffer(OPAQUE_CAPS);
        this.temporalWork = allocateWorkBuffer(TEMPORAL_CAPS);

        this.worklistShader = Shader.make()
                .defineIf("HAS_SUBGROUP", Capabilities.INSTANCE.subgroup)
                .define("QUADS_PER_ITEM", PER_LANE ? 32 : 64)
                .add(ShaderType.COMPUTE, "voxy:lod/meshamd/worklist.comp").compile();
        this.dispatchShader = Shader.make().add(ShaderType.COMPUTE, "voxy:lod/meshamd/dispatch.comp").compile();

        String meshSrc = ShaderLoader.parse(PER_LANE ? "voxy:lod/meshamd/quads128.mesh" : "voxy:lod/meshamd/quads.mesh");
        String fragSrc = ShaderLoader.parse("voxy:lod/gl46/quads.frag");
        var level = Minecraft.getInstance().level;
        boolean darkened = level != null && level.effects().constantAmbientLight();
        boolean reverseZ = pipeline.isReverseZ();

        this.nearMeshShader = compileVariant(meshSrc, fragSrc, reverseZ, darkened, false, false);
        if (USE_FAR_SPLIT) {
            this.farSolidMeshShader = compileVariant(meshSrc, fragSrc, reverseZ, darkened, true, true);
            this.farCutoutMeshShader = compileVariant(meshSrc, fragSrc, reverseZ, darkened, true, false);
        } else {
            this.farSolidMeshShader = this.nearMeshShader;
            this.farCutoutMeshShader = this.nearMeshShader;
        }

        Logger.info("noviux: AMD mesh shader backend on (GL_EXT_mesh_shader, layout="
                + (PER_LANE ? "perlane:128t/32q" : "wave64:64t/64q")
                + ", farEarlyZ=" + USE_FAR_SPLIT
                + ", subpixelCull=" + USE_SUBPIXEL_CULL
                + ", LightmapLutUbo, Wave64 ballot)");
    }

    private static Shader compileVariant(String meshSrc, String fragSrc, boolean reverseZ, boolean darkened, boolean noBoundTest, boolean farSolidEarlyZ) {
        return Shader.make()
                .define("MESH_AMD")
                .defineIf("USE_REVERSE_Z", reverseZ)
                .defineIf("DARKENED_TINTING", darkened)
                .defineIf("SUBPIXEL_CULL", USE_SUBPIXEL_CULL)
                .defineIf("NO_BOUND_TEST", noBoundTest)
                .defineIf("FAR_SOLID_EARLYZ", farSolidEarlyZ)
                .addSource(ShaderType.MESH, meshSrc)
                .addSource(ShaderType.FRAGMENT, fragSrc)
                .compile();
    }

    private void buildWork(MDICViewport viewport, GlBuffer work, int firstCommand, boolean temporal, int maxDraws) {
        // Clear only the 3 bucket BucketCtrl headers (48 bytes), preserving bucketBase/bucketCap at bytes 48..79
        nglClearNamedBufferSubData(work.id, GL_R32UI, 0, 48, GL_RED_INTEGER, GL_UNSIGNED_INT, 0);
        boolean depthBoundEmpty = VoxyClient.disableSodiumChunkRender() || IrisUtil.irisShadowActive();
        float dMaxSq = MeshShaderBackend.computeFarSplitDistanceSq(VoxyRenderSystem.getVanillaRenderDistance(), USE_FAR_SPLIT, depthBoundEmpty);

        this.worklistShader.bind();
        glUniform1ui(0, firstCommand);
        glUniform1ui(1, temporal ? 1 : 0);
        glUniform1f(2, dMaxSq);
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, this.uniform.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, work.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, viewport.drawCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, viewport.drawCountCallBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, this.geometryManager.getMetadataBuffer().id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, viewport.indirectLookupBuffer.id);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT);
        glDispatchCompute((maxDraws + 63) / 64, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);

        this.dispatchShader.bind();
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT);
    }

    private void drawBucket(Shader shader, int bucketIdx, float vpWidth, float vpHeight) {
        shader.bind();
        glUniform1ui(0, bucketIdx);
        if (USE_SUBPIXEL_CULL) {
            glUniform2f(1, vpWidth, vpHeight);
        }
        // glDrawMeshTasksIndirectEXT(GLintptr indirect): BucketCtrl[bucketIdx].dispatchX sits at bucketIdx*16 + 4
        JNI.callPV(bucketIdx * 16L + 4L, this.drawMeshTasksIndirect);
    }

    private void drawWork(MDICViewport viewport, GlBuffer work) {
        glDisable(GL_CULL_FACE);
        glEnable(GL_DEPTH_TEST);
        glBindVertexArray(GlVertexArray.STATIC_VAO);
        this.pipeline.setupAndBindOpaque(viewport);
        this.bindRenderingBuffers(viewport);
        this.lightmapLut.bindUbo(1);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, work.id);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, work.id);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT | GL_UNIFORM_BARRIER_BIT);

        float w = (float) viewport.width;
        float h = (float) viewport.height;
        // Front-to-back: NEAR -> FAR_SOLID (Hardware Early-Z) -> FAR_CUTOUT
        this.drawBucket(this.nearMeshShader, 0, w, h);
        this.drawBucket(this.farSolidMeshShader, 1, w, h);
        this.drawBucket(this.farCutoutMeshShader, 2, w, h);

        glEnable(GL_CULL_FACE);
        glBindVertexArray(0);
        glBindSampler(0, 0);
        glBindTextureUnit(0, 0);
        glBindSampler(1, 0);
        glBindTextureUnit(1, 0);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, 0);
    }

    @Override
    public void renderOpaque(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.uploadUniformBuffer(viewport);
        this.lightmapLut.update();
        this.buildWork(viewport, this.opaqueWork, 0, false, Math.min((int) (this.geometryManager.getSectionCount() * 4.4 + 128), OPAQUE_MAX_DRAWS));
        this.drawWork(viewport, this.opaqueWork);
    }

    @Override
    public void renderTemporal(MDICViewport viewport) {
        if (this.geometryManager.getSectionCount() == 0) return;
        this.buildWork(viewport, this.temporalWork, TEMPORAL_OFFSET, true, Math.min(this.geometryManager.getSectionCount(), TEMPORAL_MAX_DRAWS));
        this.drawWork(viewport, this.temporalWork);
    }

    @Override
    public void addDebug(List<String> lines) {
        super.addDebug(lines);
        lines.add("Noviux backend: AMD mesh shaders (EXT, " + (PER_LANE ? "perlane" : "wave64")
                + (USE_FAR_SPLIT ? "+farEarlyZ" : "")
                + (USE_SUBPIXEL_CULL ? "+subpx" : "") + ")");
    }

    @Override
    public void free() {
        super.free();
        this.worklistShader.free();
        this.dispatchShader.free();
        if (this.farCutoutMeshShader != this.nearMeshShader && this.farCutoutMeshShader != this.farSolidMeshShader) {
            this.farCutoutMeshShader.free();
        }
        if (this.farSolidMeshShader != this.nearMeshShader) {
            this.farSolidMeshShader.free();
        }
        this.nearMeshShader.free();
        this.lightmapLut.free();
        this.opaqueWork.free();
        this.temporalWork.free();
    }
}
