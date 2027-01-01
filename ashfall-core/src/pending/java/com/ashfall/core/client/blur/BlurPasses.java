package com.ashfall.core.client.blur;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

import java.io.IOException;

/**
 * The blur itself: sideways, up and down, and both once more, each pass from the game's picture into a second one or back. The same passes the Blur mod
 * had in its {@code fade_in_blur.json}; without a depth buffer for the second picture, which nothing read.
 */
final class BlurPasses implements AutoCloseable {

    private final RenderTarget screen;
    private final RenderTarget swap;
    private final PostPass[] passes = new PostPass[4];

    BlurPasses(ResourceManager resources, RenderTarget screen) throws IOException {
        this.screen = screen;
        swap = new TextureTarget(screen.width, screen.height, false, Minecraft.ON_OSX);
        swap.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        try {
            for (int i = 0; i < passes.length; i++) {
                boolean sideways = (i & 1) == 0;
                passes[i] = new PostPass(resources, "ashfall:menu_blur", sideways ? screen : swap, sideways ? swap : screen);
                passes[i].getEffect().safeGetUniform("BlurDir").set(sideways ? 1.0F : 0.0F, sideways ? 0.0F : 1.0F);
            }
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
        updateMatrix();
    }

    private void updateMatrix() {
        Matrix4f ortho = new Matrix4f().setOrtho(0.0F, screen.width, 0.0F, screen.height, 0.1F, 1000.0F);
        for (PostPass pass : passes) pass.setOrthoMatrix(ortho);
    }

    void draw(float partialTick, float radius, float progress) {
        if (swap.width != screen.width || swap.height != screen.height) {
            swap.resize(screen.width, screen.height, Minecraft.ON_OSX);
            updateMatrix();
        }
        for (PostPass pass : passes) {
            pass.getEffect().safeGetUniform("Radius").set(radius);
            pass.getEffect().safeGetUniform("Progress").set(progress);
            pass.process(partialTick);
        }
    }

    @Override
    public void close() {
        swap.destroyBuffers();
        for (PostPass pass : passes) {
            if (pass != null) pass.close();
        }
    }
}
