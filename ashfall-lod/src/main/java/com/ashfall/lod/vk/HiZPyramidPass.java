package com.ashfall.lod.vk;

import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;

/**
 * MinMax Reverse-Z Hi-Z occlusion pyramid generator using {@code hiz_downsample.comp}
 * (and {@code VK_EXT_sampler_filter_minmax} when advertised by the physical device).
 */
public final class HiZPyramidPass {

    private byte[] downsampleSpirv;
    private int width;
    private int height;
    private int mipLevels;
    private boolean samplerFilterMinmaxEnabled;

    public void initialize(VulkanCapabilities caps, ShaderCompiler compiler) throws IOException {
        this.samplerFilterMinmaxEnabled = caps.samplerFilterMinmaxExt();
        this.downsampleSpirv = compiler.compileResource("hiz_downsample.comp", Shaderc.shaderc_compute_shader);
    }

    public void resize(int width, int height) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        int maxDim = Math.max(this.width, this.height);
        this.mipLevels = 1 + (31 - Integer.numberOfLeadingZeros(maxDim));
    }

    public int mipLevels() { return mipLevels; }
    public int width() { return width; }
    public int height() { return height; }
    public boolean isSamplerFilterMinmaxEnabled() { return samplerFilterMinmaxEnabled; }
    public byte[] downsampleSpirv() { return downsampleSpirv; }
}
