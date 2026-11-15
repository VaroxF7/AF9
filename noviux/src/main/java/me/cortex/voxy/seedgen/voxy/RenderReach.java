package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.mixin.VoxyGeometryAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

public final class RenderReach {
   private static final int TOP_NODES = 200000;
   private static final int SECTIONS = 1048576;
   private static final int NODES = 2097152;
   private static final int BYTES_PER_SECTION = 16384;
   private static final long GEOMETRY_FALLBACK = 4294966272L;
   private static final double SAFETY = 0.75D;
   private static final int SECTION_BLOCKS = 512;
   private static volatile String report = "";
   private static volatile boolean asked;
   private static volatile float applied = -1.0F;
   private static volatile float toldAbout = -1.0F;
   private static long sizedAgainstBudget = -1L;
   private static int sizedAgainstLayers = -1;
   private static int sizedTo = 1;

   private RenderReach() {
   }

   public static void forget() {
      asked = false;
      applied = -1.0F;
      report = "";
   }

   public static void apply(int wantedChunks) {
      VoxyRenderSystem system = renderSystem();
      if (system != null) {
         int layers = verticalLayers();
         if (layers > 0) {
            float have = VoxyConfig.CONFIG.sectionRenderDistance;
            float want = have;
            if (wantedChunks > 0 && !asked) {
               want = (float)wantedChunks / 32.0F;
            }

            asked = true;
            float allowed = ringFor(want);
            long nodes = (long)layers * (long)cells(ring(allowed));
            double reachBlocks = (double)allowed * 512.0D;
            FarPlane.admitDistance(reachBlocks);
            report = String.format("reach %d ch | %,d of %,d top nodes (%d%%) | %.2f of %.2f GiB | Ny %d | seen to %,.0f ch%s", Math.round(reachBlocks / 16.0D), nodes, 200000, Math.round(100.0D * (double)nodes / 200000.0D), (double)nodes * 16384.0D / (double)1.0737418E9F, (double)geometryCapacity(system) / (double)1.0737418E9F, layers, FarPlane.visibleChunks(), FarPlane.moved() ? "" : " (Voxy's own far plane)");
            if (CoarseRings.roots() > 0) {
               report = report + " | +" + CoarseRings.roots() + " coarse";
            }

            if (wantedChunks > 0 && want != have) {
               VoxyConfig.CONFIG.sectionRenderDistance = want;
            }

            if (allowed != applied) {
               applied = allowed;
               system.setRenderDistance(allowed);
               VoxySeedGen.LOGGER.info("Voxy SeedGen: {}", report);
            }

         }
      }
   }

   public static float ringFor(float asked) {
      VoxyRenderSystem system = renderSystem();
      int layers = verticalLayers();
      float affordable = (float)mostSections(layers > 0 ? layers : 2, system);
      float withData = Math.max(1.0F, (float)VoxySeedGenConfig.get().fillRadius / 32.0F);
      float held = Math.min(Math.min(asked, affordable), withData);
      if (held < asked && held != toldAbout) {
         toldAbout = held;
         VoxySeedGen.LOGGER.info("Voxy SeedGen held Voxy's ring to {} chunks of the {} asked for: {} roots is what this world affords and the fill has written {} chunks", new Object[]{Math.round(held * 32.0F), Math.round(asked * 32.0F), 200000, VoxySeedGenConfig.get().fillRadius});
      }

      return held;
   }

   static double voxyRingBlocks() {
      float ring = ringFor(VoxyConfig.CONFIG.sectionRenderDistance);
      return Math.ceil((double)(ring + 1.0F)) * 512.0D;
   }

   private static float worthIt() {
      return Math.max(1.0F, (float)(CoarseLevels.takesOverAt(5) / 512.0D));
   }

   static double requested() {
      int chunks = VoxySeedGenConfig.get().reach();
      return chunks > 0 ? (double)chunks * 16.0D : 0.0D;
   }

   public static String report() {
      return report;
   }

   private static int mostSections(int layers, VoxyRenderSystem system) {
      long budget = budget(system);
      if (budget == sizedAgainstBudget && layers == sizedAgainstLayers) {
         return sizedTo;
      } else {
         long cellsAllowed = (long)((double)budget * 0.75D) / (long)layers;
         int rd = (int)Math.sqrt((double)Math.max(0L, cellsAllowed) / Math.PI);

         for(rd = Math.max(1, Math.min(rd, 4096)); rd < 4096 && (long)cells(rd + 1) <= cellsAllowed; ++rd) {
         }

         while(rd > 1 && (long)cells(rd) > cellsAllowed) {
            --rd;
         }

         sizedAgainstBudget = budget;
         sizedAgainstLayers = layers;
         sizedTo = Math.max(1, rd - 1);
         return sizedTo;
      }
   }

   private static long budget(VoxyRenderSystem system) {
      long budget = (long)Math.min(Math.min(200000, 1048576), 2097152);
      return Math.min(budget, geometryCapacity(system) / 16384L);
   }

   static long spareRoots() {
      VoxyRenderSystem system = renderSystem();
      if (system == null) {
         return 0L;
      } else {
         int layers = Math.max(1, verticalLayers());
         long used = (long)layers * (long)cells(ring(VoxyConfig.CONFIG.sectionRenderDistance));
         return Math.max(0L, (long)((double)budget(system) * 0.75D) - used);
      }
   }

   private static int ring(float sectionRenderDistance) {
      return (int)Math.ceil((double)(sectionRenderDistance + 1.0F));
   }

   private static int cells(int radius) {
      int total = 0;

      for(int i = -radius; i <= radius; ++i) {
         total += 2 * (int)Math.sqrt((double)radius * (double)radius - (double)i * (double)i) + 1;
      }

      return total;
   }

   private static int verticalLayers() {
      Minecraft client = Minecraft.getInstance();
      Level level = client == null ? null : client.level;
      return level == null ? 0 : (level.getMaxSection() - 1 >> 5) - (level.getMinSection() >> 5) + 1;
   }

   private static long geometryCapacity(VoxyRenderSystem system) {
      try {
         long capacity = ((VoxyGeometryAccessor)system).voxyseedgen$geometry().getMaxCapacity();
         return capacity > 0L ? capacity : 4294966272L;
      } catch (LinkageError | RuntimeException var3) {
         return 4294966272L;
      }
   }

   private static VoxyRenderSystem renderSystem() {
      try {
         return IVoxyRenderSystemHolder.getNullable();
      } catch (LinkageError | RuntimeException var1) {
         return null;
      }
   }
}
