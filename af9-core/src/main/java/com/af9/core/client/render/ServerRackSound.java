package com.af9.core.client.render;

import com.af9.core.common.AF9Sounds;
import com.af9.core.datacenter.ServerRackMachine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.HashMap;
import java.util.Map;

/**
 * The quiet background hum of a server rack while one of its modules runs: a soft airflow with faint drive ticks
 * (assets/af9/sounds/rack_hum.ogg, played at about a fifth of full volume and heard from about 10 blocks). It fades in and
 * out, and a tall rack hums once, not twice. Started by the renderer, ended by itself when the rack stops or is gone.
 */
public final class ServerRackSound extends AbstractTickableSoundInstance {

    private static final Map<BlockPos, ServerRackSound> ACTIVE = new HashMap<>();
    private static final float FADE = 0.04F;

    private final ServerRackMachine rack;
    private final BlockPos pos;
    private boolean ending;

    private ServerRackSound(ServerRackMachine rack) {
        super(AF9Sounds.SERVER_RACK, SoundSource.BLOCKS, RandomSource.create());
        this.rack = rack;
        this.pos = rack.getPos().immutable();
        this.looping = true;
        this.delay = 0;
        this.volume = 0.001F;
        // each rack starts its loop at its own pitch, a hair apart, so a row of racks does not beat as one
        this.pitch = 0.94F + (Mth.abs(pos.hashCode()) % 13) / 100F;
        this.x = pos.getX() + 0.5;
        this.y = pos.getY() + 0.5;
        this.z = pos.getZ() + 0.5;
    }

    /** Whether any module of this rack runs (the lower half speaks for a tall rack). */
    private static boolean humming(ServerRackMachine rack) {
        if (rack.isInValid() || rack.getLevel() == null) return false;
        for (ServerRackMachine half : rack.halves()) {
            for (int i = 0; i < half.slots; i++) if (half.moduleAt(i) != null && half.isRunning(i)) return true;
        }
        return false;
    }

    /** Called by the renderer: starts the hum of a running rack that has none yet. */
    public static void ensure(ServerRackMachine rack) {
        if (!humming(rack)) return;
        // one hum for a tall rack: the lower half's
        if (rack.stack() == ServerRackMachine.Stack.UPPER && rack.partner() != null) return;
        BlockPos key = rack.getPos();
        ServerRackSound existing = ACTIVE.get(key);
        if (existing != null && !existing.isStopped()) return;
        ServerRackSound sound = new ServerRackSound(rack);
        ACTIVE.put(key.immutable(), sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    @Override
    public void tick() {
        boolean on = !ending && humming(rack) && (Minecraft.getInstance().level == rack.getLevel());
        if (!on) ending = true;
        volume = Mth.clamp(volume + (on ? FADE : -FADE), 0F, 1F);
        if (ending && volume <= 0.002F) {
            stop();
            ACTIVE.remove(pos, this);
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
