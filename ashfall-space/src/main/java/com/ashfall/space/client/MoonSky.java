package com.ashfall.space.client;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.commands.RenderPass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.CustomSkyboxRenderer;

import com.ashfall.space.AshfallSpace;

/**
 * The sky over a world without air: black, more and sharper stars than at home, a small hard sun, and the home planet, which always hangs in the same
 * place (the Moon shows it the same face). Angles and star light come from the dimension's environment attributes.
 */
public final class MoonSky implements CustomSkyboxRenderer {
    private static final Identifier SUN = AshfallSpace.id("textures/environment/sun.png");
    private static final Identifier EARTH = AshfallSpace.id("textures/environment/earth.png");
    private static final int STARS = 3200;
    private static final float SUN_SIZE = 14F;
    private static final float EARTH_SIZE = 17F;
    /** Tilt of the home planet from straight up, in radians. */
    private static final float EARTH_TILT = 0.72F;

    private SkyBuffers buffers;

    /** Makes the meshes and loads the pictures. Nothing may be uploaded while the sky is drawn, so this runs before the frame. */
    void prepare() {
        if (this.buffers == null) {
            this.buffers = SkyBuffers.build(STARS);
            RenderSystem.getSequentialBuffer(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS).getBuffer(STARS * 6);
            Minecraft.getInstance().getTextureManager().getTexture(SUN);
            Minecraft.getInstance().getTextureManager().getTexture(EARTH);
        }
    }

    @Override
    public boolean renderSky(RenderPass pass, LevelRenderState level, SkyRenderState sky, Matrix4fc modelView) {
        if (this.buffers == null) {
            return true;
        }
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.rotateY(-(float) Math.PI / 2).rotateX(sky.starAngle);
        float light = sky.starBrightness;
        this.draw(pass, SkyRenderer.SkyElement.STARS, null, this.buffers.stars(), STARS * 6, new Matrix4f(stack), new Vector4f(light, light, light, light));
        stack.popMatrix();

        stack.pushMatrix();
        stack.rotateY(-(float) Math.PI / 2).rotateX(sky.sunAngle).translate(0, 100, 0).scale(SUN_SIZE, 1, SUN_SIZE);
        this.draw(pass, SkyRenderer.SkyElement.CELESTIAL, SUN, this.buffers.quad(), 6, new Matrix4f(stack), new Vector4f(1));
        stack.popMatrix();

        stack.pushMatrix();
        stack.rotateY(0.6F).rotateX(EARTH_TILT).translate(0, 99, 0).scale(EARTH_SIZE, 1, EARTH_SIZE);
        this.draw(pass, SkyRenderer.SkyElement.END_SKY, EARTH, this.buffers.colorQuad(), 6, new Matrix4f(stack), new Vector4f(1));
        stack.popMatrix();
        return true;
    }

    private void draw(RenderPass pass, SkyRenderer.SkyElement element, Identifier texture, com.mojang.renderpearl.api.buffers.GpuBuffer vertices, int indices, Matrix4f matrix, Vector4f color) {
        var sequence = RenderSystem.getSequentialBuffer(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS);
        var index = sequence.getBuffer(indices);
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(matrix, color);
        pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.sky(new RenderPipelines.SkyParameters(element)), pass.activeSubpass()));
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

    private record SkyBuffers(com.mojang.renderpearl.api.buffers.GpuBuffer stars, com.mojang.renderpearl.api.buffers.GpuBuffer quad, com.mojang.renderpearl.api.buffers.GpuBuffer colorQuad) {
        static SkyBuffers build(int count) {
            var quads = com.mojang.renderpearl.api.pipeline.PrimitiveTopology.QUADS;
            return new SkyBuffers(upload("Moon stars", DefaultVertexFormat.POSITION, quads, builder -> stars(builder, count)),
                    upload("Moon sky quad", DefaultVertexFormat.POSITION_TEX, quads, builder -> corners((x, z, u, v) -> builder.addVertex(x, 0, z).setUv(u, v))),
                    upload("Moon sky planet", DefaultVertexFormat.POSITION_TEX_COLOR, quads, builder -> corners((x, z, u, v) -> builder.addVertex(x, 0, z).setUv(u, v).setColor(-1))));
        }

        private static com.mojang.renderpearl.api.buffers.GpuBuffer upload(String name, com.mojang.blaze3d.vertex.VertexFormat format, com.mojang.renderpearl.api.pipeline.PrimitiveTopology topology,
                java.util.function.Consumer<BufferBuilder> fill) {
            try (ByteBufferBuilder bytes = new ByteBufferBuilder(4096)) {
                BufferBuilder builder = new BufferBuilder(bytes, topology, format);
                fill.accept(builder);
                try (var mesh = builder.buildOrThrow()) {
                    return RenderSystem.getDevice().createBuffer(() -> name, 32, mesh.vertexBuffer());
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

        /** Square stars on a sphere: most of them faint and small, a band of them thicker, like the Milky Way. */
        private static void stars(BufferBuilder builder, int count) {
            RandomSource random = RandomSource.create(20270101L);
            for (int i = 0; i < count; i++) {
                Vector3f at;
                do {
                    at = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1);
                } while (at.lengthSquared() < 0.01F || at.lengthSquared() > 1);
                if (i % 2 == 0) {
                    at.y = at.y * 0.22F + at.x * 0.45F;
                }
                at.normalize(100);
                float size = 0.07F + 0.17F * (float) Math.pow(random.nextFloat(), 4);
                Matrix4f turn = new Matrix4f().translation(at).rotateTowards(new Vector3f(at).negate(), new Vector3f(0, 1, 0.01F)).rotateZ(random.nextFloat() * 6.28F);
                builder.addVertex(turn.transformPosition(new Vector3f(size, -size, 0)));
                builder.addVertex(turn.transformPosition(new Vector3f(size, size, 0)));
                builder.addVertex(turn.transformPosition(new Vector3f(-size, size, 0)));
                builder.addVertex(turn.transformPosition(new Vector3f(-size, -size, 0)));
            }
        }
    }
}
