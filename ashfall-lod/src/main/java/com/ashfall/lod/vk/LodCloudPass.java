package com.ashfall.lod.vk;

import org.lwjgl.util.shaderc.Shaderc;

import java.io.IOException;

/**
 * Ray-marched volumetric distant LOD cloud pass ({@code lod_clouds.comp}) with Reverse-Z depth
 * occlusion against distant mountains and atmospheric forward scattering.
 */
public final class LodCloudPass {

    private byte[] cloudSpirv;
    private float cloudBaseY = 192.0f;
    private float cloudTopY = 232.0f;
    private float cloudCoverage = 0.52f;
    private float windSpeed = 2.5f;

    public void initialize(ShaderCompiler compiler) throws IOException {
        this.cloudSpirv = compiler.compileResource("lod_clouds.comp", Shaderc.shaderc_compute_shader);
    }

    public void configure(float baseY, float topY, float coverage, float windSpeed) {
        this.cloudBaseY = baseY;
        this.cloudTopY = Math.max(baseY + 8.0f, topY);
        this.cloudCoverage = Math.clamp(coverage, 0.0f, 1.0f);
        this.windSpeed = windSpeed;
    }

    public float[] packCloudParamsVec4() {
        return new float[] { cloudBaseY, cloudTopY, cloudCoverage, windSpeed };
    }

    public byte[] cloudSpirv() { return cloudSpirv; }
}
