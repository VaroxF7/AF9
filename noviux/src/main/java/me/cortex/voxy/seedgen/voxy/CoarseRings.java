package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.client.core.VoxyRenderSystem;
import me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.mixin.VoxyGeometryAccessor;
import net.minecraft.client.Minecraft;

public final class CoarseRings {
   private static final int PER_TICK = 512;
   private static final int FOLLOW_BLOCKS = 4096;
   private static final LongOpenHashSet ADDED = new LongOpenHashSet();
   private static final LongOpenHashSet STALE = new LongOpenHashSet();
   private static final LongOpenHashSet RETRY = new LongOpenHashSet();
   private static volatile AtomicIntegerArray READY = new AtomicIntegerArray(0);
   private static final LongOpenHashSet WANTED = new LongOpenHashSet();
   private static final LongArrayList ORDER = new LongArrayList();
   private static int atX = Integer.MIN_VALUE;
   private static int atZ = Integer.MIN_VALUE;
   private static float plannedAgainst = -1.0F;
   private static Object gaveTo;
   private static int handedTo;
   private static int generation;
   private static volatile String report = "";
   private static volatile double reach;
   private static int plannedReach = -1;
   private static volatile long[] PLAN = new long[0];
   private static final double SQRT_2 = Math.sqrt(2.0D);
   private static final LongOpenHashSet NOT_ROOT = new LongOpenHashSet();
   private static final LongOpenHashSet SOLID = new LongOpenHashSet();
   private static final LongOpenHashSet WRITTEN = new LongOpenHashSet();
   private static final LongOpenHashSet PLANNED = new LongOpenHashSet();
   private static long sayAt;
   private static boolean saidArrived;
   private static int stuckTicks;
   private static final int STUCK_TICKS = 40;
   private static final int WINDOW = 1048576;
   private static volatile String saidWhy = "";

   public static void readyAt(int at) {
      AtomicIntegerArray bits = READY;
      if (at >= 0 && at >> 5 < bits.length()) {
         bits.getAndUpdate(at >> 5, (word) -> word | 1 << (at & 31));
      }

   }

   private static boolean isReadyAt(int at, AtomicIntegerArray bits) {
      return at >> 5 < bits.length() && (bits.get(at >> 5) & 1 << (at & 31)) != 0;
   }

   private CoarseRings() {
   }

   public static long[] plan() {
      return PLAN;
   }

   public static int planned() {
      return PLAN.length;
   }

   public static long plannedAt(int at) {
      long[] now = PLAN;
      return at >= 0 && at < now.length ? now[at] : 0L;
   }

   public static int generation() {
      return generation;
   }

   public static double reachBlocks() {
      return reach;
   }

   public static double cornerBlocks() {
      return reach * SQRT_2;
   }

   private static long axisNear(int from, long span, int blocks) {
      return (long)from >= span && (long)from <= span + (long)blocks ? 0L : Math.min(Math.abs((long)from - span), Math.abs((long)from - (span + (long)blocks)));
   }

   private static long axisFar(int from, long span, int blocks) {
      return Math.max(Math.abs((long)from - span), Math.abs((long)from - (span + (long)blocks)));
   }

   public static int roots() {
      synchronized(NOT_ROOT) {
         return WANTED.size() - NOT_ROOT.size();
      }
   }

   public static String report() {
      return report;
   }

   public static void settleTick() {
      if (PLAN.length != 0 && handedTo < PLAN.length) {
         VoxyRenderSystem system = renderSystem();
         if (system != null && nodesOf(system) != null) {
            settle(system);
         }
      }
   }

   public static List<String> storedPerLevel() {
      List<String> out = new ArrayList();
      VoxyRenderSystem system = renderSystem();
      if (system == null) {
         out.add("Voxy is not rendering, so there is no storage to read.");
         return out;
      } else {
         WorldEngine engine = system.getEngine();
         if (engine == null) {
            out.add("Voxy's world cannot be reached.");
            return out;
         } else {
            StringBuilder line = new StringBuilder("Sections in storage by level:");
            long total = 0L;

            for(int level = 0; level <= 15; ++level) {
               long[] count = new long[1];

               try {
                  engine.storage.iteratePositions(level, (pos) -> {
                     count[0]++;
                  });
               } catch (RuntimeException var9) {
                  out.add("Level " + level + " could not be read: " + String.valueOf(var9));
                  continue;
               }

               if (count[0] != 0L) {
                  line.append(' ').append(level).append(':').append(count[0]);
                  total += count[0];
               }
            }

            out.add(line.toString());
            out.add("Total " + total + ", of which the rings want " + planned() + " and have handed over " + ADDED.size());
            return out;
         }
      }
   }

