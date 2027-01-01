package com.ashfall.space.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

import com.ashfall.space.SpaceRegistry;
import com.ashfall.space.entity.RocketEntity;

/** The roar of the engine: follows the rocket for as long as the engine burns. */
public class RocketSound extends AbstractTickableSoundInstance {
    private final RocketEntity rocket;

    public RocketSound(RocketEntity rocket) {
        super(SpaceRegistry.ROCKET_ENGINE_LOOP.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.rocket = rocket;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        this.follow();
    }

    private void follow() {
        this.x = this.rocket.getX();
        this.y = this.rocket.getY();
        this.z = this.rocket.getZ();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        float wanted = this.rocket.isRemoved() || !this.rocket.enginesOn() ? 0 : this.rocket.phase() == RocketEntity.Phase.DESCENT ? 2F : 4F;
        this.volume += (wanted - this.volume) * (wanted == 0 ? 0.25F : 0.08F);
        this.follow();
        if (wanted == 0 && this.volume < 0.02F) {
            this.stop();
        }
    }
}
