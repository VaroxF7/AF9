package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Ad Astra's rocket sounds and flame particles, looked up by id (so this mod does not need Ad Astra's registry classes on
 * its compile classpath); a missing one falls back to a vanilla sound or particle.
 */
public final class AdAstraSounds {

    private AdAstraSounds() {}

    @SuppressWarnings("removal")
    private static ResourceLocation id(String path) {
        return new ResourceLocation("ad_astra", path);
    }

    public static SoundEvent launch() {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(id("rocket_launch"));
        return sound != null ? sound : SoundEvents.FIRECHARGE_USE;
    }

    public static SoundEvent roar() {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(id("rocket"));
        return sound != null ? sound : SoundEvents.FIRECHARGE_USE;
    }

    public static ParticleOptions flame() {
        return particle("large_flame", ParticleTypes.FLAME);
    }

    public static ParticleOptions smoke() {
        return particle("large_smoke", ParticleTypes.LARGE_SMOKE);
    }

    private static ParticleOptions particle(String path, SimpleParticleType fallback) {
        return ForgeRegistries.PARTICLE_TYPES.getValue(id(path)) instanceof SimpleParticleType simple ? simple : fallback;
    }
}
