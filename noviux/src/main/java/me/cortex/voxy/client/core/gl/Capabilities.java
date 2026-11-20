package me.cortex.voxy.client.core.gl;

import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.util.Locale;

import static org.lwjgl.opengl.GL11.GL_NEAREST;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL30.GL_DEPTH_STENCIL;
import static org.lwjgl.opengl.GL30C.GL_MAP_READ_BIT;
import static org.lwjgl.opengl.GL32.glGetInteger64;
import static org.lwjgl.opengl.GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE;
import static org.lwjgl.opengl.GL44.GL_DYNAMIC_STORAGE_BIT;
import static org.lwjgl.opengl.GL45.glClearNamedFramebufferfi;
import static org.lwjgl.opengl.GL45C.*;
import static org.lwjgl.opengl.GL45C.GL_FLOAT;
import static org.lwjgl.opengl.GL45C.GL_RED;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL45C.GL_VENDOR;
import static org.lwjgl.opengl.GL45C.GL_VERSION;
import static org.lwjgl.opengl.GL45C.glDeleteTextures;
import static org.lwjgl.opengl.GL45C.glFinish;
import static org.lwjgl.opengl.GL45C.glGetInteger;
import static org.lwjgl.opengl.GL45C.glGetString;
import static org.lwjgl.opengl.NVXGPUMemoryInfo.*;

public class Capabilities {

    public static final Capabilities INSTANCE = new Capabilities();

    public final boolean repFragTest;
    public final boolean meshShaders;
    public final boolean INT64_t;
    public final long ssboMaxSize;
    public final int ssboBindingAlignment;
    public final boolean isMesa;
    public final boolean canQueryGpuMemory;
    /** AMD: GL_ATI_meminfo (VBO_FREE_MEMORY_ATI), used when the NVIDIA extension is missing */
    public final boolean useAtiMeminfo;
    public final long totalDedicatedMemory;//Bytes, dedicated memory
    public final long totalDynamicMemory;//Bytes, total allocation memory - dedicated memory
    public final boolean compute;
    public final boolean indirectParameters;
    public final boolean isIntel;
    public final boolean subgroup;
    public final boolean sparseBuffer;
    public final boolean isNvidia;
    public final boolean isAmd;
    public final boolean nvBarryCoords;
    public final boolean hasBrokenDepthSampler;
    /** GL_EXT_mesh_shader (Mesa RadeonSI / Zink, newer drivers); LWJGL 3.3.1 has no bindings for it */
    public final boolean extMeshShaders;
    /** GL_ARB/EXT_texture_filter_minmax: min/max reduction samplers */
    public final boolean textureFilterMinmax;
    /** any fragment barycentric extension (NV, EXT or AMD explicit vertex parameter) */
    public final boolean fragmentBarycentric;
    /** GL_SUBGROUP_SIZE_KHR (0 without GL_KHR_shader_subgroup); AMD Windows OpenGL reports 64 for compute */
    public final int subgroupSize;
    /** GL_SUBGROUP_SUPPORTED_FEATURES_KHR bits (1 basic, 2 vote, 4 arithmetic, 8 ballot, ...) */
    public final int subgroupFeatures;
    public final int subgroupStages;
    public final int maxImageUnits;

