package com.ashfall.quests.engine;

import com.ashfall.quests.model.QuestTask;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

import java.util.Objects;

/**
 * Extensible NeoForge event fired for {@code custom} quest tasks (e.g., {@code custom_key="crop"}).
 *
 * <p>External mods or scripts can listen to this event and call {@link #addProgress(long)} or
 * {@link #complete()} to advance or finish custom tasks without hardcoding logic inside
 * {@code ashfall_quests}.
 */
public final class CustomQuestTaskEvent extends Event {

    private final ServerPlayer player;
    private final QuestTask.CustomTask task;
    private final long currentProgress;
    private long deltaProgress;

    public CustomQuestTaskEvent(ServerPlayer player, QuestTask.CustomTask task, long currentProgress) {
        this.player = Objects.requireNonNull(player, "player");
        this.task = Objects.requireNonNull(task, "task");
        this.currentProgress = currentProgress;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public QuestTask.CustomTask getTask() {
        return task;
    }

    public String getCustomKey() {
        return task.customKey();
    }

    public long getCurrentProgress() {
        return currentProgress;
    }

    public long getDeltaProgress() {
        return deltaProgress;
    }

    public void addProgress(long amount) {
        if (amount > 0L) {
            this.deltaProgress += amount;
        }
    }

    public void complete() {
        long remaining = Math.max(0L, task.maxProgress() - currentProgress);
        if (remaining > deltaProgress) {
            this.deltaProgress = remaining;
        }
    }
}
