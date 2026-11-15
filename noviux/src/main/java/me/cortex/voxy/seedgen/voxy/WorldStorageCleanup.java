package me.cortex.voxy.seedgen.voxy;

import java.io.IOException;
import java.util.concurrent.locks.StampedLock;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.seedgen.mixin.VoxyWorldsAccessor;
import net.minecraft.client.Minecraft;

public final class WorldStorageCleanup {
   private static final long WAIT_NANOS = 5000000000L;

   private WorldStorageCleanup() {
   }

   public static void beforeDelete() throws IOException {
      if (Minecraft.getInstance().level == null) {
         WorldClosing.leavingForDelete();
         WorldClosing.closed();
         SeedFill.stopForWorldClosing();
         long deadline = System.nanoTime() + 5000000000L;

         while(SeedFill.stillWorking() || anyWorldOpen()) {
            if (System.nanoTime() >= deadline) {
               throw new IOException("Voxy is still saving this world. Wait a moment and try deleting it again; nothing has been force-closed, so the world is intact.");
            }

            try {
               Thread.sleep(20L);
            } catch (InterruptedException var3) {
               Thread.currentThread().interrupt();
               throw new IOException("Interrupted while waiting for Voxy to let go of this world", var3);
            }
         }

      }
   }

   private static boolean anyWorldOpen() {
      VoxyInstance instance = VoxyCommon.getInstance();
      if (instance != null && instance.isRunning()) {
         try {
            instance.cleanIdle();
            VoxyWorldsAccessor worlds = (VoxyWorldsAccessor)instance;
            StampedLock lock = worlds.voxyseedgen$worldLock();
            long stamp = lock.readLock();

            boolean var5;
            try {
               var5 = !worlds.voxyseedgen$worlds().isEmpty();
            } finally {
               lock.unlockRead(stamp);
            }

            return var5;
         } catch (LinkageError | RuntimeException var10) {
            return false;
         }
      } else {
         return false;
      }
   }
}
