package me.cortex.voxy.client.core.rendering.section.backend.mesh;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.NVMeshShader;
import org.lwjgl.system.JNI;

import java.util.HashSet;
import java.util.Set;

/**
 * Probes and dispatches hardware Mesh Shader pipelines via GL_NV_mesh_shader (native LWJGL bindings)
 * or GL_EXT_mesh_shader (dynamic JNI function-pointer bindings without extra LWJGL artifacts).
 * Keeps Capabilities.java untouched to preserve zero-conflict merge boundaries with Track B.
 */
public final class ExtMeshShaderDispatch {
    private static final int GL_MAX_TASK_WORK_GROUP_COUNT_EXT = 0x9751;
    private static final int DEFAULT_MAX_TASKS_FLOOR = 65535;

    private static volatile ProbeResult cached;

    private ExtMeshShaderDispatch() {}

    private static final class ProbeResult {
        final GLCapabilities caps;
        final boolean nvMeshShader;
        final boolean extMeshShader;
        final boolean nvBarycentric;
        final boolean extBarycentric;
        final boolean filterMinmax;
        final int maxDrawMeshTasksCount;
        final long fnDrawMeshTasksEXT;
        final long fnDrawMeshTasksIndirectEXT;
        final long fnMultiDrawMeshTasksIndirectEXT;
        final long fnMultiDrawMeshTasksIndirectCountEXT;

        ProbeResult(
                GLCapabilities caps,
                boolean nvMeshShader,
                boolean extMeshShader,
                boolean nvBarycentric,
                boolean extBarycentric,
                boolean filterMinmax,
                int maxDrawMeshTasksCount,
                long fnDrawMeshTasksEXT,
                long fnDrawMeshTasksIndirectEXT,
                long fnMultiDrawMeshTasksIndirectEXT,
                long fnMultiDrawMeshTasksIndirectCountEXT
        ) {
            this.caps = caps;
            this.nvMeshShader = nvMeshShader;
            this.extMeshShader = extMeshShader;
            this.nvBarycentric = nvBarycentric;
            this.extBarycentric = extBarycentric;
            this.filterMinmax = filterMinmax;
            this.maxDrawMeshTasksCount = maxDrawMeshTasksCount;
            this.fnDrawMeshTasksEXT = fnDrawMeshTasksEXT;
            this.fnDrawMeshTasksIndirectEXT = fnDrawMeshTasksIndirectEXT;
            this.fnMultiDrawMeshTasksIndirectEXT = fnMultiDrawMeshTasksIndirectEXT;
            this.fnMultiDrawMeshTasksIndirectCountEXT = fnMultiDrawMeshTasksIndirectCountEXT;
        }
    }

    private static ProbeResult ensureProbed() {
        GLCapabilities caps;
        try {
            caps = GL.getCapabilities();
        } catch (Throwable ignored) {
            return null;
        }
        ProbeResult current = cached;
        if (current != null && current.caps == caps) {
            return current;
        }

        Set<String> exts = new HashSet<>();
        int extCount = GL11C.glGetInteger(GL30C.GL_NUM_EXTENSIONS);
        for (int i = 0; i < extCount; i++) {
            String ext = GL30C.glGetStringi(GL11C.GL_EXTENSIONS, i);
            if (ext != null) {
                exts.add(ext);
            }
        }

        boolean nvMesh = caps.GL_NV_mesh_shader && exts.contains("GL_NV_mesh_shader");
        boolean nvBary = caps.GL_NV_fragment_shader_barycentric && exts.contains("GL_NV_fragment_shader_barycentric");
        boolean extBary = exts.contains("GL_EXT_fragment_shader_barycentric");
        boolean minmax = (caps.GL_ARB_texture_filter_minmax && exts.contains("GL_ARB_texture_filter_minmax"))
                || (caps.GL_EXT_texture_filter_minmax && exts.contains("GL_EXT_texture_filter_minmax"));

        long ptrDraw = 0L;
        long ptrDrawIndirect = 0L;
        long ptrMultiIndirect = 0L;
        long ptrMultiCount = 0L;
        boolean extMesh = false;
        if (exts.contains("GL_EXT_mesh_shader") && GL.getFunctionProvider() != null) {
            ptrDraw = GL.getFunctionProvider().getFunctionAddress("glDrawMeshTasksEXT");
            ptrDrawIndirect = GL.getFunctionProvider().getFunctionAddress("glDrawMeshTasksIndirectEXT");
            ptrMultiIndirect = GL.getFunctionProvider().getFunctionAddress("glMultiDrawMeshTasksIndirectEXT");
            ptrMultiCount = GL.getFunctionProvider().getFunctionAddress("glMultiDrawMeshTasksIndirectCountEXT");
            extMesh = ptrDraw != 0L && ptrMultiCount != 0L;
        }

        int maxTasks = 0;
        if (nvMesh) {
            maxTasks = GL11C.glGetInteger(NVMeshShader.GL_MAX_DRAW_MESH_TASKS_COUNT_NV);
            if (GL11C.glGetError() != GL11C.GL_NO_ERROR || maxTasks <= 0) {
                maxTasks = DEFAULT_MAX_TASKS_FLOOR;
            }
        } else if (extMesh) {
            maxTasks = GL30C.glGetIntegeri(GL_MAX_TASK_WORK_GROUP_COUNT_EXT, 0);
            if (GL11C.glGetError() != GL11C.GL_NO_ERROR || maxTasks <= 0) {
                maxTasks = DEFAULT_MAX_TASKS_FLOOR;
            }
        }

        ProbeResult probed = new ProbeResult(
                caps,
                nvMesh,
                extMesh,
                nvBary,
                extBary,
                minmax,
                maxTasks,
                ptrDraw,
                ptrDrawIndirect,
                ptrMultiIndirect,
                ptrMultiCount
        );
        cached = probed;
        return probed;
    }

