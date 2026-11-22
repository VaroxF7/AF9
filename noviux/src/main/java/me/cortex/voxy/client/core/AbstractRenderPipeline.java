package me.cortex.voxy.client.core;

import me.cortex.voxy.client.RenderStatistics;
import me.cortex.voxy.client.TimingStatistics;
import me.cortex.voxy.client.VoxyClient;
import me.cortex.voxy.client.core.model.ModelBakerySubsystem;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.client.core.rendering.hierachical.HierarchicalOcclusionTraverser;
import me.cortex.voxy.client.core.rendering.hierachical.NodeCleaner;
import me.cortex.voxy.client.core.rendering.post.FullscreenBlit;
import me.cortex.voxy.client.core.rendering.section.AbstractSectionRenderer;
import me.cortex.voxy.client.core.rendering.util.DownloadStream;
import me.cortex.voxy.common.util.TrackedObject;
import me.cortex.voxy.commonImpl.VoxyCommon;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.util.List;
import java.util.function.BooleanSupplier;

import static org.lwjgl.opengl.GL11C.GL_ALWAYS;
import static org.lwjgl.opengl.GL11C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL11C.GL_EQUAL;
import static org.lwjgl.opengl.GL11C.GL_KEEP;
import static org.lwjgl.opengl.GL11C.GL_NEAREST;
import static org.lwjgl.opengl.GL11C.GL_REPLACE;
import static org.lwjgl.opengl.GL11C.GL_STENCIL_TEST;
import static org.lwjgl.opengl.GL11C.glColorMask;
import static org.lwjgl.opengl.GL11C.glDisable;
import static org.lwjgl.opengl.GL11C.glEnable;
import static org.lwjgl.opengl.GL11C.glStencilFunc;
import static org.lwjgl.opengl.GL11C.glStencilMask;
import static org.lwjgl.opengl.GL11C.glStencilOp;
import static org.lwjgl.opengl.GL30C.GL_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30C.glBindFramebuffer;
import static org.lwjgl.opengl.GL42.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL42.GL_LEQUAL;
import static org.lwjgl.opengl.GL42.glDepthFunc;
import static org.lwjgl.opengl.GL42.*;
import static org.lwjgl.opengl.GL45.glClearNamedFramebufferfi;
import static org.lwjgl.opengl.GL45.glGetNamedFramebufferAttachmentParameteri;
import static org.lwjgl.opengl.GL45C.glBindTextureUnit;
import static org.lwjgl.opengl.GL45C.glBlitNamedFramebuffer;

public abstract class AbstractRenderPipeline extends TrackedObject {
    private final BooleanSupplier frexStillHasWork;

    private final AsyncNodeManager nodeManager;
    private final NodeCleaner nodeCleaner;
    private final HierarchicalOcclusionTraverser traversal;

    protected AbstractSectionRenderer<?,?> sectionRenderer;

    //Single pass vanilla mask: NEAR depth + stencil 0 wherever the game drew terrain (setup_stencil_depth.frag)
    private final FullscreenBlit depthStencilSetup = new FullscreenBlit("voxy:post/fullscreen2.vert", "voxy:post/setup_stencil_depth.frag");
    //Puts the FAR depth back under the vanilla mask once the LOD culling is done (fullscreen2.vert emits z = 1, FAR in standard Z)
    private final FullscreenBlit depthMaskReset = new FullscreenBlit("voxy:post/fullscreen2.vert", "voxy:post/noop.frag");
    private int maskedDepthTargetFb = -1;
    //Track B Reverse-Z variants (USE_REVERSE_Z: NEAR = 1, FAR = 0), created on first use, only when isReverseZ()
    private FullscreenBlit depthStencilSetupReverse;
    private FullscreenBlit depthMaskResetReverse;

