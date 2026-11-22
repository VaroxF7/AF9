package me.cortex.voxy.client.core.rendering.bounding;

import me.cortex.voxy.client.core.AbstractRenderPipeline;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlVertexArray;
import me.cortex.voxy.client.core.gl.shader.AutoBindingShader;
import me.cortex.voxy.client.core.gl.shader.Shader;
import me.cortex.voxy.client.core.gl.shader.ShaderLoader;
import me.cortex.voxy.client.core.gl.shader.ShaderType;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.client.core.rendering.util.SharedIndexBuffer;
import me.cortex.voxy.client.core.rendering.util.UploadStream;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3i;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL11.GL_TRIANGLES;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL15.GL_ELEMENT_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL30.glBindVertexArray;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL31.glDrawElementsInstanced;
import static org.lwjgl.opengl.GL42.glDrawElementsInstancedBaseInstance;

//This is a render subsystem, its very simple in what it does
// it renders an AABB around loaded chunks, thats it
public class BoundRenderer {
    private final GlBuffer uniformBuffer = new GlBuffer(128);
    private final Shader rasterShader;
    //Track B Reverse-Z variant (USE_REVERSE_Z: the bias moves the depth up, towards NEAR = 1), compiled on first use
    private Shader rasterShaderReverse;
    public BoundRenderer() {
        this.rasterShader = compile(false);
    }

    private Shader compile(boolean reverseZ) {
        String vert = ShaderLoader.parse("voxy:chunkoutline/outline.vsh");
        return Shader.makeAuto()
                .defineIf("USE_REVERSE_Z", reverseZ)
                .addSource(ShaderType.VERTEX, vert)
                .add(ShaderType.FRAGMENT, "voxy:chunkoutline/outline.fsh")
                .compile()
                .ubo(0, this.uniformBuffer);
    }

    private Shader shader(boolean reverseZ) {
        if (!reverseZ) return this.rasterShader;
        if (this.rasterShaderReverse == null) {
            this.rasterShaderReverse = this.compile(true);
        }
        return this.rasterShaderReverse;
    }

    //Bind and render, changing as little gl state as possible so that the caller may configure how it wants to render
    public void render(Viewport<?> viewport, IBoundStore store) {
        store.preRender(viewport);
        int count = store.getCount();
        if (count == 0) {
            viewport.depthBoundingBuffer.clear(me.cortex.voxy.client.core.rendering.ReverseZ.near(viewport.reverseZ));
            return;
        }
        ((AutoBindingShader)this.shader(viewport.reverseZ)).ssbo(1, store.getBuffer());
        final float renderDistance = Minecraft.getInstance().options.getEffectiveRenderDistance()*16;//In blocks
        this.renderInner(viewport, renderDistance, count);
        store.postRender(viewport);
    }

    private void renderInner(Viewport<?> viewport, float renderDistanceBlocks, int chunkCount) {
        //The bound holds the farthest back face of the loaded vanilla sections; cleared to NEAR (nothing is discarded where no section is)
        boolean reverseZ = viewport.reverseZ;
        viewport.depthBoundingBuffer.clear(me.cortex.voxy.client.core.rendering.ReverseZ.near(reverseZ));
        if (chunkCount == 0) {
            return;
        }

        long ptr = UploadStream.INSTANCE.upload(this.uniformBuffer, 0, 128);
        long matPtr = ptr; ptr += 4*4*4;

        {//This is recomputed to be in chunk section space not worldsection

            //Camera block pos
            int bx = (int)Math.floor(viewport.cameraX);
            int by = (int)Math.floor(viewport.cameraY);
            int bz = (int)Math.floor(viewport.cameraZ);
            new Vector3i(bx, by, bz).getToAddress(ptr); ptr += 4*4;

            var negInnerBlock = new Vector3f(
                    (float) (viewport.cameraX - bx),
                    (float) (viewport.cameraY - by),
                    (float) (viewport.cameraZ - bz));


            negInnerBlock.getToAddress(ptr); ptr += 4*3;
            viewport.MVP.translate(negInnerBlock.negate(), new Matrix4f()).getToAddress(matPtr);
            MemoryUtil.memPutFloat(ptr, renderDistanceBlocks); ptr += 4;
        }
        UploadStream.INSTANCE.commit();


        {
            //need to reverse the winding order since we want the back faces of the AABB, not the front

            glFrontFace(GL_CW);//Reverse winding order

            //"reverse depth buffer" it goes from 0->1 where 1 is far away
            glEnable(GL_CULL_FACE);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(reverseZ ? GL_LESS : GL_GREATER);//Track B Reverse-Z: farther is smaller
        }

        glBindVertexArray(GlVertexArray.STATIC_VAO);
        viewport.depthBoundingBuffer.bind();
        this.shader(reverseZ).bind();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, SharedIndexBuffer.INSTANCE_BB_BYTE.id());

        //Batch the draws into groups of size 32
        int count = chunkCount;
        if (count >= 32) {
            glDrawElementsInstanced(GL_TRIANGLES, 6 * 2 * 3 * 32, GL_UNSIGNED_BYTE, 0, count/32);
        }
        if (count%32 != 0) {
            glDrawElementsInstancedBaseInstance(GL_TRIANGLES, 6 * 2 * 3 * (count%32), GL_UNSIGNED_BYTE, 0, 1, (count/32)*32);
        }

        {
            glFrontFace(GL_CCW);//Restore winding order

            glDepthFunc(GL_LEQUAL);

            //TODO: check this is correct
            glEnable(GL_CULL_FACE);
            glEnable(GL_DEPTH_TEST);
        }
    }

    public void free() {
        this.rasterShader.free();
        if (this.rasterShaderReverse != null) this.rasterShaderReverse.free();
        this.uniformBuffer.free();
    }
}