    public Capabilities() {
        var cap = GL.getCapabilities();
        this.sparseBuffer = cap.GL_ARB_sparse_buffer;
        this.compute = cap.glDispatchComputeIndirect != 0;
        this.indirectParameters = cap.glMultiDrawElementsIndirectCountARB != 0;
        this.repFragTest = cap.GL_NV_representative_fragment_test;
        this.meshShaders = cap.GL_NV_mesh_shader;
        //Noviux: the driver's extension strings are read once; LWJGL 3.3.1 (Minecraft 1.20.1) has no capability flag for newer ones such as GL_EXT_mesh_shader
        var extensions = new java.util.TreeSet<String>();
        try {
            int n = glGetInteger(org.lwjgl.opengl.GL30C.GL_NUM_EXTENSIONS);
            for (int i = 0; i < n; i++) {
                String e = org.lwjgl.opengl.GL30C.glGetStringi(org.lwjgl.opengl.GL11C.GL_EXTENSIONS, i);
                if (e != null) extensions.add(e);
            }
        } catch (Throwable ignored) {}
        boolean atiMem = extensions.contains("GL_ATI_meminfo");
        this.extMeshShaders = extensions.contains("GL_EXT_mesh_shader");
        this.textureFilterMinmax = extensions.contains("GL_ARB_texture_filter_minmax") || extensions.contains("GL_EXT_texture_filter_minmax");
        this.fragmentBarycentric = extensions.contains("GL_NV_fragment_shader_barycentric") || extensions.contains("GL_EXT_fragment_shader_barycentric") || extensions.contains("GL_AMD_shader_explicit_vertex_parameter");
        this.useAtiMeminfo = !cap.GL_NVX_gpu_memory_info && atiMem;
        this.canQueryGpuMemory = cap.GL_NVX_gpu_memory_info || atiMem;
        //this.INT64_t = cap.GL_ARB_gpu_shader_int64 || cap.GL_AMD_gpu_shader_int64;
        //The only reliable way to test for int64 support is to try compile a shader
        this.INT64_t = testShaderCompilesOk(ShaderType.COMPUTE, """
                #version 430
                #extension GL_ARB_gpu_shader_int64 : require
                layout(local_size_x=32) in;
                void main() {
                    uint64_t a = 1234;
                }
                """);
        if (cap.GL_KHR_shader_subgroup) {
            this.subgroup = testShaderCompilesOk(ShaderType.COMPUTE, """
                #version 430
                #extension GL_KHR_shader_subgroup_basic : require
                #extension GL_KHR_shader_subgroup_arithmetic : require
                layout(local_size_x=32) in;
                void main() {
                    uint a = subgroupExclusiveAdd(gl_LocalInvocationIndex);
                }
                """);
        } else {
            this.subgroup = false;
        }
        if (cap.GL_KHR_shader_subgroup) {
            this.subgroupSize = glGetInteger(GL_SUBGROUP_SIZE_KHR);
            this.subgroupFeatures = glGetInteger(GL_SUBGROUP_SUPPORTED_FEATURES_KHR);
            this.subgroupStages = glGetInteger(GL_SUBGROUP_SUPPORTED_STAGES_KHR);
        } else {
            this.subgroupSize = 0;
            this.subgroupFeatures = 0;
            this.subgroupStages = 0;
        }
        this.maxImageUnits = glGetInteger(org.lwjgl.opengl.GL42C.GL_MAX_IMAGE_UNITS);

        this.ssboMaxSize = glGetInteger64(GL_MAX_SHADER_STORAGE_BLOCK_SIZE);
        this.ssboBindingAlignment = glGetInteger(GL_SHADER_STORAGE_BUFFER_OFFSET_ALIGNMENT);

        this.isMesa = glGetString(GL_VERSION).toLowerCase(Locale.ROOT).contains("mesa");
        var vendor = glGetString(GL_VENDOR).toLowerCase(Locale.ROOT);
        this.isIntel = vendor.contains("intel");
        this.isNvidia = vendor.contains("nvidia");
        this.isAmd = vendor.contains("amd")||vendor.contains("radeon");

        if (this.useAtiMeminfo) {
            //ATI_meminfo only reports free memory, use what is free at startup as the "total" for budgeting
            this.totalDedicatedMemory = getFreeDedicatedGpuMemory();
            this.totalDynamicMemory = 0;
        } else if (this.canQueryGpuMemory) {
            this.totalDedicatedMemory = glGetInteger64(GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX)*1024;//Since its in Kb
            this.totalDynamicMemory = (glGetInteger64(GL_GPU_MEMORY_INFO_TOTAL_AVAILABLE_MEMORY_NVX)*1024) - this.totalDedicatedMemory;//Since its in Kb
        } else {
            this.totalDedicatedMemory = -1;
            this.totalDynamicMemory = -1;
        }

        this.nvBarryCoords = cap.GL_NV_fragment_shader_barycentric;

        if (this.compute&&this.isAmd) {
            this.hasBrokenDepthSampler = testDepthSampler();
            if (this.hasBrokenDepthSampler) {
                throw new IllegalStateException("it bork, amd is bork");
            }
        } else {
            this.hasBrokenDepthSampler = false;
        }

        //Noviux: one line with everything that changes Voxy's code paths per GPU vendor, so a report from another GPU (NVIDIA) shows which paths it took
        try {
            Logger.info("noviux gpu: vendor='" + glGetString(GL_VENDOR) + "' renderer='" + glGetString(org.lwjgl.opengl.GL11C.GL_RENDERER) + "' version='" + glGetString(GL_VERSION)
                    + "' nvidia=" + this.isNvidia + " amd=" + this.isAmd + " intel=" + this.isIntel + " mesa=" + this.isMesa
                    + " subgroup=" + this.subgroup + (cap.GL_KHR_shader_subgroup ? " subgroupSize=" + glGetInteger(0x9532) : "")
                    + " int64=" + this.INT64_t + " sparseBuffer=" + this.sparseBuffer + " indirectParams=" + this.indirectParameters
                    + " repFragTest=" + this.repFragTest + " gpuMemQuery=" + (this.useAtiMeminfo ? "ATI_meminfo" : (this.canQueryGpuMemory ? "NVX_gpu_memory_info" : "none"))
                    + " dedicatedMB=" + (this.totalDedicatedMemory / (1024 * 1024)) + " ssboMax=" + this.ssboMaxSize + " ssboAlign=" + this.ssboBindingAlignment
                    + " uboAlign=" + glGetInteger(org.lwjgl.opengl.GL31C.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT) + " maxImageUnits=" + this.maxImageUnits);
        } catch (Throwable ignored) {}
        logHardwareProbe(extensions);
    }