   public static void forget() {
      ADDED.clear();
      STALE.clear();
      RETRY.clear();
      WANTED.clear();
      ORDER.clear();
      synchronized(NOT_ROOT) {
         NOT_ROOT.clear();
      }

      READY = new AtomicIntegerArray(0);
      PLAN = new long[0];
      synchronized(SOLID) {
         SOLID.clear();
         WRITTEN.clear();
      }

      handedTo = 0;
      saidArrived = false;
      stuckTicks = 0;
      ++generation;
      reach = 0.0D;
      saidWhy = "";
      atX = Integer.MIN_VALUE;
      atZ = Integer.MIN_VALUE;
      plannedAgainst = -1.0F;
      report = "";
   }

   public static void follow(int reachChunks) {
      int levels = reachChunks > 0 ? 11 : 0;
      VoxyRenderSystem system = renderSystem();
      if (system != null && levels > 0) {
         Object nodes0 = nodesOf(system);
         if (nodes0 == null) {
            say("Voxy's node manager cannot be reached, so no root can be added");
         } else {
            if (nodes0 != gaveTo) {
               STALE.clear();
               RETRY.clear();
               WANTED.clear();
               plannedAgainst = -1.0F;
               plannedReach = -1;
               atX = Integer.MIN_VALUE;
               atZ = Integer.MIN_VALUE;
               gaveTo = nodes0;
            }

            Minecraft client = Minecraft.getInstance();
            if (client != null && client.player != null) {
               int x = client.player.getBlockX();
               int z = client.player.getBlockZ();
               float voxyRing = VoxyConfig.CONFIG.sectionRenderDistance;
               if (Math.abs(x - atX) >= 4096 || Math.abs(z - atZ) >= 4096 || voxyRing != plannedAgainst || reachChunks != plannedReach) {
                  atX = x;
                  atZ = z;
                  plannedReach = reachChunks;
                  plannedAgainst = voxyRing;
                  plan(x, z, 11);
               }

               settle(system);
            } else {
               say("there is no player to centre the rings on");
            }
         }
      } else {
         if (!ADDED.isEmpty()) {
            drop(system);
         }

         say(system == null ? "Voxy is not rendering yet" : "the extended levels setting is " + levels);
      }
   }

