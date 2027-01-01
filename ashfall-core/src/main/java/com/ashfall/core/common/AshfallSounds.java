package com.ashfall.core.common;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.sound.ExistingSoundEntry;
import com.gregtechceu.gtceu.api.sound.SoundEntry;

import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Ashfall's sound events. The sounds are vanilla files pitched down, defined in assets/ashfall/sounds.json:
 * <ul>
 * <li>{@link #ORBITAL_STATION}: the Orbital Lithography Station's working sound (GT loops it while a print runs;
 * set on its recipe types in ashfall-core/src/main/java/com/ashfall/core/startup/machines/Photolithography.java): a very quiet low drone (assets/ashfall/sounds/orbital_ambient.ogg);</li>
 * <li>{@link #ORBITAL_PULSE}: a low throb (warden heartbeat) each time its light ring flashes;</li>
 * <li>{@link #ORBITAL_IGNITE}: the end portal opening, an octave down, when the ring lights up.</li>
 * <li>{@link #PARTICLE_ACCELERATOR}: the Particle Accelerator's working sound (all three modes,
 * ashfall-core/src/main/java/com/ashfall/core/startup/machines/ParticleAccelerator.java): the beacon hum pitched up, the magnets' electric whine;</li>
 * <li>{@link #ACCELERATOR_IGNITE}: a respawn anchor charging, pitched down, when its ring lights up;</li>
 * <li>{@link #ACCELERATOR_PASS}: a soft whoosh (a trident's riptide, pitched up) on every white flash of the ring, a
 * bunch of particles going round.</li>
 * </ul>
 */
@SuppressWarnings("removal") // Identifier.fromNamespaceAndPath(ns, path) is the only constructor on 1.20.1
public final class AshfallSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(
            BuiltInRegistries.SOUND_EVENT, AshfallCore.MOD_ID);

    public static final SoundEvent ORBITAL_STATION_EVENT = event("orbital_station");
    public static final SoundEvent ORBITAL_PULSE = event("orbital_station_pulse");
    public static final SoundEvent ORBITAL_IGNITE = event("orbital_station_ignite");
    public static final SoundEvent PARTICLE_ACCELERATOR_EVENT = event("particle_accelerator");
    public static final SoundEvent ACCELERATOR_IGNITE = event("particle_accelerator_ignite");
    public static final SoundEvent ACCELERATOR_PASS = event("particle_accelerator_pass");

    /** GT's wrappers of the working sounds, for {@code GTRecipeType.setSound}. */
    public static final SoundEntry ORBITAL_STATION = new ExistingSoundEntry(ORBITAL_STATION_EVENT, SoundSource.BLOCKS);
    public static final SoundEntry PARTICLE_ACCELERATOR = new ExistingSoundEntry(PARTICLE_ACCELERATOR_EVENT,
            SoundSource.BLOCKS);

    private AshfallSounds() {}

    private static SoundEvent event(String name) {
        SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, name));
        SOUND_EVENTS.register(name, () -> event);
        return event;
    }

    public static void register(IEventBus modBus) {
        SOUND_EVENTS.register(modBus);
    }
}