    //GL_KHR_shader_subgroup queries (LWJGL 3.3.1 has the extension flag but no constants class for them)
    private static final int GL_SUBGROUP_SIZE_KHR = 0x9532;
    private static final int GL_SUBGROUP_SUPPORTED_STAGES_KHR = 0x9533;
    private static final int GL_SUBGROUP_SUPPORTED_FEATURES_KHR = 0x9534;
    private static final int GL_SUBGROUP_QUAD_ALL_STAGES_KHR = 0x9535;
    private static final String[] SUBGROUP_FEATURE_NAMES = {"basic", "vote", "arithmetic", "ballot", "shuffle", "shuffle_relative", "clustered", "quad", "partitioned_NV"};

    /** extensions the GPU optimisation work branches on (mesh shaders, int64 atomics, min/max filtering, barycentrics, subgroups); "+" = exposed by this driver */
    private static final String[] PROBED_EXTENSIONS = {
            "GL_EXT_mesh_shader", "GL_NV_mesh_shader",
            "GL_EXT_shader_atomic_int64", "GL_NV_shader_atomic_int64", "GL_ARB_gpu_shader_int64", "GL_AMD_gpu_shader_int64",
            "GL_ARB_texture_filter_minmax", "GL_EXT_texture_filter_minmax",
            "GL_EXT_fragment_shader_barycentric", "GL_NV_fragment_shader_barycentric", "GL_AMD_shader_explicit_vertex_parameter",
            "GL_KHR_shader_subgroup", "GL_ARB_shader_ballot", "GL_AMD_shader_ballot", "GL_NV_shader_thread_group",
            "GL_ARB_sparse_buffer", "GL_ARB_indirect_parameters", "GL_ARB_shader_draw_parameters", "GL_NV_representative_fragment_test",
            "GL_ARB_clip_control", "GL_NV_depth_buffer_float", "GL_AMD_vertex_shader_layer", "GL_ARB_shader_viewport_layer_array",
            "GL_EXT_memory_object", "GL_EXT_memory_object_win32", "GL_EXT_semaphore_win32", "GL_ATI_meminfo", "GL_NVX_gpu_memory_info"
    };

