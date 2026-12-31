package com.ashfall.upscale.pipeline;

import com.ashfall.upscale.AshfallUpscaleMod;
import com.ashfall.upscale.UpscaleConfig;
import com.ashfall.upscale.mixin.LevelRendererAccessor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageCopy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Connects the upscalers to the game's frame: provides the smaller world target, jitters the camera, builds
 * motion vectors and writes the upscaled image into the game's main target. Render thread only.
 */
public final class WorldUpscaler {

    private static final Logger LOGGER = LoggerFactory.getLogger("Ashfall Upscale");
    private static final WorldUpscaler INSTANCE = new WorldUpscaler();

    private static final float CAMERA_NEAR = 0.05f;
    /** A longer way in one frame is a teleport, not movement. */
    private static final double CAMERA_CUT_DISTANCE = 32.0;
    private static final double ENTITY_MOTION_DISTANCE = 96.0;

    public static final RenderPipeline RESAMPLE_DEPTH = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath(AshfallUpscaleMod.MOD_ID, "pipeline/resample_depth"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader(Identifier.fromNamespaceAndPath(AshfallUpscaleMod.MOD_ID, "core/resample_depth"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
            .build();

    private RenderTarget worldTarget;
    private StorageImage output;
    private StorageImage motionVectors;
    private MotionVectorPass motionPass;
    private GpuTimer timer;

    /**
     * World-pass versions of the game's shared mipmapped samplers. Kept until the game ends like the shared
     * ones, because a texture that loads during the world pass holds on to its sampler.
     */
    private final Map<MipmapSamplerKey, GpuSampler> mipmapSamplers = new HashMap<>();
    private float textureLodBias;

    private boolean active;
    private boolean shaderPackActive;
    /** The shader pack uses our jitter and leaves the anti-aliasing to the upscaler. */
    private boolean packTakenOver;
    private boolean unsupportedTargetLogged;
    private long frame;
    private long lastFrameNanos;

    private final Matrix4f projection = new Matrix4f();
    private boolean hasHistory;
    private final Matrix4d previousViewProj = new Matrix4d();
    private Vec3 previousCameraPos = Vec3.ZERO;
    private boolean previousFirstPerson;
    private Entity previousCameraEntity;

    private WorldUpscaler() {
    }

    public static WorldUpscaler get() {
        return INSTANCE;
    }

    /** The target world rendering has to use right now, or null for the game's main target. */
    public RenderTarget activeWorldTarget() {
        return active ? worldTarget : null;
    }

    /** Start of {@code GameRenderer.renderLevel}. */
    public void begin(RenderTarget main, LevelRenderState level) {
        CameraRenderState camera = level.cameraRenderState;
        active = false;
        VulkanDevice device = VulkanRuntime.device();
        UpscalerManager manager = UpscalerManager.get();
        // Panorama screenshots render six unrelated views; upscaling them would only smear them
        if (device != null && !camera.isPanoramicMode && isSupported(main)) {
            shaderPackActive = ShaderPackCompat.isShaderPackInUse();
            ResolutionSplitState split = manager.splitState();
            if (worldTarget != null) {
                split.attachRenderTargets(colorRef(worldTarget), depthRef(worldTarget), VulkanImageRef.EMPTY);
            }
            boolean packJitter = shaderPackActive && ShaderPackCompat.canReplaceAntiAliasing();
            manager.beginWorldPass(main.width, main.height, !shaderPackActive || packJitter);
            if (split.isUpscalingEnabled()) {
                ensureTargets(device, main, split);
                active = true;
            }
            packTakenOver = active && packJitter && manager.activeBackendType().requiresTemporalInputs();
        }
        ShaderPackCompat.setJitter(active && packTakenOver,
                manager.haltonJitter().frameJitterX(), manager.haltonJitter().frameJitterY());
        updateTextureLodBias(level);
        if (!active) {
            hasHistory = false;
            manager.haltonJitter().enterScope(HaltonJitter.RenderPassScope.IDLE);
        }
        // The game keeps the glowing-entity outline target at window size, but it is drawn together with the
        // world and must have the same size as the world target
        LevelRenderer levelRenderer = Minecraft.getInstance().levelRenderer;
        RenderTarget outline = ((LevelRendererAccessor) levelRenderer).ashfallUpscale$entityOutlineTarget();
        RenderTarget world = active ? worldTarget : main;
        if (outline.width != world.width || outline.height != world.height) {
            levelRenderer.resize(world.width, world.height);
        }
    }

    /**
     * At a lower resolution the GPU picks smaller texture mip levels, and no upscaler can bring that detail
     * back. AMD and NVIDIA ask for the levels of the full-resolution picture, plus one more when frames are
     * accumulated.
     */
    private void updateTextureLodBias(LevelRenderState level) {
        float bias = 0.0f;
        if (active) {
            ResolutionSplitState split = UpscalerManager.get().splitState();
            boolean accumulates = UpscalerManager.get().activeBackendType().requiresTemporalInputs()
                    && (!shaderPackActive || packTakenOver);
            bias = textureLodBias(split.renderWidth(), split.displayWidth(), accumulates);
            // Steps of 1/8 keep the number of samplers small while a window is resized
            bias = Math.round(bias * 8.0f) / 8.0f;
        }
        if (bias != textureLodBias) {
            textureLodBias = bias;
            level.shouldResetChunkLayerSampler = true;
        }
    }

    static float textureLodBias(int renderWidth, int displayWidth, boolean accumulates) {
        float bias = (float) (Math.log((double) renderWidth / displayWidth) / Math.log(2.0));
        return accumulates ? bias - 1.0f : bias;
    }

    /** Mip bias for samplers created right now; 0 outside the world pass. */
    public float activeTextureLodBias() {
        return active ? textureLodBias : 0.0f;
    }

    /** The world pass's version of a shared mipmapped sampler, or null when the shared one is right. */
    public GpuSampler mipmapSampler(AddressMode u, AddressMode v, FilterMode min, FilterMode mag) {
        if (activeTextureLodBias() == 0.0f) {
            return null;
        }
        int modes = u.ordinal() | v.ordinal() << 1 | min.ordinal() << 2 | mag.ordinal() << 3;
        return mipmapSamplers.computeIfAbsent(new MipmapSamplerKey(modes, textureLodBias),
                key -> RenderSystem.getDevice().createSampler(u, v, min, mag, 1, OptionalDouble.empty()));
    }

    private record MipmapSamplerKey(int modes, float lodBias) {
    }

    private boolean isSupported(RenderTarget main) {
        GpuFormat color = main.getColorTexture().getFormat();
        GpuFormat depth = main.getDepthTexture().getFormat();
        if (color == GpuFormat.RGBA8_UNORM && depth == GpuFormat.D32_FLOAT) {
            return true;
        }
        if (!unsupportedTargetLogged) {
            unsupportedTargetLogged = true;
            LOGGER.warn("Upscaling is off: another mod changed the main render target to {} / {}", color, depth);
        }
        return false;
    }

    private void ensureTargets(VulkanDevice device, RenderTarget main, ResolutionSplitState split) {
        int width = split.renderWidth();
        int height = split.renderHeight();
        if (worldTarget == null || worldTarget.width != width || worldTarget.height != height) {
            if (worldTarget == null) {
                worldTarget = new TextureTarget("Ashfall Upscale World", width, height,
                        GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            } else {
                worldTarget.resize(width, height);
            }
            if (motionVectors != null) {
                motionVectors.release();
            }
            motionVectors = new StorageImage(device, VK12.VK_FORMAT_R16G16_SFLOAT, width, height);
            hasHistory = false;
            // Ashfall LOD draws into the images it was given at the start of the pass
            split.attachRenderTargets(colorRef(worldTarget), depthRef(worldTarget), VulkanImageRef.EMPTY);
            split.beginWorldPass(UpscalerManager.get().haltonJitter(), UpscalerManager.get().lodDepthBridge());
        }
        if (output == null || !output.matches(main.width, main.height)) {
            if (output != null) {
                output.release();
            }
            output = new StorageImage(device, VK12.VK_FORMAT_R8G8B8A8_UNORM, main.width, main.height);
            hasHistory = false;
        }
        if (motionPass == null) {
            motionPass = new MotionVectorPass(device);
            timer = new GpuTimer(device.vkDevice());
        }
    }

    /** Remembers the clean world projection and returns the one the world is drawn with. */
    public Matrix4f captureAndJitter(Matrix4f worldProjection) {
        projection.set(worldProjection);
        if (!active || packTakenOver) {
            // A shader pack that was taken over moves the camera in its own shaders
            return worldProjection;
        }
        ResolutionSplitState split = UpscalerManager.get().splitState();
        return UpscalerManager.get().haltonJitter()
                .applyToProjection(worldProjection, split.renderWidth(), split.renderHeight());
    }

    /** After the world, before the first-person hand: upscales into the main target. */
    public void end(RenderTarget main, LevelRenderState level, boolean mainDepthNeeded) {
        if (!active) {
            return;
        }
        active = false;
        UpscalerManager manager = UpscalerManager.get();
        CameraRenderState camera = level.cameraRenderState;
        int width = worldTarget.width;
        int height = worldTarget.height;

        Matrix4d viewProj = new Matrix4d(projection).mul(new Matrix4d(camera.viewRotationMatrix));
        Matrix4d inverse = viewProj.invert(new Matrix4d());
        Entity cameraEntity = Minecraft.getInstance().getCameraEntity();
        Vec3 moved = camera.pos.subtract(previousCameraPos);
        boolean reset = !hasHistory
                || manager.isCameraResetPending()
                || moved.lengthSqr() > CAMERA_CUT_DISTANCE * CAMERA_CUT_DISTANCE
                || camera.isFirstPerson != previousFirstPerson
                || cameraEntity != previousCameraEntity;
        Matrix4d previous = reset
                ? new Matrix4d(viewProj)
                : new Matrix4d(previousViewProj).translate(moved.x, moved.y, moved.z);

        long now = System.nanoTime();
        float frameMs = Math.clamp((now - lastFrameNanos) / 1_000_000.0f, 0.1f, 200.0f);
        lastFrameNanos = now;
        frame++;

        VulkanDevice device = VulkanRuntime.device();
        VulkanCommandEncoder encoder = device.createCommandEncoder();
        VkCommandBuffer cmd = encoder.allocateAndBeginTransientCommandBuffer();
        output.prepare(cmd);
        motionVectors.prepare(cmd);
        ComputePass.fullBarrier(cmd);
        timer.begin(cmd);

        boolean temporal = manager.activeBackendType().requiresTemporalInputs();
        if (temporal) {
            int flags = shaderPackActive ? MotionVectorPass.FLAG_HAND_IN_DEPTH : 0;
            EntityVelocityTracker tracker = manager.entityVelocityTracker();
            tracker.beginFrame(frame);
            if (UpscaleConfig.enableEntityVelocity() && Minecraft.getInstance().level != null) {
                recordEntities(tracker, camera, cameraEntity, level.worldPartialTicks);
                flags |= MotionVectorPass.FLAG_ENTITIES;
            }
            motionPass.record(cmd, viewOf(worldTarget.getDepthTextureView()), motionVectors, width, height,
                    new Matrix4f(inverse), new Matrix4f(previous), tracker, flags);
            ComputePass.fullBarrier(cmd);
        }

        IVulkanUpscaler.DispatchMetrics metrics = manager.endWorldPassAndUpscale(
                inputs(cmd, main, camera, viewProj, inverse, previous, reset, frameMs, manager.haltonJitter()));
        ComputePass.fullBarrier(cmd);
        long mainImage = imageOf(main.getColorTexture());
        if (metrics.executed()) {
            copy(cmd, output.image(), mainImage, main.width, main.height);
        } else {
            // Never show a missing world: stretch the low-resolution image instead
            stretch(cmd, imageOf(worldTarget.getColorTexture()), width, height, mainImage, main.width, main.height);
        }
        timer.end(cmd);
        ComputePass.fullBarrier(cmd);
        StorageImage.check(VK12.vkEndCommandBuffer(cmd), "vkEndCommandBuffer");
        encoder.execute(cmd);
        manager.recordGpuTime(timer.lastMs());

        if (mainDepthNeeded) {
            resampleDepth(main);
        }

        hasHistory = metrics.executed() && temporal;
        previousViewProj.set(viewProj);
        previousCameraPos = camera.pos;
        previousFirstPerson = camera.isFirstPerson;
        previousCameraEntity = cameraEntity;
    }

    private UpscaleFrameInputs inputs(VkCommandBuffer cmd, RenderTarget main, CameraRenderState camera,
                                      Matrix4d viewProj, Matrix4d inverse, Matrix4d previous,
                                      boolean reset, float frameMs, HaltonJitter jitter) {
        int width = worldTarget.width;
        int height = worldTarget.height;
        Matrix4f view = camera.viewRotationMatrix;
        return new UpscaleFrameInputs(
                cmd.address(),
                colorRef(worldTarget),
                depthRef(worldTarget),
                motionVectors.ref(),
                VulkanImageRef.EMPTY,
                VulkanImageRef.EMPTY,
                output.ref(),
                width, height, main.width, main.height,
                jitter.frameJitterX(), jitter.frameJitterY(),
                width, height,
                frameMs,
                1.0f,
                CAMERA_NEAR, camera.depthFar,
                (float) (2.0 * Math.atan(1.0 / Math.abs(camera.projectionMatrix.m11()))),
                true,
                false,
                reset,
                UpscaleConfig.enableRcas(), UpscaleConfig.rcasSharpness(),
                projection.get(new float[16]),
                viewProj.get(new float[16]),
                inverse.get(new float[16]),
                previous.get(new float[16]),
                new float[]{(float) camera.pos.x, (float) camera.pos.y, (float) camera.pos.z},
                new float[]{view.m01(), view.m11(), view.m21()},
                new float[]{view.m00(), view.m10(), view.m20()},
                new float[]{-view.m02(), -view.m12(), -view.m22()},
                frame
        );
    }

    private static void recordEntities(EntityVelocityTracker tracker, CameraRenderState camera, Entity cameraEntity,
                                       float partialTicks) {
        Vec3 origin = camera.pos;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (entity == cameraEntity && camera.isFirstPerson) {
                continue;
            }
            Vec3 position = entity.getPosition(partialTicks);
            if (position.distanceToSqr(origin) > ENTITY_MOTION_DISTANCE * ENTITY_MOTION_DISTANCE) {
                continue;
            }
            // Slightly wider for limbs and held items, but not reaching into the ground below
            AABB box = entity.getBoundingBox()
                    .move(position.subtract(entity.position()).subtract(origin))
                    .inflate(0.15, 0.1, 0.15);
            tracker.recordEntity(entity.getId(), position.x, position.y, position.z,
                    (float) box.minX, (float) (box.minY + 0.13), (float) box.minZ,
                    (float) box.maxX, (float) box.maxY, (float) box.maxZ);
        }
        tracker.pruneStale(4L);
    }

    private void resampleDepth(RenderTarget main) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Ashfall Upscale depth", RenderPassLayouts.DEPTH_ONLY, main.getDepthTextureView())) {
            pass.setUniform("InSampler", worldTarget.getDepthTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setPipeline(RenderSystem.getCompiledPipeline(RESAMPLE_DEPTH, pass.activeSubpass()));
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void copy(VkCommandBuffer cmd, long from, long to, int width, int height) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
            region.srcSubresource().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.dstSubresource().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.extent().set(width, height, 1);
            VK12.vkCmdCopyImage(cmd, from, VK12.VK_IMAGE_LAYOUT_GENERAL, to, VK12.VK_IMAGE_LAYOUT_GENERAL, region);
        }
    }

    private static void stretch(VkCommandBuffer cmd, long from, int fromWidth, int fromHeight,
                                long to, int toWidth, int toHeight) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            region.srcSubresource().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.dstSubresource().aspectMask(VK12.VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            region.srcOffsets(1).set(fromWidth, fromHeight, 1);
            region.dstOffsets(1).set(toWidth, toHeight, 1);
            VK12.vkCmdBlitImage(cmd, from, VK12.VK_IMAGE_LAYOUT_GENERAL, to, VK12.VK_IMAGE_LAYOUT_GENERAL,
                    region, VK12.VK_FILTER_LINEAR);
        }
    }

    private static VulkanImageRef colorRef(RenderTarget target) {
        return ref(target.getColorTexture(), target.getColorTextureView(), VK12.VK_FORMAT_R8G8B8A8_UNORM,
                VK12.VK_IMAGE_USAGE_SAMPLED_BIT | VK12.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT);
    }

    private static VulkanImageRef depthRef(RenderTarget target) {
        return ref(target.getDepthTexture(), target.getDepthTextureView(), VK12.VK_FORMAT_D32_SFLOAT,
                VK12.VK_IMAGE_USAGE_SAMPLED_BIT | VK12.VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT);
    }

    private static VulkanImageRef ref(GpuTexture texture, GpuTextureView view, int format, int usage) {
        return new VulkanImageRef(imageOf(texture), viewOf(view), 0L, format, VK12.VK_IMAGE_LAYOUT_GENERAL,
                texture.getWidth(0), texture.getHeight(0), 1, 1,
                usage | VK12.VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK12.VK_IMAGE_USAGE_TRANSFER_DST_BIT, 0);
    }

    private static long imageOf(GpuTexture texture) {
        return ((VulkanGpuTexture) texture).vkImage();
    }

    private static long viewOf(GpuTextureView view) {
        return ((VulkanGpuTextureView) view).vkImageView();
    }

    /** Frees everything on shutdown; the GPU objects go once their last frame is done. */
    public void close() {
        active = false;
        hasHistory = false;
        previousCameraEntity = null;
        mipmapSamplers.values().forEach(GpuSampler::close);
        mipmapSamplers.clear();
        if (worldTarget != null) {
            worldTarget.destroyBuffers();
            worldTarget = null;
        }
        if (output != null) {
            output.release();
            output = null;
        }
        if (motionVectors != null) {
            motionVectors.release();
            motionVectors = null;
        }
        if (motionPass != null) {
            motionPass.release();
            timer.release();
            motionPass = null;
            timer = null;
        }
    }
}
