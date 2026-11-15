package me.cortex.voxy.seedgen.voxy;

import me.cortex.voxy.common.world.WorldEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;

final class CoarseLevels {
   private static final int SECTIONS_ACROSS_BAND = 14;
   static final int FIRST = 5;
   static final int LAST = 15;

   private CoarseLevels() {
   }

   static int sectionBlocks(int level) {
      return 32 << level;
   }

   static double takesOverAt(int level) {
      return LodLevels.restingReachOfLevelZero() * Math.pow(2.0D, (double)level);
   }

   static double beginsAt(int level) {
      return RenderReach.voxyRingBlocks() * 0.7D;
   }

   static double[][] bands(double border) {
      double[][] out = new double[11][2];
      double floor = beginsAt(5);
      double edge = Math.max(border, floor);
      double inner = floor;

      int start;
      for(start = 5; start < 15 && (double)sectionBlocks(start) * 14.0D < floor; ++start) {
      }

      for(int level = 5; level < start; ++level) {
         out[level - 5][0] = floor;
         out[level - 5][1] = floor;
      }

      for(int level = start; level <= 15; ++level) {
         if (inner >= edge) {
            out[level - 5][0] = edge;
            out[level - 5][1] = edge;
         } else {
            double outer;
            if (level == 15) {
               outer = edge;
            } else {
               outer = Math.min(edge, inner * 2.0D);
               double grid = (double)sectionBlocks(level + 1);
               double snapped = (double)Math.round(outer / grid) * grid;
               if (snapped > inner && snapped < edge) {
                  outer = snapped;
               }
            }

            out[level - 5][0] = inner;
            out[level - 5][1] = outer;
            inner = outer;
         }
      }

      return out;
   }

   static double reachesTo(double blockX, double blockZ) {
      Minecraft client = Minecraft.getInstance();
      Level level = client == null ? null : client.level;
      if (level == null) {
         return 0.0D;
      } else {
         WorldBorder border = level.getWorldBorder();
         double x = Math.max(Math.abs(border.getMinX() - blockX), Math.abs(border.getMaxX() - blockX));
         double z = Math.max(Math.abs(border.getMinZ() - blockZ), Math.abs(border.getMaxZ() - blockZ));
         return Math.max(x, z);
      }
   }

   static int[] layers(int level) {
      Minecraft client = Minecraft.getInstance();
      Level level0 = client == null ? null : client.level;
      if (level0 == null) {
         return null;
      } else {
         int blocks = sectionBlocks(level);
         int lowest = Math.floorDiv(level0.getMinBuildHeight(), blocks);
         int highest = Math.floorDiv(level0.getMaxBuildHeight() - 1, blocks);
         int from = Math.max(lowest, -128);
         int to = Math.min(highest, 127);
         return from > to ? null : new int[]{from, to};
      }
   }

   static boolean accepts(int level, int x, int y, int z) {
      long id = WorldEngine.getWorldSectionId(level, x, y, z);
      return WorldEngine.getLevel(id) == level && WorldEngine.getX(id) == x && WorldEngine.getY(id) == y && WorldEngine.getZ(id) == z;
   }
}
