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
    /** The landing burn: it stops when the rocket stops descending. */
    private final boolean landing;

    private CargoRocketSound(CargoRocket rocket, boolean landing) {
        super(AdAstraSounds.roar(), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.rocket = rocket;
        this.looping = true;
        this.landing = landing;
    }

    public static void play(CargoRocket rocket) {
        Minecraft.getInstance().getSoundManager().play(new CargoRocketSound(rocket, false));
    }

    /** The roar of the landing burn, while the rocket comes down. */
    public static void playLanding(CargoRocket rocket) {
        Minecraft.getInstance().getSoundManager().play(new CargoRocketSound(rocket, true));
    }

    @Override
    public float getVolume() {
        return 10;
    }

    @Override
    public void tick() {
        if (!rocket.isRemoved() && !(landing && !rocket.isDescending())) {
            x = rocket.getX();
            y = rocket.getY();
            z = rocket.getZ();
        } else {
            stop();
        }
    }
}
