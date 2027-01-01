package com.ashfall.core.client.sky;

import com.ashfall.core.AshfallCore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer.SkyElement;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.CustomSkyboxRenderer;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The sky of one of Ashfall's planets: stars, the sun and the bodies that hang in it, each with the light round it. The
 * dimension type names its sky in the attribute {@code neoforge:custom_skybox}; the angles and the star light come from the
 * dimension's timeline ({@code data/ashfall/timeline}), and the colour behind it all is the fog's.
 */
public final class PlanetSky implements CustomSkyboxRenderer {

    /** How a body moves: with the sun, against it, or not at all. */
    private enum Motion {
        DAY, DAY_REVERSED, STILL
    }

    /**
     * @param size     half the picture's width, seen 100 blocks off
     * @param glow     colour of the light round it, {@code glowSize} its half width
     * @param x        turn from straight up, degrees about the east-west axis
     * @param z        and about the north-south axis
     * @param additive seen through haze: only adds its light
     */
    private record Body(String texture, float size, int glow, float glowSize, float x, float z, Motion motion,
                        boolean additive) {

        Identifier file() {
            return AshfallCore.id("textures/environment/" + texture + ".png");
        }
    }

    private static final Identifier GLOW = AshfallCore.id("textures/environment/glow.png");
    private static final int STARS = 13000;
    private static final int SUNLIGHT = 0xFFFFD9;

    private static final Map<String, PlanetSky> SKIES = Map.of(
            "asteroid_field", new PlanetSky(STARS, sun(4, SUNLIGHT, 12, false), below("ceres", 60, 0xAAA096, 180)),
            "ceres", new PlanetSky(3000, sun(3, SUNLIGHT, 9, false),
                    new Body("asteroid_field", 1.2F, 0xA0968C, 3, -30, 150, Motion.DAY, true)),
            "helios", new PlanetSky(0, new Body("helios", 140, 0xFFAA3C, 400, 0, 0, Motion.STILL, true)),
            "helios_orbit", new PlanetSky(STARS, below("helios", 90, 0xFFAA3C, 270)),
            "kronos", new PlanetSky(900, sun(3.5F, 0xFFECBE, 10, true),
                    new Body("zephyr", 22, 0xF2B96B, 44, 20, 200, Motion.DAY_REVERSED, true)),
            "kronos_orbit", new PlanetSky(STARS, sun(4, SUNLIGHT, 12, false), below("kronos", 110, 0xE8D8A8, 330)),
            "zephyr", new PlanetSky(900, sun(6, 0xFFD696, 18, true),
                    new Body("kronos", 34, 0xE8D8A8, 60, -35, 160, Motion.DAY_REVERSED, true)),
            "zephyr_orbit", new PlanetSky(STARS, sun(7, SUNLIGHT, 21, false), below("zephyr", 80, 0xF2B96B, 240)));

    /** The meshes, the same for every sky. */
    private static GpuBuffer stars, quad, colorQuad;

    private final int starCount;
    private final List<Body> bodies;

    private PlanetSky(int starCount, Body... bodies) {
        this.starCount = starCount;
        this.bodies = List.of(bodies);
    }

    private static Body sun(float size, int glow, float glowSize, boolean additive) {
        return new Body("sun", size, glow, glowSize, 0, 0, Motion.DAY, additive);
    }