    /** Noviux phase 0 hardware probe: one line with the extensions and limits the renderer backends are chosen by, one line with every extension string */
    private void logHardwareProbe(java.util.Set<String> extensions) {
        try {
            var sb = new StringBuilder("noviux gpu probe:");
            for (String e : PROBED_EXTENSIONS) sb.append(' ').append(extensions.contains(e) ? '+' : '-').append(e);
            if (GL.getCapabilities().GL_KHR_shader_subgroup) {
                sb.append(" | subgroupSize=").append(this.subgroupSize).append(" subgroupStages=0x").append(Integer.toHexString(this.subgroupStages))
                        .append(" subgroupQuadAllStages=").append(glGetInteger(GL_SUBGROUP_QUAD_ALL_STAGES_KHR) != 0).append(" subgroupFeatures=");
                boolean first = true;
                for (int i = 0; i < SUBGROUP_FEATURE_NAMES.length; i++) {
                    if ((this.subgroupFeatures & (1 << i)) == 0) continue;
                    sb.append(first ? "" : ",").append(SUBGROUP_FEATURE_NAMES[i]);
                    first = false;
                }
            }
            sb.append(" | maxImageUnits=").append(this.maxImageUnits)
                    .append(" maxComputeImageUniforms=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_COMPUTE_IMAGE_UNIFORMS))
                    .append(" maxFragmentImageUniforms=").append(glGetInteger(org.lwjgl.opengl.GL42C.GL_MAX_FRAGMENT_IMAGE_UNIFORMS))
                    .append(" maxSsboBindings=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS))
                    .append(" maxFragmentSsbo=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_FRAGMENT_SHADER_STORAGE_BLOCKS))
                    .append(" maxComputeSsbo=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS))
                    .append(" maxUboBindings=").append(glGetInteger(org.lwjgl.opengl.GL31C.GL_MAX_UNIFORM_BUFFER_BINDINGS))
                    .append(" maxTextureUnits=").append(glGetInteger(org.lwjgl.opengl.GL20C.GL_MAX_TEXTURE_IMAGE_UNITS))
                    .append(" maxComputeShared=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_COMPUTE_SHARED_MEMORY_SIZE))
                    .append(" maxComputeInvocations=").append(glGetInteger(org.lwjgl.opengl.GL43C.GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS))
                    .append(" maxTextureSize=").append(glGetInteger(org.lwjgl.opengl.GL11C.GL_MAX_TEXTURE_SIZE))
                    .append(" glsl='").append(glGetString(org.lwjgl.opengl.GL20C.GL_SHADING_LANGUAGE_VERSION)).append('\'');
            Logger.info(sb.toString());
            Logger.info("noviux gl extensions (" + extensions.size() + "): " + String.join(" ", extensions));
        } catch (Throwable t) {
            Logger.warn("noviux gpu probe failed: " + t);
        }
    }

    public static void init() {
    }

    private static boolean testDepthSampler() {
        String src = """
                #version 460 core
                layout(local_size_x=16,local_size_y=16) in;
                
                layout(binding = 0) uniform sampler2D depthSampler;
                layout(binding = 1) buffer OutData {
                    float[] outData;
                };
                
                layout(location = 2) uniform int dynamicSampleThing;
                layout(location = 3) uniform float sampleData;
                
                void main() {
                    if (abs(texelFetch(depthSampler, ivec2(gl_GlobalInvocationID.xy), dynamicSampleThing).r-sampleData)>0.000001f) {
                        outData[0] = 1.0;
                    }
                }
                """;
        int program = GL20C.glCreateProgram();
        {
            int shader = GL20C.glCreateShader(ShaderType.COMPUTE.gl);
            GL20C.glShaderSource(shader, src);
            GL20C.glCompileShader(shader);
            if (GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) != 1) {
                GL20C.glDeleteShader(shader);
                throw new IllegalStateException("Shader compile fail");
            }
            GL20C.glAttachShader(program, shader);
            GL20C.glLinkProgram(program);
            glDeleteShader(shader);
        }

        int buffer = glCreateBuffers();
        glNamedBufferStorage(buffer, 4096, GL_DYNAMIC_STORAGE_BIT|GL_MAP_READ_BIT);

        int tex = glCreateTextures(GL_TEXTURE_2D);
        glTextureStorage2D(tex, 2, GL_DEPTH24_STENCIL8, 256, 256);
        glTextureParameteri(tex, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTextureParameteri(tex, GL_TEXTURE_MAG_FILTER, GL_NEAREST);

        int fb = glCreateFramebuffers();
        boolean isCorrect = true;
        for (int lvl = 0; lvl <= 1; lvl++) {
            glNamedFramebufferTexture(fb, GL_DEPTH_STENCIL_ATTACHMENT, tex, lvl);

            for (int i = 0; i <= 10; i++) {
                float value = (float) (i / 10.0);

                nglClearNamedBufferSubData(buffer, GL_R32F, 0, 4096, GL_RED, GL_FLOAT, 0);//Zero the buffer
                glClearNamedFramebufferfi(fb, GL_DEPTH_STENCIL, 0, value, 1);//Set the depth texture

                glUseProgram(program);
                glUniform1i(2, lvl);
                glUniform1f(3, value);
                glBindTextureUnit(0, tex);
                GL30.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, buffer);

                glDispatchCompute(256>>(lvl+4), 256>>(lvl+4), 1);
                glFinish();

                long ptr = nglMapNamedBuffer(buffer, GL_READ_ONLY);
                float gottenValue = MemoryUtil.memGetFloat(ptr);
                glUnmapNamedBuffer(buffer);

                glUseProgram(0);
                glBindTextureUnit(0, 0);
                glBindBuffer(GL_SHADER_STORAGE_BUFFER, 0);

                boolean localCorrect = gottenValue==0.0f;
                if (!localCorrect) {
                    Logger.error("Depth read test failed at value: " + value);
                }
                isCorrect &= localCorrect;
            }
        }

        glDeleteFramebuffers(fb);
        glDeleteTextures(tex);
        glDeleteBuffers(buffer);
        glDeleteProgram(program);
        return !isCorrect;
    }

    private static boolean testShaderCompilesOk(ShaderType type, String src) {
        int shader = GL20C.glCreateShader(type.gl);
        GL20C.glShaderSource(shader, src);
        GL20C.glCompileShader(shader);
        int result = GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS);
        GL20C.glDeleteShader(shader);

        return result == GL20C.GL_TRUE;
    }

    public long getFreeDedicatedGpuMemory() {
        if (!this.canQueryGpuMemory) {
            throw new IllegalStateException("Cannot query gpu memory, missing extension");
        }
        if (this.useAtiMeminfo) {
            int[] v = new int[4];
            org.lwjgl.opengl.GL11C.glGetIntegerv(0x87FB, v);//GL_VBO_FREE_MEMORY_ATI: total free, largest free block, aux free, largest aux free (in KB)
            return (long) v[0] * 1024L;
        }
        return glGetInteger64(GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX)*1024;//Since its in Kb
    }

    //TODO: add gpu eviction tracking
}
