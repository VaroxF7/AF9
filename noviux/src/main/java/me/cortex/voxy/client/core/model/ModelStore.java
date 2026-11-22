package me.cortex.voxy.client.core.model;

import me.cortex.voxy.client.core.RenderResourceReuse;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.GlobalCleaner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL43C;

import java.lang.ref.Cleaner;

import static org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL11C.GL_NEAREST;
import static org.lwjgl.opengl.GL11C.GL_NEAREST_MIPMAP_LINEAR;
import static org.lwjgl.opengl.GL12C.GL_TEXTURE_MAX_LOD;
import static org.lwjgl.opengl.GL12C.GL_TEXTURE_MIN_LOD;
import static org.lwjgl.opengl.GL30.glBindBufferBase;
import static org.lwjgl.opengl.GL33.*;
import static org.lwjgl.opengl.GL33C.glSamplerParameteri;
import static org.lwjgl.opengl.GL43.GL_SHADER_STORAGE_BUFFER;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;

public class ModelStore {
    public static final int MODEL_SIZE = 32;
    public static final int ATLAS_COLS = 256;
    public static final int INITIAL_ATLAS_ROWS = 64;
    public static final int MAX_ATLAS_ROWS = 256;

    private final Cleaner.Cleanable ref;
    final GlBuffer modelBuffer;
    final GlBuffer modelColourBuffer;
    GlTexture textures;
    private int atlasRows;
    private final GlTexture[] atlasHolder = new GlTexture[1];
    public final int blockSampler = glGenSamplers();

    public ModelStore() {
        this.modelBuffer = new GlBuffer(MODEL_SIZE * (1<<16)).name("ModelData");
        this.modelColourBuffer = new GlBuffer(4 * (1<<16)).name("ModelColour");
        var tex = this.textures = RenderResourceReuse.getOrCreateModelStoreTextureAtlas();
        this.atlasHolder[0] = tex;
        this.atlasRows = tex.getHeight() / (ModelFactory.MODEL_TEXTURE_SIZE * 2);
        var holder = this.atlasHolder;
        this.ref = GlobalCleaner.CLEANER.register(this, () -> {
            if (holder[0] != null) RenderResourceReuse.giveBackModelStoreTextureAtlas(holder[0]);
        });

        //Limit the mips of the texture to match that of the terrain atlas
        int mipLvl = Minecraft.getInstance().options.mipmapLevels().get();

        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MIN_LOD, 0);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MAX_LOD, mipLvl);//Integer.numberOfTrailingZeros(ModelFactory.MODEL_TEXTURE_SIZE)
    }

    public void ensureAtlasCapacityForModel(int modelId) {
        int requiredRow = (modelId >> 8) & 0xFF;
        if (requiredRow < this.atlasRows) return;
        int newRows = this.atlasRows;
        while (newRows <= requiredRow && newRows < MAX_ATLAS_ROWS) {
            newRows <<= 1;
        }
        int levels = ModelFactory.LAYERS + 1;
        GlTexture oldTex = this.textures;
        GlTexture newTex = new GlTexture()
                .store(GL_RGBA8, levels, ModelFactory.MODEL_TEXTURE_SIZE * 3 * ATLAS_COLS, ModelFactory.MODEL_TEXTURE_SIZE * 2 * newRows)
                .zero()
                .name("ModelTextures");
        for (int lvl = 0; lvl < levels; lvl++) {
            GL43C.glCopyImageSubData(
                    oldTex.id, GL_TEXTURE_2D, lvl, 0, 0, 0,
                    newTex.id, GL_TEXTURE_2D, lvl, 0, 0, 0,
                    oldTex.getWidth() >> lvl, oldTex.getHeight() >> lvl, 1
            );
        }
        int oldRows = this.atlasRows;
        oldTex.free();
        this.textures = newTex;
        this.atlasHolder[0] = newTex;
        this.atlasRows = newRows;
        Logger.info("Grew ModelTextures atlas rows " + oldRows + " -> " + newRows + " for modelId " + modelId);
    }


    public int getAtlasRows() {
        return this.atlasRows;
    }

    public GlBuffer getModelBuffer() {
        return this.modelBuffer;
    }

    public void free() {
        this.modelBuffer.free();
        this.modelColourBuffer.free();
        this.ref.clean();
        glDeleteSamplers(this.blockSampler);
    }


    public void bind(int modelBindingIndex, int colourBindingIndex, int textureBindingIndex) {
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, modelBindingIndex, this.modelBuffer.id);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, colourBindingIndex, this.modelColourBuffer.id);
        glBindTextureUnit(textureBindingIndex, this.textures.id);
        glBindSampler(textureBindingIndex, this.blockSampler);
    }
}