   private static void plan(int blockX, int blockZ, int levels) {
      WANTED.clear();
      ORDER.clear();
      handedTo = 0;
      ++generation;
      long spare = RenderReach.spareRoots();
      double border = Math.min(CoarseLevels.reachesTo((double)blockX, (double)blockZ), Math.max(RenderReach.requested(), CoarseLevels.beginsAt(5)));
      double[][] bands = CoarseLevels.bands(border);
      double voxyCircle = RenderReach.voxyRingBlocks();
      boolean bridging = true;
      StringBuilder table = new StringBuilder();
      double outermost = 0.0D;

      for(int level = 5; level < 5 + levels; ++level) {
         int[] layers = CoarseLevels.layers(level);
         if (layers != null) {
            int blocks = CoarseLevels.sectionBlocks(level);
            double inner = bands[level - 5][0];
            double outer = bands[level - 5][1];
            if (!(outer <= inner)) {
               int before = WANTED.size();
               outermost = Math.max(outermost, outer);
               int reach = (int)Math.ceil(outer / (double)blocks) + 1;
               int middleX = Math.floorDiv(blockX, blocks);
               int middleZ = Math.floorDiv(blockZ, blocks);
               long wouldCost = (long)(4.0D * (outer * outer - inner * inner) / ((double)blocks * (double)blocks)) * (long)(layers[1] - layers[0] + 1);
               if ((long)WANTED.size() + wouldCost > spare) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen is not drawing the level {} ring: it would want {} roots and {} are spare after Voxy's own ring", new Object[]{level, wouldCost, Math.max(0L, spare - (long)WANTED.size())});
                  break;
               }

               LongArrayList ids = new LongArrayList();
               LongArrayList keys = new LongArrayList();

               for(int dx = -reach; dx <= reach; ++dx) {
                  long spanX = (long)(middleX + dx) * (long)blocks;
                  long nearX = axisNear(blockX, spanX, blocks);
                  long farX = axisFar(blockX, spanX, blocks);

                  for(int dz = -reach; dz <= reach; ++dz) {
                     long spanZ = (long)(middleZ + dz) * (long)blocks;
                     long near = Math.max(nearX, axisNear(blockZ, spanZ, blocks));
                     long far = Math.max(farX, axisFar(blockZ, spanZ, blocks));
                     if (!((double)near >= outer)) {
                        if (bridging) {
                           long farZ = axisFar(blockZ, spanZ, blocks);
                           double corner = Math.sqrt((double)farX * (double)farX + (double)farZ * (double)farZ);
                           if (corner <= voxyCircle) {
                              continue;
                           }
                        } else if ((double)far <= inner) {
                           continue;
                        }

                        for(int y = layers[0]; y <= layers[1]; ++y) {
                           if (CoarseLevels.accepts(level, middleX + dx, y, middleZ + dz)) {
                              long id = WorldEngine.getWorldSectionId(level, middleX + dx, y, middleZ + dz);
                              if (WANTED.add(id)) {
                                 keys.add(near << 20 | (long)ids.size());
                                 ids.add(id);
                              }
                           }
                        }
                     }
                  }
               }

               long[] nearestFirst = keys.toLongArray();
               Arrays.sort(nearestFirst);

               for(long key : nearestFirst) {
                  ORDER.add(ids.getLong((int)(key & 1048575L)));
               }

               table.append(String.format(" %d:%s%,.0f-%,.0f/%d", level, bridging ? "circle " : "", inner / 16.0D, outer / 16.0D, WANTED.size() - before));
               if (WANTED.size() > before) {
                  bridging = false;
               }
            }
         }
      }

      dropCovered();
      READY = new AtomicIntegerArray((ORDER.size() + 31) / 32);
      STALE.clear();
      RETRY.clear();
      LongIterator var47 = ADDED.iterator();

      while(var47.hasNext()) {
         long had = var47.next();
         if (!WANTED.contains(had)) {
            STALE.add(had);
         }
      }

      PLAN = ORDER.toLongArray();
      handedTo = 0;
      saidArrived = false;
      stuckTicks = 0;
      CoarseRings.reach = outermost;
      FarPlane.admitRings(outermost * SQRT_2);
      report = String.format("coarse rings to %,.0f ch | %,d roots over levels %d-%d", outermost / 16.0D, WANTED.size(), 5, 5 + levels - 1);
      VoxySeedGen.LOGGER.info("Voxy SeedGen: {}", report);
      double innerEdge = bands.length == 0 ? 0.0D : bands[0][0];

      for(double[] band : bands) {
         if (band[1] > band[0]) {
            innerEdge = band[0];
            break;
         }
      }

