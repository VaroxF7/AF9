package brachy.modularui.drawable.schema;

import net.minecraft.world.level.LevelReader;

/**
 * Lightweight placeholder for MC 26.4 Blaze3D where the vanilla lightmap GpuTextureView
 * is managed by {@link net.minecraft.client.renderer.GameRenderer#lightmap()}.
 */
public class DummyLightTexture implements AutoCloseable {

    public DummyLightTexture() {}

    public void update(LevelReader level) {}

    public void bind() {}

    @Override
    public void close() {}
}
