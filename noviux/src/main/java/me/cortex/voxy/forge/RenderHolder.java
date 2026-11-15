package me.cortex.voxy.forge;

import me.cortex.voxy.client.VoxyClientInstance;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** Forge port of the (Fabric) LevelRenderer mixin that held the render system. */
public final class RenderHolder implements IVoxyRenderSystemHolder {
    public static final RenderHolder INSTANCE = new RenderHolder();

    private @Nullable WorldIdentifier identifier;
    private @Nullable VoxyRenderSystem renderer;
    private boolean createFailed;

    private RenderHolder() {}

    @Override
    public VoxyRenderSystem voxy$getRenderSystem() {
        return this.renderer;
    }

    @Override
    public void voxy$shutdownRenderer() {
        if (this.renderer != null) {
            this.renderer.shutdown();
            this.renderer = null;
        }
    }

    @Override
    public void voxy$setWorld(Level level) {
        WorldIdentifier identifier = level == null ? null : WorldIdentifier.of(level);
        if (Objects.equals(this.identifier, identifier)) return;
        this.voxy$shutdownRenderer();
        this.identifier = identifier;
        this.createFailed = false;
    }

    public boolean hasFailed() {
        return this.createFailed;
    }

    @Override
    public void voxy$createRenderer() {
        if (this.renderer != null) throw new IllegalStateException("Cannot have multiple renderers");
        if (!VoxyConfig.CONFIG.enabled) {
            Logger.info("Not creating renderer due to disabled");
            return;
        }
        if (!VoxyConfig.CONFIG.isRenderingEnabled()) {
            Logger.info("Not creating renderer due to disabled rendering");
            return;
        }
        if (this.identifier == null) {
            Logger.info("Not creating renderer due to null identifier");
            return;
        }
        var instance = (VoxyClientInstance) VoxyCommon.getInstance();
        if (instance == null) {
            Logger.info("Not creating renderer due to null instance");
            return;
        }
        WorldEngine world = this.identifier.getOrCreateEngine(true);
        if (world == null) {
            Logger.warn("Not creating renderer due to null engine");
            return;
        }
        var inst = world.instanceIn;
        if (inst == null) throw new IllegalStateException();
        try {
            this.renderer = new VoxyRenderSystem(world, inst.getServiceManager());
        } catch (RuntimeException e) {
            this.createFailed = true;
            Logger.error("Failed to create Voxy render system", e);
        }
        inst.updateDedicatedThreads();
    }
}