    /** The planet an orbit lies over: straight down. */
    private static Body below(String texture, float size, int glow, float glowSize) {
        return new Body(texture, size, glow, glowSize, 180, 0, Motion.STILL, false);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterEvent event) -> SKIES.forEach((name, sky) -> event.register(
                NeoForgeClientRegistries.Keys.CUSTOM_SKYBOX_RENDERER, AshfallCore.id(name), () -> sky)));
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
            if (stars == null && Minecraft.getInstance().level != null) prepare();
        });
    }

    /** Makes the meshes and loads the pictures. Nothing may be uploaded while the sky is drawn, so this runs before the frame. */
    private static void prepare() {
        stars = upload("Ashfall stars", DefaultVertexFormat.POSITION, PlanetSky::stars);
        quad = upload("Ashfall sky quad", DefaultVertexFormat.POSITION_TEX,
                builder -> corners((x, z, u, v) -> builder.addVertex(x, 0, z).setUv(u, v)));
        colorQuad = upload("Ashfall sky planet", DefaultVertexFormat.POSITION_TEX_COLOR,
                builder -> corners((x, z, u, v) -> builder.addVertex(x, 0, z).setUv(u, v).setColor(-1)));
        RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(STARS * 6);
        var textures = Minecraft.getInstance().getTextureManager();
        textures.getTexture(GLOW);
        for (PlanetSky sky : SKIES.values()) sky.bodies.forEach(body -> textures.getTexture(body.file()));
    }

    @Override
    public boolean renderSky(RenderPass pass, LevelRenderState level, SkyRenderState sky, Matrix4fc modelView) {
        if (stars == null) return true;
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        if (starCount > 0 && sky.starBrightness > 0) {
            stack.pushMatrix();
            stack.rotateY(-Mth.HALF_PI).rotateX(sky.starAngle);
            float light = sky.starBrightness;
            draw(pass, SkyElement.STARS, null, stars, starCount * 6, new Matrix4f(stack), new Vector4f(light, light, light, light));
            stack.popMatrix();
        }
        for (Body body : bodies) {
            stack.pushMatrix();
            float turn = body.motion == Motion.STILL ? 0 : body.motion == Motion.DAY ? sky.sunAngle : -sky.sunAngle;
            stack.rotateY(-Mth.HALF_PI).rotateX(turn).rotateX(body.x * Mth.DEG_TO_RAD).rotateZ(body.z * Mth.DEG_TO_RAD)
                    .translate(0, 100, 0);
            draw(pass, SkyElement.CELESTIAL, GLOW, quad, 6, new Matrix4f(stack).scale(body.glowSize, 1, body.glowSize),
                    new Vector4f(ARGB.redFloat(body.glow), ARGB.greenFloat(body.glow), ARGB.blueFloat(body.glow), 0.6F));
            Matrix4f disc = new Matrix4f(stack).scale(body.size, 1, body.size);
            if (body.additive) {
                draw(pass, SkyElement.CELESTIAL, body.file(), quad, 6, disc, new Vector4f(1));
            } else {
                draw(pass, SkyElement.END_SKY, body.file(), colorQuad, 6, disc, new Vector4f(1));
            }
            stack.popMatrix();
        }
        return true;
    }

    private static void draw(RenderPass pass, SkyElement element, Identifier texture, GpuBuffer vertices, int indices,
                             Matrix4f matrix, Vector4f color) {
        var sequence = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        var index = sequence.getBuffer(indices);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(matrix, color);
        pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.sky(new RenderPipelines.SkyParameters(element)),
                pass.activeSubpass()));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        if (texture != null) {
            var handle = Minecraft.getInstance().getTextureManager().getTexture(texture);
            pass.setUniform("Sampler0", handle.textureView(), handle.sampler());
        }
        pass.setVertexBuffer(0, vertices.slice());
        pass.setIndexBuffer(index, sequence.type());
        pass.drawIndexed(indices, 1, 0, 0, 0);
    }

    private static GpuBuffer upload(String name, VertexFormat format, Consumer<BufferBuilder> fill) {
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(4096)) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            fill.accept(builder);
            try (var mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> name, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            }
        }
    }

    private interface Corner {

        void add(float x, float z, float u, float v);
    }

    private static void corners(Corner corner) {
        corner.add(-1, -1, 0, 0);
        corner.add(1, -1, 1, 0);
        corner.add(1, 1, 1, 1);
        corner.add(-1, 1, 0, 1);
    }

    /** Square stars on a sphere, most of them faint and small; every other one lies in a band, like the Milky Way. */
    private static void stars(BufferBuilder builder) {
        RandomSource random = RandomSource.create(20261231L);
        for (int i = 0; i < STARS; i++) {
            Vector3f at;
            do {
                at = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1);
            } while (at.lengthSquared() < 0.01F || at.lengthSquared() > 1);
            if (i % 2 == 0) at.y = at.y * 0.22F + at.x * 0.45F;
            at.normalize(100);
            float size = 0.06F + 0.17F * (float) Math.pow(random.nextFloat(), 5);
            Matrix4f turn = new Matrix4f().translation(at).rotateTowards(new Vector3f(at).negate(), new Vector3f(0, 1, 0.01F))
                    .rotateZ(random.nextFloat() * Mth.TWO_PI);
            builder.addVertex(turn.transformPosition(new Vector3f(size, -size, 0)));
            builder.addVertex(turn.transformPosition(new Vector3f(size, size, 0)));
            builder.addVertex(turn.transformPosition(new Vector3f(-size, size, 0)));
            builder.addVertex(turn.transformPosition(new Vector3f(-size, -size, 0)));
        }
    }
}
