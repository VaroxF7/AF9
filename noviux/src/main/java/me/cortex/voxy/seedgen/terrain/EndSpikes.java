package me.cortex.voxy.seedgen.terrain;

import java.lang.reflect.Proxy;
import java.util.List;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;

public final class EndSpikes {
   private static final int BOUNDING_RADIUS = 60;
   private final int[] centreX;
   private final int[] centreZ;
   private final int[] radiusSquared;
   private final int[] height;

   private EndSpikes(int[] centreX, int[] centreZ, int[] radiusSquared, int[] height) {
      this.centreX = centreX;
      this.centreZ = centreZ;
      this.radiusSquared = radiusSquared;
      this.height = height;
   }

   private static Object blankFor(Class<?> type) {
      if (type.isPrimitive() && type != Void.TYPE) {
         if (type == Boolean.TYPE) {
            return false;
         } else if (type == Character.TYPE) {
            return '\u0000';
         } else if (type == Byte.TYPE) {
            return (byte)0;
         } else if (type == Short.TYPE) {
            return (short)0;
         } else if (type == Integer.TYPE) {
            return 0;
         } else if (type == Long.TYPE) {
            return 0L;
         } else {
            return type == Float.TYPE ? 0.0F : 0.0D;
         }
      } else {
         return null;
      }
   }

   public static EndSpikes forLevel(ServerLevel level) {
      return fromSeed(level.getSeed());
   }

   public static EndSpikes fromSeed(long seed) {
      try {
         WorldGenLevel seedOnly = (WorldGenLevel)Proxy.newProxyInstance(EndSpikes.class.getClassLoader(), new Class[]{WorldGenLevel.class}, (proxy, method, args) -> "getSeed".equals(method.getName()) ? seed : blankFor(method.getReturnType()));
         List<SpikeFeature.EndSpike> spikes = SpikeFeature.getSpikesForLevel(seedOnly);
         int count = spikes.size();
         int[] x = new int[count];
         int[] z = new int[count];
         int[] r2 = new int[count];
         int[] h = new int[count];

         for(int i = 0; i < count; ++i) {
            SpikeFeature.EndSpike spike = (SpikeFeature.EndSpike)spikes.get(i);
            x[i] = spike.getCenterX();
            z[i] = spike.getCenterZ();
            r2[i] = spike.getRadius() * spike.getRadius() + 1;
            h[i] = spike.getHeight();
         }

         return new EndSpikes(x, z, r2, h);
      } catch (Throwable var11) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read the End's spikes from the seed, so its pillars will not be drawn: {}", var11.toString());
         return new EndSpikes(new int[0], new int[0], new int[0], new int[0]);
      }
   }

   public int pillarTopAt(int worldX, int worldZ) {
      if (worldX >= -60 && worldX <= 60 && worldZ >= -60 && worldZ <= 60) {
         for(int i = 0; i < this.centreX.length; ++i) {
            int dx = worldX - this.centreX[i];
            int dz = worldZ - this.centreZ[i];
            if (dx * dx + dz * dz <= this.radiusSquared[i]) {
               return this.height[i];
            }
         }

         return Integer.MIN_VALUE;
      } else {
         return Integer.MIN_VALUE;
      }
   }

   public boolean mayReach(int originX, int originZ, int spanBlocks) {
      return originX <= 60 && originX + spanBlocks > -60 && originZ <= 60 && originZ + spanBlocks > -60;
   }
}
