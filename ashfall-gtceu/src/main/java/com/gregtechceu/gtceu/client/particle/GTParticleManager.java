package com.gregtechceu.gtceu.client.particle;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.client.renderer.buffer.SubmitBufferSource;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import com.mojang.blaze3d.vertex.PoseStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Queue;

/**
 * Singleton class responsible for managing, updating and rendering {@link GTParticle} instances.
 */
public final class GTParticleManager {

    public static final GTParticleManager INSTANCE = new GTParticleManager();

    private static final int MAX_PARTICLES = 6000;

    private final Queue<GTParticle> particles = new ArrayDeque<>();
    private final List<GTParticle> newParticleQueue = new ArrayList<>();

    private GTParticleManager() {}

    public void addEffect(GTParticle particles) {
        newParticleQueue.add(particles);
    }

    public void updateEffects() {
        Iterator<GTParticle> iterator = particles.iterator();
        while (iterator.hasNext()) {
            GTParticle particle = iterator.next();
            if (particle.isAlive()) {
                try {
                    particle.onUpdate();
                } catch (RuntimeException exception) {
                    GTCEu.LOGGER.error("Particle update error: {}", particle, exception);
                    particle.setExpired();
                }
                if (particle.isAlive()) continue;
            }
            iterator.remove();
        }

        for (GTParticle particle : newParticleQueue) {
            if (particles.size() >= MAX_PARTICLES) {
                particles.remove().setExpired();
            }
            particles.add(particle);
        }
        newParticleQueue.clear();
    }

    public void clearAllEffects(boolean cleanNewQueue) {
        if (cleanNewQueue) {
            newParticleQueue.forEach(GTParticle::setExpired);
            newParticleQueue.clear();
        }
        particles.forEach(GTParticle::setExpired);
        particles.clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void renderParticles(SubmitCustomGeometryEvent event) {
        if (particles.isEmpty()) return;

        var camera = event.getLevelRenderState().cameraRenderState;
        Vec3 cameraPos = camera.pos;
        float partialTicks = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EffectRenderContext context = new EffectRenderContext(cameraPos, camera.cullFrustum, partialTicks);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        try (SubmitBufferSource buffers = new SubmitBufferSource(event.getSubmitNodeCollector())) {
            for (GTParticle particle : particles) {
                try {
                    if (particle.shouldRender(context)) {
                        particle.renderParticle(poseStack, buffers, context);
                    }
                } catch (RuntimeException exception) {
                    GTCEu.LOGGER.error("Particle render error: {}", particle, exception);
                    particle.setExpired();
                }
            }
        }
        poseStack.popPose();
    }

    @SubscribeEvent
    public void clientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        if (Minecraft.getInstance().level != null) {
            updateEffects();
        }
    }

    @SubscribeEvent
    public void onClientLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ClientLevel newLevel)) {
            return;
        }
        ClientLevel oldLevel = Minecraft.getInstance().level;
        if (oldLevel != newLevel) {
            this.clearAllEffects(oldLevel != null);
        }
    }

    @SubscribeEvent
    public void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (event.getPlayer() != null) {
            this.clearAllEffects(true);
        }
    }
}
