package me.cortex.voxy.seedgen.voxy;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.terrain.TerrainSettings;
import me.cortex.voxy.seedgen.terrain.TileGenerator;

final class CoarseFill {
   private static final int PER_THREAD = 256;
   private final LongOpenHashSet written = new LongOpenHashSet();
   private int readTo;
   private int readGeneration = -1;
   private final TileGenerator terrain;
   private final WorldEngine engine;
   private final FillStats stats;
   private final Runnable waitForVoxy;
   private static final TerrainSettings PLAIN = new TerrainSettings(false, false, false, false);
   private long reportAt;
   private boolean said;
   private long reused;
   private int onLevel = 5;
   private int accounted;
   private long sections;
   private long columns;
   private long writeNanos;

   private boolean alreadyThere(long id) {
      WorldSection have = this.engine.acquireIfExists(id);
      if (have == null) {
         return false;
      } else {
         try {
            long[] raw = have._unsafeGetRawDataArray();

            for(int i = raw.length - 1; i >= 0; --i) {
               if (!Mapper.isAir(raw[i])) {
                  CoarseRings.hasGround(id);
                  return true;
               }
            }

            return false;
         } finally {
            have.release();
         }
      }
   }

   CoarseFill(TileGenerator terrain, WorldEngine engine, FillStats stats, Runnable waitForVoxy) {
      this.terrain = terrain;
      this.engine = engine;
      this.stats = stats;
      this.waitForVoxy = waitForVoxy;
   }

   int writeSome(int threads, BooleanSupplier stopped) {
      int size = CoarseRings.planned();
      if (size == 0) {
         return 0;
      } else {
         if (CoarseRings.generation() != this.readGeneration) {
            this.readGeneration = CoarseRings.generation();
            this.readTo = 0;
            this.accounted = 0;
         }

         int budget = Math.max(1, threads) * 256;
         long[] batch = new long[Math.min(budget, size)];
         int[] places = new int[batch.length];
         int count = 0;

         while(this.readTo < size && count < batch.length) {
            int place = this.readTo++;
            long id = CoarseRings.plannedAt(place);
            if (id != 0L) {
               if (!this.written.add(id)) {
                  CoarseRings.readyAt(place);
                  ++this.accounted;
               } else if (this.alreadyThere(id)) {
                  CoarseRings.readyAt(place);
                  ++this.reused;
                  ++this.accounted;
               } else {
                  places[count] = place;
                  batch[count++] = id;
                  this.onLevel = WorldEngine.getLevel(id);
               }
            }
         }

         if (count == 0) {
            if (this.readTo >= size && this.accounted < size) {
               this.readTo = 0;
               this.accounted = 0;
            }

            this.report(0, size);
            return 0;
         } else {
            long startedAt = System.nanoTime();
            this.accounted += this.across(batch, places, count, threads, stopped);
            this.writeNanos += System.nanoTime() - startedAt;
            this.sections += (long)count;
            this.columns += 1024L * (long)count;
            this.report(count, size);
            return count;
         }
      }
   }

   private int across(long[] batch, int[] places, int count, int threads, BooleanSupplier stopped) {
      boolean[] wrote = new boolean[count];
      AtomicInteger next = new AtomicInteger();
      int wanted = Math.max(1, Math.min(threads, count));
      List<Thread> workers = new ArrayList(wanted);

      for(int i = 0; i < wanted; ++i) {
         Thread worker = new Thread(() -> {
            LadderWriter asChild = new LadderWriter(this.engine, this.terrain.minY(), this.terrain.maxY(), this.stats, true, this.waitForVoxy);
            LadderWriter mine = new LadderWriter(this.engine, this.terrain.minY(), this.terrain.maxY(), this.stats, false, this.waitForVoxy);

            int at;
            while(!stopped.getAsBoolean() && (at = next.getAndIncrement()) < count) {
               this.write(CoarseRings.rootable(batch[at]) ? mine : asChild, batch[at]);
               wrote[at] = true;
               CoarseRings.readyAt(places[at]);
            }

         }, "VoxySeedGen coarse #" + i);
         worker.setDaemon(true);
         worker.setPriority(1);
         workers.add(worker);
         worker.start();
      }

      for(Thread worker : workers) {
         try {
            worker.join();
         } catch (InterruptedException var13) {
            Thread.currentThread().interrupt();
            return 0;
         }
      }

      int done = 0;

      for(int at = 0; at < count; ++at) {
         if (wrote[at]) {
            ++done;
         } else {
            this.written.remove(batch[at]);
         }
      }

      return done;
   }

   private void write(LadderWriter ladder, long id) {
      int level = WorldEngine.getLevel(id);
      int blocks = CoarseLevels.sectionBlocks(level);
      int originX = WorldEngine.getX(id) * blocks;
      int originZ = WorldEngine.getZ(id) * blocks;

      try {
         this.waitForVoxy.run();
         ladder.beginTile(originX >> 4, originZ >> 4, 0L, level, level);
         this.terrain.buildTile(originX, originZ, blocks, 1 << level, PLAIN, ladder);
         ladder.endTile();
         ladder.endPass();
      } catch (LinkageError | RuntimeException var9) {
         VoxySeedGen.LOGGER.warn("Voxy SeedGen could not write the level {} section at {}, {}: {}", new Object[]{level, originX, originZ, var9.toString()});
      }

   }

   private void report(int justNow, int wantedTotal) {
      boolean finished = justNow == 0 && this.accounted >= wantedTotal;
      if (!finished || !this.said) {
         if (finished || System.nanoTime() >= this.reportAt) {
            this.reportAt = System.nanoTime() + 10000000000L;
            this.said = finished;
            double seconds = (double)this.writeNanos / 1.0E9D;
            VoxySeedGen.LOGGER.info("Voxy SeedGen coarse{}: {} of {} sections ({}%), on level {} of {}, {} already there, {} columns in {} s, {} columns/s", new Object[]{finished ? " done" : "", this.sections, wantedTotal, wantedTotal > 0 ? Math.round(100.0D * (double)(this.sections + this.reused) / (double)wantedTotal) : 100L, this.onLevel, 15, this.reused, this.columns, String.format("%.1f", seconds), seconds > 0.0D ? Math.round((double)this.columns / seconds) : 0L});
         }
      }
   }
}
