package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.cortex.voxy.client.core.rendering.Viewport;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.seedgen.VoxySeedGen;
import org.joml.Vector4f;

public final class FrustumProbe {
   public static final boolean ENABLED = System.getProperty("voxyseedgen.probe", "false").equals("true");
   private static volatile long saidAt;

   private FrustumProbe() {
   }

   public static void saySometimes(Viewport<?> viewport, long everyMs) {
      if (ENABLED) {
         long now = System.currentTimeMillis();
         if (now - saidAt >= everyMs) {
            Vector4f[] planes = viewport.frustumPlanes;
            long[] plan = CoarseRings.plan();
            if (planes != null && planes.length >= 6 && plan.length != 0) {
               saidAt = now;
               VoxySeedGen.LOGGER.info("Voxy SeedGen frustum probe: camera section {},{},{} inner {},{},{}", new Object[]{viewport.section.x, viewport.section.y, viewport.section.z, viewport.innerTranslation.x, viewport.innerTranslation.y, viewport.innerTranslation.z});

               for(int i = 0; i < 6; ++i) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen frustum probe: plane {} = ({}, {}, {}) w {}", new Object[]{i, planes[i].x, planes[i].y, planes[i].z, planes[i].w});
               }

               int[] pass = new int[16];
               int[] total = new int[16];

               for(long id : plan) {
                  int level = WorldEngine.getLevel(id);
                  if (level >= 0 && level < 16) {
                     int var10002 = total[level]++;
                     if (!culled(planes, viewport, id, level)) {
                        var10002 = pass[level]++;
                     }
                  }
               }

               coverage(plan);
               StringBuilder out = new StringBuilder("Voxy SeedGen frustum probe, level: in view/planned:");

               for(int level = 0; level < 16; ++level) {
                  if (total[level] != 0) {
                     out.append("  ").append(level).append(": ").append(pass[level]).append('/').append(total[level]);
                  }
               }

               VoxySeedGen.LOGGER.info(out.toString());
            }
         }
      }
   }

   private static boolean culled(Vector4f[] planes, Viewport<?> viewport, long id, int level) {
      int bx = (WorldEngine.getX(id) << level) - viewport.section.x << 5;
      int by = (WorldEngine.getY(id) << level) - viewport.section.y << 5;
      int bz = (WorldEngine.getZ(id) << level) - viewport.section.z << 5;
      float baseX = (float)bx - viewport.innerTranslation.x;
      float baseY = (float)by - viewport.innerTranslation.y;
      float baseZ = (float)bz - viewport.innerTranslation.z;
      float size = (float)(32 << level);

      for(int i = 0; i < 5; ++i) {
         Vector4f p = planes[i];
         float d = p.x * (baseX + (p.x < 0.0F ? 0.0F : size)) + p.y * (baseY + (p.y < 0.0F ? 0.0F : size)) + p.z * (baseZ + (p.z < 0.0F ? 0.0F : size)) + p.w;
         if (d < 0.0F) {
            return true;
         }
      }

      return false;
   }

   private static void probe(Vector4f[] planes, Viewport<?> viewport, long id, int level) {
      int bx = (WorldEngine.getX(id) << level) - viewport.section.x << 5;
      int by = (WorldEngine.getY(id) << level) - viewport.section.y << 5;
      int bz = (WorldEngine.getZ(id) << level) - viewport.section.z << 5;
      float baseX = (float)bx - viewport.innerTranslation.x;
      float baseY = (float)by - viewport.innerTranslation.y;
      float baseZ = (float)bz - viewport.innerTranslation.z;
      float size = (float)(32 << level);
      StringBuilder out = new StringBuilder();
      int rejectedBy = -1;

      for(int i = 0; i < 6; ++i) {
         Vector4f p = planes[i];
         float cx = baseX + (p.x < 0.0F ? 0.0F : size);
         float cy = baseY + (p.y < 0.0F ? 0.0F : size);
         float cz = baseZ + (p.z < 0.0F ? 0.0F : size);
         float d = p.x * cx + p.y * cy + p.z * cz + p.w;
         out.append(' ').append(i).append(':').append(String.format("%.0f", d));
         if (d < 0.0F && i < 5 && rejectedBy < 0) {
            rejectedBy = i;
         }
      }

      VoxySeedGen.LOGGER.info("Voxy SeedGen frustum probe: level {} at [{},{},{}] base [{},{},{}] size {} -> {}{}", new Object[]{level, WorldEngine.getX(id), WorldEngine.getY(id), WorldEngine.getZ(id), (long)baseX, (long)baseY, (long)baseZ, (long)size, rejectedBy < 0 ? "kept" : "CULLED by plane " + rejectedBy, out});
   }

   private static void coverage(long[] plan) {
      LongOpenHashSet rooted = new LongOpenHashSet(plan.length);

      for(long id : plan) {
         if (CoarseRings.worthRooting(id)) {
            rooted.add(id);
         }
      }

      double reach = CoarseRings.reachBlocks();
      if (!(reach <= 0.0D)) {
         double[][] bands = CoarseLevels.bands(CoarseRings.reachBlocks());
         int misses = 0;
         int samples = 0;
         StringBuilder first = new StringBuilder();

         for(double frac = 0.0D; frac <= 1.0D; frac += 0.25D) {
            for(double away = RenderReach.voxyRingBlocks() * 0.6D; away < reach; away *= 1.02D) {
               for(int quad = 0; quad < 4; ++quad) {
                  long bx = (long)(away * (double)(quad < 2 ? 1 : -1));
                  long bz = (long)(away * frac * (double)(quad % 2 == 0 ? 1 : -1));

                  for(int swap = 0; swap < 2; ++swap) {
                     long ax = swap == 0 ? bx : bz;
                     long az = swap == 0 ? bz : bx;
                     if (!(Math.sqrt((double)ax * (double)ax + (double)az * (double)az) <= RenderReach.voxyRingBlocks())) {
                        ++samples;
                        if (!covered(rooted, ax, az)) {
                           ++misses;
                           if (first.length() < 400) {
                              first.append(" [").append(ax).append(',').append(az).append(']');

                              for(int lv = 5; lv <= 7; ++lv) {
                                 int sh = lv + 5;

                                 for(int sy = 0; sy >= -1; --sy) {
                                    first.append(" L").append(lv).append('y').append(sy).append('=').append(CoarseRings.whyNotRooted(WorldEngine.getWorldSectionId(lv, (int)(ax >> sh), sy, (int)(az >> sh))));
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         for(int b = 0; b < bands.length; ++b) {
            int level = 5 + b;
            if (!(bands[b][1] <= bands[b][0])) {
               for(int edge = 0; edge < 2; ++edge) {
                  double r = edge == 0 ? bands[b][0] : bands[b][1];

                  for(double off = -1.5D; off <= 1.5D; off += 0.5D) {
                     long ring = (long)(r + off * (double)CoarseLevels.sectionBlocks(level));
                     if (ring > 0L && !((double)ring > reach)) {
                        long step = (long)Math.max(1024, CoarseLevels.sectionBlocks(level) / 2);

                        for(long t = -ring; t <= ring; t += step) {
                           for(int side = 0; side < 4; ++side) {
                              long bx = side == 0 ? ring : (side == 1 ? -ring : t);
                              long bz = side != 0 && side != 1 ? (side == 2 ? ring : -ring) : t;
                              double euclid = Math.sqrt((double)bx * (double)bx + (double)bz * (double)bz);
                              if (!(euclid <= RenderReach.voxyRingBlocks())) {
                                 ++samples;
                                 if (!covered(rooted, bx, bz)) {
                                    ++misses;
                                    if (first.length() < 160) {
                                       first.append(" [").append(bx).append(',').append(bz).append("]@L").append(level);
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         if (misses == 0) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen coverage: all {} samples along every band boundary have a rooted section over them", samples);
         } else {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen coverage: {} of {} samples along the band boundaries have NO rooted section:{}", new Object[]{misses, samples, first});
         }

      }
   }

   private static boolean covered(LongOpenHashSet rooted, long blockX, long blockZ) {
      for(int level = 5; level <= 15; ++level) {
         int shift = level + 5;
         int sx = (int)(blockX >> shift);
         int sz = (int)(blockZ >> shift);

         for(int sy = 0; sy >= -1; --sy) {
            if (rooted.contains(WorldEngine.getWorldSectionId(level, sx, sy, sz))) {
               return true;
            }
         }
      }

      return false;
   }
}
