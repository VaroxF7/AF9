package me.cortex.voxy.client;

import me.cortex.voxy.client.taskbar.Taskbar;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.commonImpl.ImportManager;
import me.cortex.voxy.commonImpl.importers.IDataImporter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Import progress for the client: action bar text (the 1.20.1 boss bar overlay map is not accessible), Windows taskbar progress, and a chat message when done.
 * The importers run on their own threads, all UI work is queued to the game thread.
 */
public class ClientImportManager extends ImportManager {
    /** latest progress for the status command: completed / outOf */
    public static volatile int lastCompleted, lastOutOf;

    protected class ClientImportTask extends ImportTask {
        protected ClientImportTask(IDataImporter importer) {
            super(importer);
            lastCompleted = 0;
            lastOutOf = 0;
            Taskbar.run(t -> { t.setProgress(0, 10000); t.setIsProgression(); });
        }

        @Override
        protected boolean onUpdate(int completed, int outOf) {
            lastCompleted = completed;
            lastOutOf = outOf;
            if (!super.onUpdate(completed, outOf)) {
                return false;
            }
            long done = completed, total = Math.max(1, outOf);
            Taskbar.run(t -> t.setProgress(done, Math.max(total, done)));
            Minecraft.getInstance().execute(() -> {
                var gui = Minecraft.getInstance().gui;
                if (gui != null) gui.setOverlayMessage(Component.literal("Noviux import: " + completed + "/" + outOf + " chunks"), false);
            });
            return true;
        }

        @Override
        protected void onCompleted(int total) {
            super.onCompleted(total);
            Taskbar.run(Taskbar.ITaskbar::setIsNone);
            Minecraft.getInstance().execute(() -> {
                long delta = Math.max(System.currentTimeMillis() - this.startTime, 1);
                String msg = "Noviux world import finished in " + (delta / 1000) + " seconds, " + total + " chunks (" + (int) (total / (delta / 1000f)) + " chunks per second)";
                var mc = Minecraft.getInstance();
                if (mc.gui != null) {
                    mc.gui.setOverlayMessage(Component.literal("Noviux import finished"), false);
                    mc.gui.getChat().addMessage(Component.literal(msg));
                }
                Logger.info(msg);
                var renderer = mc.levelRenderer;
                if (renderer != null) renderer.allChanged();
            });
        }

        @Override
        protected void shutdown() {
            super.shutdown();
            Taskbar.run(Taskbar.ITaskbar::setIsNone);
        }
    }

    @Override
    protected synchronized ImportTask createImportTask(IDataImporter importer) {
        return new ClientImportTask(importer);
    }
}