    private static final int DEPTH_SAMPLER = glGenSamplers();
    static {
        glSamplerParameteri(DEPTH_SAMPLER, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(DEPTH_SAMPLER, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glSamplerParameteri(DEPTH_SAMPLER, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(DEPTH_SAMPLER, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(DEPTH_SAMPLER, GL_TEXTURE_COMPARE_MODE, GL_NONE);
    }

    protected AbstractRenderPipeline(AsyncNodeManager nodeManager, NodeCleaner nodeCleaner, HierarchicalOcclusionTraverser traversal, BooleanSupplier frexSupplier) {
        this.frexStillHasWork = frexSupplier;
        this.nodeManager = nodeManager;
        this.nodeCleaner = nodeCleaner;
        this.traversal = traversal;
    }

    /**
     * Track B Reverse-Z: true when this pipeline runs the LOD stages with GL_ZERO_TO_ONE clip control and a near = 1 / far = 0 depth
     * (see {@link me.cortex.voxy.client.core.rendering.ReverseZ}). Fixed for the lifetime of the pipeline. Only NormalRenderPipeline can
     * return true (-Dnoviux.reverseZ=true); shader pack pipelines stay standard Z.
     */
    public boolean isReverseZ() {
        return false;
    }

    /** Track B Reverse-Z: back to the game's GL_NEGATIVE_ONE_TO_ONE clip control and GL_LEQUAL (before finish() and when the frame ends) */
    public static void restoreStandardDepth() {
        org.lwjgl.opengl.GL45C.glClipControl(org.lwjgl.opengl.GL45C.GL_LOWER_LEFT, org.lwjgl.opengl.GL45C.GL_NEGATIVE_ONE_TO_ONE);
        glDepthFunc(GL_LEQUAL);
    }

    //Allows pipelines to configure model baking system
    public void setupExtraModelBakeryData(ModelBakerySubsystem modelService) {}

    public final void setSectionRenderer(AbstractSectionRenderer<?,?> sectionRenderer) {//Stupid java ordering not allowing something pre super
        if (this.sectionRenderer != null) throw new IllegalStateException();
        this.sectionRenderer = sectionRenderer;
    }

    //Called before the pipeline starts running, used to update uniforms etc
    public void preSetup(Viewport<?> viewport) {

    }

    protected abstract int setup(Viewport<?> viewport, int sourceFramebuffer, int srcWidth, int srcHeight);
    protected abstract void postOpaquePreTranslucent(Viewport<?> viewport);
    protected void finish(Viewport<?> viewport, int sourceFrameBuffer, int srcWidth, int srcHeight) {
        glDisable(GL_STENCIL_TEST);
        glBindFramebuffer(GL_FRAMEBUFFER, sourceFrameBuffer);
    }

    /** Noviux profiling only: cumulative nanoseconds per stage since the last log line (read and cleared by ClientHooks) plus a GPU timestamp per stage (GpuProfile) */
    public static final java.util.LinkedHashMap<String, Long> STAGE_NANOS = new java.util.LinkedHashMap<>();
    private long lastMark;
    private void mark(String stage) {
        long n = System.nanoTime();
        STAGE_NANOS.merge(stage, n - this.lastMark, Long::sum);
        this.lastMark = n;
        me.cortex.voxy.forge.GpuProfile.stamp(stage);
    }

    public void runPipeline(Viewport<?> viewport, int sourceFrameBuffer, int srcWidth, int srcHeight) {
        this.lastMark = System.nanoTime();
        int depthTexture = this.setup(viewport, sourceFrameBuffer, srcWidth, srcHeight);
        this.mark("setup");

        var rs = ((AbstractSectionRenderer)this.sectionRenderer);
        rs.renderOpaque(viewport);
        this.mark("renderOpaque");
        var occlusionDebug = VoxyClient.getOcclusionDebugState();
        if (occlusionDebug==0) {
            this.innerPrimaryWork(viewport, depthTexture);
            this.mark("innerPrimaryWork");
        }
        if (occlusionDebug<=1) {
            rs.buildDrawCalls(viewport);
            this.mark("buildDrawCalls");
        }
        rs.renderTemporal(viewport);

        this.resetVanillaMaskDepth();

        this.postOpaquePreTranslucent(viewport);
        this.mark("postOpaquePreTranslucent");

        rs.renderTranslucent(viewport);
        this.mark("renderTranslucent");

        if (this.isReverseZ()) {
            //Track B Reverse-Z: the final blit and everything after it (clouds, the game) is standard Z again
            restoreStandardDepth();
        }
        this.finish(viewport, sourceFrameBuffer, srcWidth, srcHeight);
        this.mark("finish");
        glBindFramebuffer(GL_FRAMEBUFFER, sourceFrameBuffer);
    }

    /**
     * Seeds the LOD depth/stencil from the game's depth in one fullscreen pass: wherever vanilla terrain was drawn the stencil becomes 0 (the LOD never draws there)
     * and the depth becomes NEAR, so the Hi-Z pyramid and the section occlusion raster treat vanilla terrain as an occluder and LOD sections hidden behind it are culled.
     * Upstream Voxy did this in three passes and the last one ran with GL_DEPTH_TEST disabled, which suppresses every depth write (GL 4.6 17.3.4): the NEAR depth never
     * landed and vanilla terrain never occluded anything. Everything after the culling (SSAO, the final blit, clouds, shader packs) still sees FAR there, see
     * {@link #resetVanillaMaskDepth()}.
     */
    protected void initDepthStencil(int sourceFrameBuffer, int targetFb, int srcWidth, int srcHeight, int width, int height) {
        boolean reverseZ = this.isReverseZ();
        glClearNamedFramebufferfi(targetFb, GL_DEPTH_STENCIL, 0, reverseZ ? 0.0f : 1.0f, 1);//FAR (Track B Reverse-Z: 0)
        glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetFb);
        this.maskedDepthTargetFb = targetFb;

        int depthTexture = glGetNamedFramebufferAttachmentParameteri(sourceFrameBuffer, GL_DEPTH_ATTACHMENT, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        glBindTextureUnit(0, depthTexture);
        //Like upstream Voxy (after 0.2.6): nearest sampling, and the source depth is only read in the part the pack renders into.
        // A pack with a render scale and useViewportDims (Photon TAAU, default 0.75) draws the vanilla terrain into the bottom left
        // width x height corner of its full size depth texture; sampling the whole texture stretched that mask over the LOD buffer,
        // so the LOD was drawn over near vanilla terrain and holes opened where it should show.
        glBindSampler(0, DEPTH_SAMPLER);
        FullscreenBlit setupBlit = this.depthStencilSetup;
        if (reverseZ) {//Track B Reverse-Z: writes NEAR = 1
            if (this.depthStencilSetupReverse == null) {
                this.depthStencilSetupReverse = new FullscreenBlit("voxy:post/fullscreen2.vert", "voxy:post/setup_stencil_depth.frag", a->a.define("USE_REVERSE_Z"));
            }
            setupBlit = this.depthStencilSetupReverse;
        }
        setupBlit.bind();
        glUniform2f(1, ((float) width) / srcWidth, ((float) height) / srcHeight);
        glUniform4f(3, 0, 0, 0, 0);//seam band off (SeamFade is disabled)

        glColorMask(false,false,false,false);
        glEnable(GL_STENCIL_TEST);
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
        glStencilFunc(GL_ALWAYS, 0, 0xFF);
        glStencilMask(0xFF);
        //The depth test must be enabled for gl_FragDepth to be written at all; ALWAYS makes it a plain store
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_ALWAYS);
        glDepthMask(true);

        setupBlit.blit();
        glBindSampler(0, 0);

        glDisable(GL_DEPTH_TEST);
        glDepthFunc(reverseZ ? GL_GEQUAL : GL_LEQUAL);//Track B Reverse-Z: nearer is larger
        glColorMask(true,true,true,true);

        //Make voxy terrain render only where there isnt mc terrain
        glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP);
        glStencilFunc(GL_EQUAL, 1, 0xFF);
    }

    /**
     * After the LOD culling (Hi-Z build, traversal, section occlusion raster, temporal draw) the NEAR depth under the vanilla mask has done its job: put FAR back there
     * (stencil 0 pixels only) so the SSAO, the final depth blit, the cloud depth test and the shader pack depth samplers see exactly the depth they saw before.
     */
    private void resetVanillaMaskDepth() {
        if (this.maskedDepthTargetFb == -1) return;
        glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.maskedDepthTargetFb);
        glColorMask(false,false,false,false);
        glEnable(GL_STENCIL_TEST);
        glStencilMask(0xFF);
        glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP);
        glStencilFunc(GL_EQUAL, 0, 0xFF);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_ALWAYS);
        glDepthMask(true);