    public static boolean isNvMeshShaderAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && p.nvMeshShader;
    }

    public static boolean isExtMeshShaderAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && p.extMeshShader;
    }

    public static boolean isAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && (p.nvMeshShader || p.extMeshShader);
    }

    public static boolean isNvBarycentricAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && p.nvBarycentric;
    }

    public static boolean isExtBarycentricAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && p.extBarycentric;
    }

    public static boolean isFilterMinmaxAvailable() {
        ProbeResult p = ensureProbed();
        return p != null && p.filterMinmax;
    }

    public static int maxDrawMeshTasksCount() {
        ProbeResult p = ensureProbed();
        return p != null ? p.maxDrawMeshTasksCount : 0;
    }

    public static String summary() {
        ProbeResult p = ensureProbed();
        if (p == null) {
            return "no GL context";
        }
        return "NV_mesh_shader=" + p.nvMeshShader
                + " EXT_mesh_shader=" + p.extMeshShader
                + " NV_frag_barycentric=" + p.nvBarycentric
                + " EXT_frag_barycentric=" + p.extBarycentric
                + " filter_minmax=" + p.filterMinmax
                + " maxTasks=" + p.maxDrawMeshTasksCount;
    }

    public static void drawMeshTasksNV(int first, int count) {
        NVMeshShader.glDrawMeshTasksNV(first, count);
    }

    public static void drawMeshTasksIndirectNV(long indirect) {
        NVMeshShader.glDrawMeshTasksIndirectNV(indirect);
    }

    public static void multiDrawMeshTasksIndirectNV(long indirect, int drawCount, int stride) {
        NVMeshShader.glMultiDrawMeshTasksIndirectNV(indirect, drawCount, stride);
    }

    public static void multiDrawMeshTasksIndirectCountNV(long indirect, long drawCount, int maxDrawCount, int stride) {
        NVMeshShader.glMultiDrawMeshTasksIndirectCountNV(indirect, drawCount, maxDrawCount, stride);
    }

    public static void drawMeshTasksEXT(int numGroupsX, int numGroupsY, int numGroupsZ) {
        ProbeResult p = ensureProbed();
        if (p == null || p.fnDrawMeshTasksEXT == 0L) {
            throw new IllegalStateException("glDrawMeshTasksEXT not loaded");
        }
        JNI.callV(numGroupsX, numGroupsY, numGroupsZ, p.fnDrawMeshTasksEXT);
    }

    public static void drawMeshTasksIndirectEXT(long indirect) {
        ProbeResult p = ensureProbed();
        if (p == null || p.fnDrawMeshTasksIndirectEXT == 0L) {
            throw new IllegalStateException("glDrawMeshTasksIndirectEXT not loaded");
        }
        JNI.callPV(indirect, p.fnDrawMeshTasksIndirectEXT);
    }

    public static void multiDrawMeshTasksIndirectEXT(long indirect, int drawCount, int stride) {
        ProbeResult p = ensureProbed();
        if (p == null || p.fnMultiDrawMeshTasksIndirectEXT == 0L) {
            throw new IllegalStateException("glMultiDrawMeshTasksIndirectEXT not loaded");
        }
        JNI.callPV(indirect, drawCount, stride, p.fnMultiDrawMeshTasksIndirectEXT);
    }

    public static void multiDrawMeshTasksIndirectCountEXT(long indirect, long drawCount, int maxDrawCount, int stride) {
        ProbeResult p = ensureProbed();
        if (p == null || p.fnMultiDrawMeshTasksIndirectCountEXT == 0L) {
            throw new IllegalStateException("glMultiDrawMeshTasksIndirectCountEXT not loaded");
        }
        JNI.callPPV(indirect, drawCount, maxDrawCount, stride, p.fnMultiDrawMeshTasksIndirectCountEXT);
    }
}
