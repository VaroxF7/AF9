package com.ashfall.core.client;

import net.minecraft.core.registries.BuiltInRegistries;
import com.ashfall.core.AshfallCore;

import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.lang.reflect.Field;

/**
 * Swaps the death screen of a player the orbital station's light ring burnt for {@link VaporizedScreen}. Started by
 * {@link com.ashfall.core.network.RingDeathPacket}, which the server sends right after the kill, so the vanilla death screen
 * is usually open already (swapped at once); if it is not yet, it is swapped as it opens. Ends when the player is
 * alive again.
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID, value = Dist.CLIENT)
public final class RingDeathOverlay {

    /** DeathScreen's private field. */
    private static final String CAUSE_OF_DEATH = "causeOfDeath";

    private static long startedAt = -1;

    private RingDeathOverlay() {}

    /** The ring killed this player (on the main thread). */
    public static void trigger() {
        startedAt = Util.getMillis();
        Minecraft minecraft = Minecraft.getInstance();
        var sounds = minecraft.getSoundManager();
        sounds.play(SimpleSoundInstance.forUI(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.FIRECHARGE_USE), 0.6F, 0.8F));
        sounds.play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 0.5F, 0.35F));
        if (minecraft.gui.screen() instanceof DeathScreen death && !(death instanceof VaporizedScreen)) {
            minecraft.gui.setScreen(vaporized(death));
        }
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (startedAt < 0) return;
        if (event.getNewScreen() instanceof DeathScreen death && !(death instanceof VaporizedScreen)) {
            event.setNewScreen(vaporized(death));
        }
    }

    /** Ends once the player lives again (respawned, or a totem saved them), not before the death screen had a go. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (startedAt < 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof DeathScreen) return;
        boolean alive = minecraft.player != null && minecraft.player.isAlive();
        if ((alive && Util.getMillis() - startedAt > 1000) || Util.getMillis() - startedAt > 10000) startedAt = -1;
    }

    private static VaporizedScreen vaporized(DeathScreen death) {
        Component cause = null;
        try {
            Field field = DeathScreen.class.getDeclaredField(CAUSE_OF_DEATH);
            field.setAccessible(true);
            cause = (Component) field.get(death);
        } catch (ReflectiveOperationException e) {
            AshfallCore.LOGGER.warn("Vaporized screen: cannot read the death message", e);
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean hardcore = minecraft.level != null && minecraft.level.getLevelData().isHardcore();
        return new VaporizedScreen(cause, hardcore, minecraft.player);
    }
}