      VoxySeedGen.LOGGER.info("Voxy SeedGen ring bands, level:from-to ch/roots -- Voxy draws to {} ch, rings begin at {} ch:{}", new Object[]{Math.round(RenderReach.voxyRingBlocks() / 16.0D), Math.round(innerEdge / 16.0D), table});
   }

   private static void dropCovered() {
      LongOpenHashSet covered = new LongOpenHashSet();
      LongOpenHashSet swallowers = new LongOpenHashSet();
      int[][] droppedBy = new int[17][17];
      int plannedBefore = WANTED.size();
      LongIterator demotedIt = WANTED.iterator();

      while(demotedIt.hasNext()) {
         long id = demotedIt.next();
         int level = WorldEngine.getLevel(id);
         int x = WorldEngine.getX(id);
         int y = WorldEngine.getY(id);
         int z = WorldEngine.getZ(id);

         for(int above = level + 1; above <= 15; ++above) {
            x >>= 1;
            y >>= 1;
            z >>= 1;
            long up = WorldEngine.getWorldSectionId(above, x, y, z);
            if (WANTED.contains(up)) {
               covered.add(id);
               int var10002 = droppedBy[level][above]++;
               if (above == level + 1) {
                  swallowers.add(up);
               }
               break;
            }
         }
      }

      LongOpenHashSet demoted = new LongOpenHashSet();
      LongIterator var23 = swallowers.iterator();

      while(var23.hasNext()) {
         long parent = var23.next();
         int fine = WorldEngine.getLevel(parent) - 1;
         int[] layers = CoarseLevels.layers(fine);
         if (layers != null && fine >= 5) {
            int px = WorldEngine.getX(parent) * 2;
            int pz = WorldEngine.getZ(parent) * 2;
            boolean tiled = true;

            for(int dx = 0; dx < 2 && tiled; ++dx) {
               for(int dz = 0; dz < 2 && tiled; ++dz) {
                  boolean planned = false;

                  for(int cy = layers[0]; cy <= layers[1] && !planned; ++cy) {
                     planned = WANTED.contains(WorldEngine.getWorldSectionId(fine, px + dx, cy, pz + dz));
                  }

                  tiled = planned;
               }
            }

            if (tiled) {
               demoted.add(parent);
            }
         }
      }

      if (!demoted.isEmpty()) {
         covered.clear();
         var23 = WANTED.iterator();

         while(var23.hasNext()) {
            long id = var23.next();
            int lvl = WorldEngine.getLevel(id);
            int cx = WorldEngine.getX(id);
            int cy = WorldEngine.getY(id);
            int cz = WorldEngine.getZ(id);

            for(int above = lvl + 1; above <= 15; ++above) {
               cx >>= 1;
               cy >>= 1;
               cz >>= 1;
               long up = WorldEngine.getWorldSectionId(above, cx, cy, cz);
               if (WANTED.contains(up) && !demoted.contains(up)) {
                  covered.add(id);
                  break;
               }
            }
         }

         covered.addAll(demoted);
         VoxySeedGen.LOGGER.info("Voxy SeedGen: {} coarse sections gave up their root to the finer ones covering them", demoted.size());
      }

      var23 = swallowers.iterator();

      while(var23.hasNext()) {
         long parent = var23.next();
         int level = WorldEngine.getLevel(parent) - 1;
         int[] layers = CoarseLevels.layers(level);
         if (layers != null && level >= 5) {
            int px = WorldEngine.getX(parent) * 2;
            int py = WorldEngine.getY(parent) * 2;
            int pz = WorldEngine.getZ(parent) * 2;

            for(int dx = 0; dx < 2; ++dx) {
               for(int dy = 0; dy < 2; ++dy) {
                  for(int dz = 0; dz < 2; ++dz) {
                     int cy = py + dy;
                     if (cy >= layers[0] && cy <= layers[1] && CoarseLevels.accepts(level, px + dx, cy, pz + dz)) {
                        long child = WorldEngine.getWorldSectionId(level, px + dx, cy, pz + dz);
                        covered.add(child);
                        if (WANTED.add(child)) {
                           ORDER.add(child);
                        }
                     }
                  }
               }
            }
         }
      }

      LongOpenHashSet skirt = new LongOpenHashSet();
      LongIterator var29 = (new LongOpenHashSet(WANTED)).iterator();

      while(var29.hasNext()) {
         long id = var29.next();
         int level = WorldEngine.getLevel(id);
         int[] layers = CoarseLevels.layers(level);
         if (layers != null) {
            int x = WorldEngine.getX(id);
            int y = WorldEngine.getY(id);
            int z = WorldEngine.getZ(id);

            for(int side = 0; side < 6; ++side) {
               int nx = x + (side == 0 ? -1 : (side == 1 ? 1 : 0));
               int ny = y + (side == 2 ? -1 : (side == 3 ? 1 : 0));
               int nz = z + (side == 4 ? -1 : (side == 5 ? 1 : 0));
               if (ny >= layers[0] && ny <= layers[1] && CoarseLevels.accepts(level, nx, ny, nz)) {
                  long beside = WorldEngine.getWorldSectionId(level, nx, ny, nz);
                  if (!WANTED.contains(beside)) {
                     skirt.add(beside);
                  }
               }
            }
         }
      }

      long id;
      for(LongIterator var30 = skirt.iterator(); var30.hasNext(); covered.add(id)) {
         id = var30.next();
         if (WANTED.add(id)) {
            ORDER.add(id);
         }
      }

      int rescued = 0;

      for(int pass = 0; pass < 12; ++pass) {
         LongOpenHashSet orphans = new LongOpenHashSet();
         LongIterator var46 = covered.iterator();

         while(var46.hasNext()) {
            long cid = var46.next();
            int level = WorldEngine.getLevel(cid);
            int x = WorldEngine.getX(cid);
            int y = WorldEngine.getY(cid);
            int z = WorldEngine.getZ(cid);
            boolean held = false;

            for(int above = level + 1; above <= 15; ++above) {
               x >>= 1;
               y >>= 1;
               z >>= 1;
               long up = WorldEngine.getWorldSectionId(above, x, y, z);
               if (WANTED.contains(up) && !covered.contains(up)) {
                  held = true;
                  break;
               }
            }

            if (!held) {
               orphans.add(cid);
            }
         }

         if (orphans.isEmpty()) {
            break;
         }

         covered.removeAll(orphans);
         rescued += orphans.size();
      }

      if (rescued != 0) {
         VoxySeedGen.LOGGER.info("Voxy SeedGen: {} sections had no rooted section anywhere above them and have been rooted themselves", rescued);
      }

      synchronized(NOT_ROOT) {
         NOT_ROOT.clear();
         NOT_ROOT.addAll(covered);
         PLANNED.clear();
         PLANNED.addAll(WANTED);
      }

      if (!covered.isEmpty()) {
         StringBuilder why = new StringBuilder();

         for(int lvl = 0; lvl <= 16; ++lvl) {
            for(int above = 0; above <= 16; ++above) {
               if (droppedBy[lvl][above] != 0) {
                  why.append(' ').append(lvl).append("->").append(above).append(':').append(droppedBy[lvl][above]);
               }
            }
         }

         VoxySeedGen.LOGGER.info("Voxy SeedGen: {} sections at band boundaries are written as children of a coarser root rather than rooted themselves; planned {} before, {} after; dropped level->ancestor:{}", new Object[]{covered.size(), plannedBefore, WANTED.size(), why.length() == 0 ? " none" : why});
      }
   }

   public static String whyNotRooted(long id) {
      boolean planned;
      boolean notRoot;
      synchronized(NOT_ROOT) {
         planned = PLANNED.contains(id);
         notRoot = NOT_ROOT.contains(id);
      }

      boolean written;
      boolean solid;
      synchronized(SOLID) {
         solid = SOLID.contains(id);
         written = WRITTEN.contains(id);
      }

      return (planned ? "planned" : "NOT-planned") + "/" + (written ? "written" : "NOT-written") + "/" + (solid ? "solid" : "NO-ground") + "/" + (notRoot ? "covered" : "rootable");
   }

   private static boolean hasGroundIn(long id) {
      synchronized(SOLID) {
         return SOLID.contains(id);
      }
   }

   public static void hasGround(long id) {
      synchronized(SOLID) {
         SOLID.add(id);
      }
   }

   public static void wasWritten(long id) {
      synchronized(SOLID) {
         WRITTEN.add(id);
      }
   }

   public static boolean rootable(long id) {
      synchronized(NOT_ROOT) {
         return !NOT_ROOT.contains(id);
      }
   }

   public static boolean worthRooting(long id) {
      int level = WorldEngine.getLevel(id);
      if (level <= 4) {
         return true;
      } else {
         return hasGroundIn(id);
      }
   }

   private static boolean finerCovers(long id, int level) {
      int fine = level - 1;
      if (fine < 5) {
         return false;
      } else {
         int[] layers = CoarseLevels.layers(fine);
         if (layers == null) {
            return false;
         } else {
            int px = WorldEngine.getX(id) * 2;
            int pz = WorldEngine.getZ(id) * 2;
            synchronized(SOLID) {
               for(int dx = 0; dx < 2; ++dx) {
                  for(int dz = 0; dz < 2; ++dz) {
                     boolean any = false;

                     for(int cy = layers[0]; cy <= layers[1] && !any; ++cy) {
                        any = SOLID.contains(WorldEngine.getWorldSectionId(fine, px + dx, cy, pz + dz));
                     }

                     if (!any) {
                        return false;
                     }
                  }
               }

               return true;
            }
         }
      }
   }

   private static void settle(VoxyRenderSystem system) {
      AsyncNodeManager nodes = nodesOf(system);
      if (nodes != null) {
         long[] order = PLAN;
         AtomicIntegerArray ready = READY;
         int size = order.length;
         int done = 0;
         int at = Math.min(handedTo, size);

         while(at < size && done < 512 && isReadyAt(at, ready)) {
            if (!worthRooting(order[at])) {
               if (!rootable(order[at])) {
                  RETRY.remove(order[at]);
               } else {
                  RETRY.add(order[at]);
               }

               ++at;
            } else {
               if (!hand(nodes, order[at])) {
                  break;
               }

               ++done;
               ++at;
            }
         }

         handedTo = at;
         if (!RETRY.isEmpty()) {
            int tried = 0;
            LongIterator again = RETRY.longIterator();

            while(again.hasNext() && tried < 512) {
               long id = again.nextLong();
               ++tried;
               if (worthRooting(id)) {
                  again.remove();
                  hand(nodes, id);
               }
            }
         }

         if (!STALE.isEmpty()) {
            int taken = 0;

            for(LongIterator leaving = STALE.longIterator(); leaving.hasNext() && taken < 512; ++taken) {
               long id = leaving.nextLong();
               leaving.remove();
               if (ADDED.remove(id)) {
                  withdraw(nodes, id);
               }
            }
         }

         say(order.length, ready);
         if (done > 0) {
            stuckTicks = 0;
         } else if (at < size && ++stuckTicks >= 40) {
            for(int look = at; look < size && look - at < 1048576 && done < 512; ++look) {
               if (isReadyAt(look, ready) && worthRooting(order[look]) && hand(nodes, order[look])) {
                  ++done;
               }
            }

         }
      }
   }

   private static void withdraw(AsyncNodeManager nodes, long id) {
      try {
         nodes.removeTopLevel(id);
      } catch (RuntimeException var4) {
      }

   }

   private static boolean hand(AsyncNodeManager nodes, long id) {
      if (!ADDED.add(id)) {
         return true;
      } else {
         try {
            nodes.addTopLevel(id);
            return true;
         } catch (RuntimeException var4) {
            ADDED.remove(id);
            return false;
         }
      }
   }

   private static void say(int size, AtomicIntegerArray ready) {
      boolean arrived = handedTo >= size && size > 0;
      if (!arrived || !saidArrived) {
         long now = System.nanoTime();
         if (arrived || now >= sayAt) {
            sayAt = now + 5000000000L;
            saidArrived = arrived;
            int readyCount = 0;

            for(int at = 0; at < size; ++at) {
               if (isReadyAt(at, ready)) {
                  ++readyCount;
               }
            }

            VoxySeedGen.LOGGER.info("Voxy SeedGen rings handed over{}: {} of {} roots, {} written and waiting, frontier at {}%{}", new Object[]{arrived ? " all" : "", ADDED.size(), size, readyCount, size > 0 ? Math.round(100.0D * (double)handedTo / (double)size) : 100L, stuckTicks > 0 ? ", frontier stuck for " + stuckTicks + " ticks" : ""});
         }
      }
   }

   private static void drop(VoxyRenderSystem system) {
      forget();
   }

   private static AsyncNodeManager nodesOf(VoxyRenderSystem system) {
      try {
         return ((VoxyGeometryAccessor)system).voxyseedgen$nodes();
      } catch (LinkageError | RuntimeException var2) {
         return null;
      }
   }

   private static double voxyRingBlocks() {
      return Math.ceil((double)(VoxyConfig.CONFIG.sectionRenderDistance + 1.0F)) * 512.0D;
   }

   private static void say(String why) {
      if (!why.equals(saidWhy)) {
         saidWhy = why;
         VoxySeedGen.LOGGER.debug("Voxy SeedGen is drawing no extended rings: {}", why);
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