        if (this.isReverseZ()) {
            //Track B Reverse-Z: fullscreen2.vert's z = 1 would be NEAR with GL_ZERO_TO_ONE, write FAR = 0 explicitly
            if (this.depthMaskResetReverse == null) {
                this.depthMaskResetReverse = new FullscreenBlit("voxy:post/fullscreen2.vert", "voxy:post/write_far_depth.frag", a->a.define("USE_REVERSE_Z"));
            }
            this.depthMaskResetReverse.blit();
        } else {
            this.depthMaskReset.blit();
        }

        glDisable(GL_DEPTH_TEST);
        glDepthFunc(this.isReverseZ() ? GL_GEQUAL : GL_LEQUAL);
        glColorMask(true,true,true,true);
        glStencilFunc(GL_EQUAL, 1, 0xFF);
    }

    private static final long SCRATCH = MemoryUtil.nmemAlloc(4*4*4);
    protected static void transformBlitDepth(FullscreenBlit blitShader, int srcDepthTex, int dstFB, Viewport<?> viewport, Matrix4f targetTransform) {
        // at this point the dst frame buffer doesn't have a stencil attachment so we don't need to keep the stencil test on for the blit
        // in the worst case the dstFB does have a stencil attachment causing this pass to become 'corrupted'
        glDisable(GL_STENCIL_TEST);
        glBindFramebuffer(GL30.GL_FRAMEBUFFER, dstFB);

        blitShader.bind();
        glBindTextureUnit(0, srcDepthTex);
        new Matrix4f(viewport.MVP).invert().getToAddress(SCRATCH);
        nglUniformMatrix4fv(1, 1, false, SCRATCH);//inverse fromProjection
        targetTransform.getToAddress(SCRATCH);//new Matrix4f(tooProjection).mul(vp.modelView).get(data);
        nglUniformMatrix4fv(2, 1, false, SCRATCH);//tooProjection

        glEnable(GL_DEPTH_TEST);
        blitShader.blit();
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_DEPTH_TEST);
    }

    protected void innerPrimaryWork(Viewport<?> viewport, int depthBuffer) {

        //Compute the mip chain
        viewport.hiZBuffer.buildMipChain(depthBuffer, viewport.width, viewport.height);

        do {
            TimingStatistics.main.stop();
            TimingStatistics.dynamic.start();

            TimingStatistics.D.start();
            //Tick download stream
            DownloadStream.INSTANCE.tick();
            TimingStatistics.D.stop();

            this.nodeManager.tick(this.traversal.getNodeBuffer(), this.nodeCleaner);
            //glFlush();

            this.nodeCleaner.tick(this.traversal.getNodeBuffer());//Probably do this here??

            TimingStatistics.dynamic.stop();
            TimingStatistics.main.start();

            glMemoryBarrier(GL_FRAMEBUFFER_BARRIER_BIT | GL_PIXEL_BUFFER_BARRIER_BIT);

            TimingStatistics.F.start();
            this.traversal.doTraversal(viewport);
            TimingStatistics.F.stop();
        } while (this.frexStillHasWork.getAsBoolean());
    }

    @Override
    protected void free0() {
        this.sectionRenderer.free();
        this.depthStencilSetup.delete();
        this.depthMaskReset.delete();
        if (this.depthStencilSetupReverse != null) this.depthStencilSetupReverse.delete();
        if (this.depthMaskResetReverse != null) this.depthMaskResetReverse.delete();
        super.free0();
    }

    public void addDebug(List<String> debug) {
        this.sectionRenderer.addDebug(debug);
        RenderStatistics.addDebug(debug);
    }

    //Binds the framebuffer and any other bindings needed for rendering
    public abstract void setupAndBindOpaque(Viewport<?> viewport);
    public abstract void setupAndBindTranslucent(Viewport<?> viewport);


    public void bindUniforms() {
        this.bindUniforms(-1);
    }

    public void bindUniforms(int index) {
    }

    //null means no function, otherwise return the taa injection function
    public String taaFunction(String functionName) {
        return this.taaFunction(-1, functionName);
    }

    public String taaFunction(int uboBindingPoint, String functionName) {
        return null;
    }

    //null means dont transform the shader
    public String patchOpaqueShader(AbstractSectionRenderer<?,?> renderer, String input) {
        return null;
    }

    //Returning null means apply the same patch as the opaque
    public String patchTranslucentShader(AbstractSectionRenderer<?,?> renderer, String input) {
        return null;
    }

    //Null means no scaling factor
    public float[] getRenderScalingFactor() {return null;}

}
