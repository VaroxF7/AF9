package me.cortex.voxy.client.core.model;

import me.cortex.voxy.client.core.RenderResourceReuse;
import me.cortex.voxy.client.core.gl.GlBuffer;
import me.cortex.voxy.client.core.gl.GlTexture;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.util.GlobalCleaner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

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
import static org.lwjgl.opengl.GL43.glCopyImageSubData;
import static org.lwjgl.opengl.GL45.glBindTextureUnit;

public class ModelStore {
    public static final int MODEL_SIZE = 64;
    /**
     * The texture atlas holds 256 models per row (6 faces each) and grows by doubling its rows. All 65,536 possible models need 256 rows = 512 MB of video
     * memory; the whole AF9 pack uses about 3,400 (14 rows), so it starts with 32 rows = 64 MB. The shaders take the number of rows from the texture's size.
     */
    public static final int ATLAS_COLUMNS = 256;
    public static final int INITIAL_ATLAS_ROWS = 32;
    private Cleaner.Cleanable ref;
    final GlBuffer modelBuffer;
    final GlBuffer modelColourBuffer;
    private final GlTexture[] atlas = new GlTexture[1];//an array: the cleaner gives back the texture that is in use at the end, not the first one
    public final int blockSampler = glGenSamplers();

    public ModelStore() {
        this.modelBuffer = new GlBuffer(MODEL_SIZE * (1<<16)).name("ModelData");
        this.modelColourBuffer = new GlBuffer(4 * (1<<16)).name("ModelColour");
        var atlas = this.atlas;
        atlas[0] = RenderResourceReuse.getOrCreateModelStoreTextureAtlas();
        this.ref = GlobalCleaner.CLEANER.register(this, ()->RenderResourceReuse.giveBackModelStoreTextureAtlas(atlas[0]));

        //Limit the mips of the texture to match that of the terrain atlas
        int mipLvl = Minecraft.getInstance().options.mipmapLevels().get();

        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MIN_LOD, 0);
        glSamplerParameteri(this.blockSampler, GL_TEXTURE_MAX_LOD, mipLvl);//Integer.numberOfTrailingZeros(ModelFactory.MODEL_TEXTURE_SIZE)
    }


    /** The atlas with room for this model: when its row does not exist yet, the atlas is replaced by a taller copy (render thread, before the upload). */
    GlTexture atlasFor(int modelId) {
        var current = this.atlas[0];
        int rows = current.getHeight() / RenderResourceReuse.ATLAS_ROW_HEIGHT;
        int needed = rowsFor(modelId, rows);
        if (needed != rows) {
            var grown = RenderResourceReuse.createModelStoreTextureAtlas(needed);
            for (int lvl = 0; lvl < current.getLevels(); lvl++) {
                glCopyImageSubData(current.id, GL_TEXTURE_2D, lvl, 0, 0, 0, grown.id, GL_TEXTURE_2D, lvl, 0, 0, 0,
                        current.getWidth() >> lvl, current.getHeight() >> lvl, 1);
            }
            this.atlas[0] = grown;
            current.free();
            Logger.info("noviux: model texture atlas grown from " + rows + " to " + needed + " rows (model " + modelId + ")");
        }
        return this.atlas[0];
    }

    /** The rows an atlas of {@code rows} rows needs to hold this model: the same, or doubled until it fits. */
    static int rowsFor(int modelId, int rows) {
        while (rows * ATLAS_COLUMNS <= modelId) rows *= 2;
        return rows;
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
        glBindTextureUnit(textureBindingIndex, this.atlas[0].id);
        glBindSampler(textureBindingIndex, this.blockSampler);
    }
}
