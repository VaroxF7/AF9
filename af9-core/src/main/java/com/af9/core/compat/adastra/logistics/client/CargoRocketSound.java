package com.af9.core.compat.adastra.logistics.client;

import com.af9.core.compat.adastra.logistics.CargoRocket;

import com.af9.core.compat.adastra.logistics.AdAstraSounds;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** The roar of a flying Cargo Rocket: Ad Astra's rocket sound, following the rocket (Ad Astra's own instance wants its Rocket class). */
public class CargoRocketSound extends AbstractTickableSoundInstance {

    private final CargoRocket rocket;

    private CargoRocketSound(CargoRocket rocket) {
        super(AdAstraSounds.roar(), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.rocket = rocket;
        this.looping = true;
    }

    public static void play(CargoRocket rocket) {
        Minecraft.getInstance().getSoundManager().play(new CargoRocketSound(rocket));
    }

    @Override
    public float getVolume() {
        return 10;
    }

    @Override
    public void tick() {
        if (!rocket.isRemoved()) {
            x = rocket.getX();
            y = rocket.getY();
            z = rocket.getZ();
        } else {
            stop();
        }
    }
}
