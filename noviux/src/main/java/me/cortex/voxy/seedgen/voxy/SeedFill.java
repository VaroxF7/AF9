package me.cortex.voxy.seedgen.voxy;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.other.Mapper;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import me.cortex.voxy.forge.ClientHooks;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.net.SeedSharing;
import me.cortex.voxy.seedgen.sample.BenchProfile;
import me.cortex.voxy.seedgen.terrain.RealChunkPipeline;
import me.cortex.voxy.seedgen.terrain.SeedTerrain;
import me.cortex.voxy.seedgen.terrain.TerrainSettings;
import me.cortex.voxy.seedgen.terrain.TileGenerator;
import me.cortex.voxy.seedgen.terrain.WorldBasis;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

public final class SeedFill {
   static final int TILE_CHUNKS = 8;
   private static final int TILE_BLOCKS = 128;
   private static final int REGION_TILES = 4;
   private static final int GROUP_TILES = 4;
   private static final double HALF_DIAGONAL = Math.sqrt(0.5D);
   private static final long REPORT_INTERVAL_NANOS = 2000000000L;
   private static final long FOLLOW_INTERVAL_MILLIS = 1000L;
   private static final long END_WAIT_MILLIS = 10000L;
   private static final int FOLLOW_TILE_LIMIT = 256;
   private static final int ASKED_TILE_LIMIT = 2048;
   private static final int FRONTIER_TILE_LIMIT = 2048;
   private static final long[] NO_TILES = new long[0];
   private static final int NEAR_CHUNKS = 64;
   private static final int TILE_BATCH = 16;
   private static final AtomicReference<SeedFill> RUNNING = new AtomicReference();
   private static final ThreadMXBean THREAD_TIMES = ManagementFactory.getThreadMXBean();
   private final Minecraft client;
   private final VoxyInstance voxy;
   private final WorldIdentifier world;
   private final ResourceKey<Level> dimension;
   private final int originChunkX;
   private final int originChunkZ;
   private volatile int centerChunkX;
   private volatile int centerChunkZ;
   private final int radius;
   private final int viewDistance;
   private final int threads;
   private final TerrainSettings settings;
   private final boolean detailByDistance;
   /** keep-up mode (fills what Voxy asks for and refines tiles as the player comes closer); a finished pregenerate switches it on too, so its tiles are re-scaled to the player's distance */
   private volatile boolean continuous;
   /** pregenerate mode (/voxy seedgen pregen N): a fixed circle of {@link #targetChunks} chunks, built from the seed only (never through the server's real chunks) */
   private final boolean pregen;
   private final long targetChunks;
   /** squared radius, in chunks, of the pregenerate circle (chunks with dx*dx+dz*dz up to this are inside); the circle's area is {@link #targetChunks} */
   private final double circleRadiusSquared;
   /** the settings the seed builds far tiles with (see the constructor) */
   private final me.cortex.voxy.seedgen.terrain.TerrainSettings seedSettings;
   private final boolean exactMip;
   private final WrittenTiles written;
   private final FillProgress.Held progress;
   private final Map<Long, Integer> demanded = new ConcurrentHashMap();
   private volatile long filledAround = Long.MIN_VALUE;
   private final FillStats stats = new FillStats();
   private volatile Thread coordinator;
   private volatile boolean stopRequested;
   /** set when the host's world got shared while this fill built from the server's real chunks: the fill restarts building from the seed */
   private volatile boolean restartWithoutServer;
   private volatile boolean nearFieldQuiet;
   private volatile boolean sweptCircle;
   private volatile boolean announce = true;
   private final boolean debug;
   private volatile Throwable failure;
   private volatile long startedAt;
   private volatile int plannedTiles;
   private int fpsAverage;
   private int fpsWorst;
   private long seed;
   private int saidRadius = -1;
   private volatile ServerLevel realServerLevel;
   private volatile RealChunkPipeline realPipeline;

   private SeedFill(Minecraft client, VoxyInstance voxy, WorldIdentifier world, ResourceKey<Level> dimension, int centerChunkX, int centerChunkZ, int radius, int viewDistance, int threads, VoxySeedGenConfig config, long pregenChunks) {
      this.client = client;
      this.voxy = voxy;
      this.world = world;
      this.dimension = dimension;
      this.originChunkX = centerChunkX;
      this.originChunkZ = centerChunkZ;
      this.centerChunkX = centerChunkX;
      this.centerChunkZ = centerChunkZ;
      this.radius = radius;
      this.viewDistance = viewDistance;
      this.threads = threads;
      this.settings = config.terrainSettings();
      this.pregen = pregenChunks > 0L;
      this.targetChunks = pregenChunks;
      this.circleRadiusSquared = pregenChunks > 0L ? circleRadiusSquaredFor(pregenChunks) : 0.0D;
      boolean realChunks = !this.pregen && SeedSource.canRunRealChunks(dimension);
      // far tiles of a singleplayer fill come from the seed: trees and ground plants there are drawn from a statistical rule, not the real feature passes, so they
      // stand where the real ones do not. By default the far ground stays bare of them (exact terrain, no invented vegetation); hybridFarTrees draws them anyway.
      this.seedSettings = realChunks && !config.hybridFarTrees
              ? new me.cortex.voxy.seedgen.terrain.TerrainSettings(this.settings.structures(), false, this.settings.waterFeatures(), false) : this.settings;
      this.detailByDistance = config.detailByDistance;
      this.continuous = config.continuous && !this.pregen;
      this.exactMip = config.exactMip;
      this.debug = config.debug;
      // "lod-v2": strided columns sample trees and structures over their whole area; fills saved before that keep thin LODs, so they are redone
      // near tiles come from real chunks, far ones from the seed: the key changes with every rule that decides what a saved far tile holds
      String settingsKey = realChunks
              ? (this.settings + (config.exactMip ? "|hybrid-v2-exact" : "|hybrid-v2") + (config.hybridFarTrees ? "" : "|far-bare"))
              : (this.settings + (config.exactMip ? "|lod-v3-exact" : "|lod-v2"));
      // a pregenerate circle marks its edge tiles as written although only part of them is built: another size starts its own record
      // tiles with the exact decoration hold other blocks than the statistical ones: they are redone when it is switched
      if (config.exactDecoration) settingsKey += "|exact-dec";
      if (this.pregen) settingsKey += "|pregen-" + pregenChunks;
      this.progress = FillProgress.resume(new FillProgress.Key(String.valueOf(world), dimension.location().toString(), settingsKey, this.detailByDistance, this.continuous, this.continuous ? 0 : centerChunkX, this.continuous ? 0 : centerChunkZ));
      this.written = this.progress.written;
      this.sweptCircle = this.progress.swept >= radius;
   }

   public static Component start(int radius, int threads) {
      return start(radius, threads, true);
   }

   public static Component start(int radius, int threads, boolean announce) {
      return start(radius, threads, announce, 0L);
   }

   /**
    * Pregenerates a circle of {@code chunks} chunks around the player (the total number, not a distance): far terrain is built from the seed only (surface, water,
    * trees, structures; no caves below the surface and no real chunk generation), written to the LOD store as fast as the machine allows. Real chunks, with their
    * caves, are still generated the normal way when the player gets there.
    */
   public static Component pregen(long chunks, int threads) {
      long clamped = Math.max(MIN_PREGEN_CHUNKS, Math.min(MAX_PREGEN_CHUNKS, chunks));
      return start(radiusFor(clamped), threads, true, clamped);
   }

   /** the circle's radius in chunks, rounded up, for a circle of this many chunks */
   public static int radiusFor(long chunks) {
      return (int)Math.ceil(Math.sqrt(circleRadiusSquaredFor(chunks)));
   }

   /** radius squared (in chunks) of the circle that holds {@code chunks} chunks: area = pi * r^2 */
   public static double circleRadiusSquaredFor(long chunks) {
      return (double)chunks / Math.PI;
   }

   /** whether the chunk {@code dx}, {@code dz} chunks from the circle's middle chunk is inside a circle of {@code chunks} chunks */
   public static boolean insideCircle(long chunks, int dx, int dz) {
      return (double)((long)dx * (long)dx + (long)dz * (long)dz) <= circleRadiusSquaredFor(chunks);
   }

   static final long MIN_PREGEN_CHUNKS = 64L;
   static final long MAX_PREGEN_CHUNKS = 400000000L;

   private static Component start(int radius, int threads, boolean announce, long pregenChunks) {
      Minecraft client = Minecraft.getInstance();
      if (client.level != null && client.player != null) {
         // far tiles are built from the seed even next to real chunks, so altered worldgen matters here too
         String altered = SeedSource.usesNovigen(client.level) ? null : alteringMods();
         if (altered != null && !VoxySeedGenConfig.get().allowAlteredWorldgen) {
            return error("This pack changes world generation in code (" + altered + "), which SeedGen cannot reproduce from the seed (it would build wrong heights and biomes and overwrite real LODs). Not started. To run it anyway: /voxy seedgen allowmods");
         }
         if (!SeedSource.canBuild(client.level.dimension())) {
            return error("Noviux SeedGen does not know the seed of this world. In single player it is read from the world's level.dat; otherwise type it with: /voxy seedgen seed <seed>");
         } else {
            VoxyInstance voxy = VoxyCommon.getInstance();
            if (voxy != null && voxy.isRunning()) {
               WorldIdentifier world = WorldIdentifier.of(client.level);
               if (world != null && voxy.isIngestEnabled(world)) {
                  SeedFill fill = new SeedFill(client, voxy, world, client.level.dimension(), client.player.getBlockX() >> 4, client.player.getBlockZ() >> 4, radius, client.options.getEffectiveRenderDistance(), threads, VoxySeedGenConfig.get(), pregenChunks);
                  fill.announce = announce;
                  SeedFill previous = (SeedFill)RUNNING.getAndSet(fill);
                  if (previous != null) {
                     previous.stopRequested = true;
                  }

                  Thread coordinator = new Thread(() -> {
                     if (previous != null) {
                        previous.awaitEnd();
                     }

                     fill.run();
                  }, "VoxySeedGen fill");
                  coordinator.setDaemon(true);
                  fill.coordinator = coordinator;
                  coordinator.start();
                  String after = previous == null ? "." : ", after stopping the one already running.";
                  if (pregenChunks > 0L) {
                     return Component.literal(String.format(Locale.ROOT, "Pregenerating %,d chunks in a circle around you (radius %,d chunks, %,d blocks) from the seed, surface only, with %d threads%s Caves come when you get there. /voxy seedgen status shows the progress, /voxy seedgen stop ends it.", pregenChunks, radius, (long)radius * 16L, threads, after));
                  }
                  return Component.literal("Filling " + radius + " chunks around you with " + threads + " threads" + after);
               } else {
                  return error("Voxy isn't taking in terrain right now.");
               }
            } else {
               return error("Voxy isn't running in this world.");
            }
         }
      } else {
         return error("Join a world first.");
      }
   }

   /** mods that change terrain or biome placement through code, not data: SeedGen only knows vanilla and data-driven worldgen */
   private static String alteringMods() {
      StringBuilder found = new StringBuilder();
      for (String id : new String[]{"terrablender", "tectonic", "regions_unexplored", "william_wythers_overhauled_overworld", "biolith"}) {
         if (net.minecraftforge.fml.ModList.get().isLoaded(id)) {
            if (found.length() > 0) found.append(", ");
            found.append(id);
         }
      }
      return found.length() == 0 ? null : found.toString();
   }


   public static boolean stop() {
      AutoFill.userStopped();
      VoxySeedGenConfig config = VoxySeedGenConfig.get();
      if (config.continuous) {
         config.continuous = false;
         config.save();
      }

      return endFill();
   }

   public static boolean stopForWorldClosing() {
      return endFill();
   }

   /** progress for the HUD indicator: {chunks done, chunks planned for this pass}, null when no fill exists */
   public static long[] hudProgress() {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill == null) {
         return null;
      } else {
         return new long[]{fill.stats.tiles.sum() * 8L * 8L, (long)fill.plannedTiles * 8L * 8L};
      }
   }

   public static boolean stillWorking() {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill == null) {
         return false;
      } else {
         Thread running = fill.coordinator;
         return running != null && running.isAlive();
      }
   }

   private static boolean endFill() {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill == null) {
         return false;
      } else {
         fill.stopRequested = true;
         return true;
      }
   }

   public static boolean coveredItsCircle() {
      SeedFill fill = (SeedFill)RUNNING.get();
      return fill == null || fill.stopRequested || fill.sweptCircle;
   }

   public static boolean readyToSubdivide(long position) {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill != null && !fill.stopRequested && fill.failure == null && fill.detailByDistance) {
         if (fill.client.level != null && fill.client.level.dimension().equals(fill.dimension)) {
            int level = WorldEngine.getLevel(position);
            if (level >= 1 && level <= 15) {
               int blocks = 32 << level;
               int across = Math.max(1, blocks / 128);
               int firstTileX = Math.floorDiv(WorldEngine.getX(position) * blocks, 128);
               int firstTileZ = Math.floorDiv(WorldEngine.getZ(position) * blocks, 128);

               for(int offsetX = 0; offsetX < across; ++offsetX) {
                  for(int offsetZ = 0; offsetZ < across; ++offsetZ) {
                     int tileX = firstTileX + offsetX;
                     int tileZ = firstTileZ + offsetZ;
                     if (!fill.outsideRadius(tileX, tileZ) && fill.written.levelOf(tileX, tileZ, -1) >= level) {
                        return false;
                     }
                  }
               }

               return true;
            } else {
               return true;
            }
         } else {
            return true;
         }
      } else {
         return true;
      }
   }

   public static boolean runningIn(ResourceKey<Level> dimension) {
      SeedFill fill = (SeedFill)RUNNING.get();
      return fill != null && !fill.stopRequested && fill.dimension.equals(dimension);
   }

   public static Component status() {
      SeedFill fill = (SeedFill)RUNNING.get();
      return Component.literal(fill == null ? "No fill is running." : fill.progressLine());
   }

   private void run() {
      WorldEngine engine = null;

      try {
         try {
            ServerLevel sl = SeedSource.serverLevelFor(this.dimension);
            TileGenerator terrain = SeedSource.terrainFor(this.dimension);

            if (terrain == null) {
               this.tell(error("Can't build " + String.valueOf(this.dimension.location()) + " from its seed." + (SeedSource.lastError != null ? " (" + SeedSource.lastError + ")" : "")));
               return;
            }

            if (sl != null && !this.pregen) {
               this.realServerLevel = sl;
               this.realPipeline = new RealChunkPipeline(sl, this.threads, () -> this.stopRequested);
            }

            engine = this.voxy.getOrCreate(this.world, true);
            if (engine == null) {
               this.tell(error("Voxy has no storage open for this world."));
               return;
            }

            this.registerBiomes(engine);
            long[] tiles = this.sweptCircle ? NO_TILES : this.tileOrder();
            this.plannedTiles = tiles.length;
            this.startedAt = System.nanoTime();
            this.seed = sl != null ? sl.getSeed() : terrain.seed();
            String modeDesc = this.realPipeline != null
                    ? "hybrid: real 1:1 chunks within " + this.realRadiusChunks() + " chunks, then " + (this.detailByDistance ? "Voxy's levels from the seed" : "block detail from the seed")
                    : (this.detailByDistance ? "Voxy's levels (block detail to " + Math.round(LodLevels.reachOf(0)) + " blocks)" : "block detail everywhere");
            VoxySeedGen.LOGGER.info("Voxy SeedGen fill started in {} of seed {}: radius {} {} chunk {}, {}, {} tiles, {} threads, received chunks left to real chunks (view distance {}), full detail within {}, {}", new Object[]{this.dimension.location(), this.seed, this.radius, this.continuous ? "kept up around you, from" : "around", this.centerChunkX, this.centerChunkZ, tiles.length, this.threads, this.viewDistance, modeDesc, this.settings});
            if (this.sweptCircle) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen is taking up what was already filled in {}: its circle was walked to {} chunks, so this goes straight to keeping up", this.dimension.location(), this.progress.swept);
            }

            double drawnTo = LodLevels.renderReach();
            if (this.announce && drawnTo > 0.0D && (double)this.radius * 16.0D > drawnTo) {
               this.tell(Component.literal("Voxy draws " + Math.round(drawnTo / 16.0D) + " chunks of this. The rest is stored until the render distance is raised.").withStyle(ChatFormatting.GRAY));
            }

            BenchProfile.Session profile = BenchProfile.forFill();
            if (!this.sweptCircle) {
               this.runPass(terrain, engine, tiles, false);
               this.sweptCircle = true;
            }

            if (!this.stopRequested && this.failure == null) {
               this.progress.swept = Math.max(this.progress.swept, this.radius);
            }

            String summary = this.summaryLine();
            VoxySeedGen.LOGGER.info(summary);
            BenchProfile.reportFill(profile);
            if (this.failure != null) {
               this.tell(error("The fill failed: " + String.valueOf(this.failure) + ". Details are in the log."));
            } else if (this.announce && (this.debug || this.pregen)) {
               this.tell(Component.literal(this.pregen && !this.stopRequested ? String.format(Locale.ROOT, "Pregeneration done: %,d chunks in %.0f s. The details are in the log.", this.targetChunks, (double)(System.nanoTime() - this.startedAt) / 1.0E9D) : summary));
            }

            if (this.pregen && this.detailByDistance && this.failure == null && !this.stopRequested) {
               // the circle was built with the detail the player's spot had when it started; from here on tiles must get finer as the player comes closer (and
               // Voxy's requests are answered), inside the circle. Without this loop the pregenerated far tiles stayed coarse right next to the player.
               this.continuous = true;
               this.keepUp(terrain, engine);
               return;
            }
            if (!this.pregen && (this.detailByDistance || this.continuous) && this.failure == null && !this.stopRequested) {
               this.keepUp(terrain, engine);
               return;
            }
         } catch (Throwable var13) {
            VoxySeedGen.LOGGER.error("Voxy SeedGen fill failed", var13);
            this.tell(error("The fill failed: " + String.valueOf(var13) + ". Details are in the log."));
         }

      } finally {
         if (this.realPipeline != null) {
            try {
               this.realPipeline.close();
            } catch (Throwable ignored) {
            }
            this.realPipeline = null;
         }
         this.realServerLevel = null;

         if (engine != null) {
            engine.releaseRef();
         }

         RUNNING.compareAndSet(this, null);
         if (this.restartWithoutServer) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen: other players are in this world now, the fill continues from the seed instead of the server's real chunks");
            int radius = this.radius, threads = this.threads;
            boolean announce = this.announce;
            this.client.execute(() -> this.tell(start(radius, threads, announce)));
         }
      }
   }

   private void registerBiomes(WorldEngine engine) {
      if (this.client.level != null) {
         try {
            Mapper mapper = engine.getMapper();
            this.client.level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(mapper::getIdForBiome);
         } catch (RuntimeException var3) {
            VoxySeedGen.LOGGER.warn("Could not give Voxy an id for every biome up front", var3);
         }

      }
   }

   private void awaitEnd() {
      Thread running = this.coordinator;
      if (running != null) {
         try {
            running.join(10000L);
         } catch (InterruptedException var3) {
            Thread.currentThread().interrupt();
         }

      }
   }

   private void runPass(TileGenerator terrain, WorldEngine engine, long[] tiles, boolean refining) throws InterruptedException {
      AtomicInteger next = new AtomicInteger();
      List<Thread> workers = new ArrayList();
      int batch = tiles.length >= this.threads * 16 ? 16 : Math.max(1, (tiles.length + this.threads - 1) / this.threads);
      int wanted = Mth.clamp((tiles.length + batch - 1) / batch, 1, this.threads);

      for(int i = 0; i < wanted; ++i) {
         Thread worker = new Thread(() -> this.work(terrain, engine, tiles, next, batch, refining), "VoxySeedGen worker #" + i);
         worker.setDaemon(true);
         worker.setPriority(1);
         workers.add(worker);
         worker.start();
      }

      long reportAt = System.nanoTime() + 2000000000L;
      long logAt = 0L;
      long fpsTotal = 0L;
      int fpsReadings = 0;
      int fpsLowest = Integer.MAX_VALUE;

      while(workers.stream().anyMatch(Thread::isAlive)) {
         Thread.sleep(20L);
         int fps = this.client.getFps();
         fpsTotal += (long)fps;
         ++fpsReadings;
         fpsLowest = Math.min(fpsLowest, fps);
         if (System.nanoTime() >= reportAt) {
            reportAt += this.debug || this.pregen ? 2000000000L : 15000000000L;
            if (this.debug || this.pregen) {
               this.tell(Component.literal(this.progressLine()).withStyle(ChatFormatting.GRAY), true);
            }
            if (this.debug || !this.pregen || System.nanoTime() >= logAt) {
               logAt = System.nanoTime() + 15000000000L;
               VoxySeedGen.LOGGER.info("{} (stage times are summed over all worker threads: generate+light {} s, voxel write {} s, waiting for Voxy {} s)", this.progressLine(), this.stats.fillNanos.sum() / 1000000000L, this.stats.writeNanos.sum() / 1000000000L, this.stats.waitNanos.sum() / 1000000000L);
            }
         }
      }

      this.fpsAverage = fpsReadings == 0 ? 0 : (int)(fpsTotal / (long)fpsReadings);
      this.fpsWorst = fpsReadings == 0 ? 0 : fpsLowest;
   }

   /**
    * The fill runs flat out on every worker, and each tile it builds is a full chunk generation (features, trees, rivers of other mods, lighting) that
    * competes with the chunks the player is waiting for: the integrated server fell tens of seconds behind ("Can't keep up" 35 to 43 s) while the
    * fill ran. So a worker waits (up to 1.5 s per tile, so the fill never stops for good) while the game is generating or loading real chunks.
    *
    * <p>The main thread's backlog and tick time alone missed the common case: a player flying into new terrain. The server thread then sits in
    * getChunk waiting for the chunk (no backlog, and the tick only looks slow afterwards) while the real generation runs on Minecraft's worldgen
    * workers, the background executor, which the fill was out-competing (a spark profile: 9% of the server thread blocked on chunks the player had
    * moved into, the fill busy on all its threads at the same time). Work queued on or running in that executor is real chunks being made, so the
    * fill now waits for it as well, also when it builds tiles without the server's pipeline.
    */
   private void yieldToRealChunks(ServerLevel level) {
      if (level != null && !this.restartWithoutServer && SeedSource.hostingOthers()) {
         // the world was opened to other players: stop building through its server (see SeedSource.serverLevelFor) and start over from the seed
         this.restartWithoutServer = true;
         this.stopRequested = true;
         return;
      }
      try {
         int waited = 0;
         while(!this.stopRequested && waited < 30) {
            boolean serverBusy = false;
            if (level != null) {
               int pending = level.getChunkSource().getPendingTasksCount();
               float tickMs = level.getServer().getAverageTickTime();
               serverBusy = pending > 12 || tickMs > 55.0F;
            }
            if (!serverBusy && !realWorldgenBusy()) {
               return;
            }
            Thread.sleep(50L);
            ++waited;
         }
      } catch (InterruptedException var5) {
         Thread.currentThread().interrupt();
      }
   }

   /** True while Minecraft's worldgen executor (where the real chunks are generated and loaded) has work queued or running. Thread-safe reads. */
   private static boolean realWorldgenBusy() {
      if (Util.backgroundExecutor() instanceof ForkJoinPool pool) {
         return pool.getActiveThreadCount() > 0 || pool.hasQueuedSubmissions() || pool.getQueuedTaskCount() > 0L;
      }
      return false;
   }

   private void work(TileGenerator terrain, WorldEngine engine, long[] tiles, AtomicInteger next, int batch, boolean refining) {
      RealChunkPipeline pipeline = this.realPipeline;
      ServerLevel serverLevel = this.realServerLevel;
      boolean realAvailable = pipeline != null && serverLevel != null;
      // hybrid: real chunks only close to the player (exact, but 50-100 ms of CPU per chunk), the seed-based LOD ladder everywhere further out
      long realRadiusSquared = (long)this.realRadiusChunks() * (long)this.realRadiusChunks();

      VoxyChunkWriter writer = new VoxyChunkWriter(engine, terrain.minY(), terrain.maxY(), this::waitForVoxy, this.stats);
      LadderWriter ladder = new LadderWriter(engine, terrain.minY(), terrain.maxY(), this.stats, true, this::waitForVoxy);

      try {
         int from;
         try {
            while(!this.stopRequested && (from = next.getAndAdd(batch)) < tiles.length) {
               int to = Math.min(from + batch, tiles.length);

               for(int index = from; index < to && !this.stopRequested; ++index) {
                  this.yieldToRealChunks(serverLevel);
                  long tile = tiles[index];
                  int tileX = (int)(tile >> 32);
                  int tileZ = (int)tile;
                  int chunkX = tileX * 8;
                  int chunkZ = tileZ * 8;
                  boolean useReal = realAvailable && this.nearSquared(chunkX, chunkZ, 8) <= realRadiusSquared;
                  int checkMinY = useReal ? serverLevel.getMinBuildHeight() : terrain.minY();
                  int checkMaxY = useReal ? serverLevel.getMaxBuildHeight() - 1 : terrain.maxY();
                  int finest = useReal ? 0 : (this.detailByDistance ? this.finestLevelFor(chunkX, chunkZ) : 0);
                  Integer wanted = (Integer)this.demanded.get(tile);
                  if (!useReal && wanted != null) {
                     finest = Math.min(finest, wanted);
                  }

                  int coarsest = this.written.holds(tileX, tileZ) ? this.written.levelOf(tileX, tileZ, 4) - 1 : 4;
                  if (coarsest < finest) {
                     this.stats.passNothingOwed.increment();
                  } else {
                     long tileStartedAt = System.nanoTime();
                     long inView = this.chunksReceived(chunkX, chunkZ);
                     long skipped = ExistingChunks.find(engine, tileX, tileZ, checkMinY, checkMaxY, inView);
                     this.stats.chunksSkipped.add((long)Long.bitCount(inView));
                     this.stats.chunksKept.add((long)Long.bitCount(skipped & ~inView));
                     // a pregenerate circle builds exactly its chunks: the edge tiles' chunks outside it are left out
                     skipped |= this.outsideCircle(tileX, tileZ);
                     int built = 64 - Long.bitCount(skipped);
                     if (built > 0) {
                        boolean wrote = useReal
                                ? RealChunkVoxelizer.writeTile(pipeline, serverLevel, engine, this.stats, this::waitForVoxy, tileX, tileZ, skipped)
                                : this.writeTile(terrain, tileX, tileZ, skipped, built, finest, coarsest, writer, ladder);
                        if (!wrote) {
                           this.stats.voidTiles.increment();
                        }
                        long arrived = this.chunksReceived(chunkX, chunkZ) & ~skipped;
                        if (arrived != 0L) {
                           ClientHooks.recordAgain(chunkX, chunkZ, arrived);
                        }
                     }

                     if (built > 0) {
                        int at = Mth.clamp(finest, 0, 4);
                        this.stats.passLevels[at].increment();
                        long away = this.nearSquared(chunkX, chunkZ, 8);
                        if (away <= 4096L) {
                           this.stats.passNear.increment();
                        }

                        this.stats.passFurthestAt[at].accumulate(away);
                        if (wanted != null) {
                           this.stats.passFromRequest.increment();
                        }
                     } else {
                        this.stats.passNothingBuilt.increment();
                     }

                     this.written.wrote(tileX, tileZ, finest);
                     this.stats.tileNanos.add(System.nanoTime() - tileStartedAt);
                     this.stats.tiles.increment();
                  }
               }

               ladder.endPass();
            }
         } catch (CancellationException ignored) {
            // Normal exit when stopRequested is set during world closing or /voxy seedgen stop.
         } catch (Throwable var34) {
            if (this.failure == null) {
               this.failure = var34;
            }

            this.stopRequested = true;
            VoxySeedGen.LOGGER.error("Voxy SeedGen fill worker failed", var34);
         }
      } finally {
         ladder.endPass();
         if (THREAD_TIMES.isCurrentThreadCpuTimeSupported()) {
            this.stats.cpuNanos.add(THREAD_TIMES.getCurrentThreadCpuTime());
         }

      }

   }

   private boolean writeTile(TileGenerator terrain, int tileX, int tileZ, long skipped, int built, int finest, int coarsest, VoxyChunkWriter writer, LadderWriter ladder) {
      int originX = tileX * 128;
      int originZ = tileZ * 128;
      int chunkX = tileX * 8;
      int chunkZ = tileZ * 8;
      if (finest == 0) {
         writer.beginTile(chunkX, chunkZ, skipped);
         boolean anything = terrain.buildTile(originX, originZ, 128, 1, this.seedSettings, writer);
         this.stats.columns.add(columnsIn(built, 1));
         return anything;
      } else if (this.exactMip) {
         // every level-0 column is built and mipped by Voxy's own section mipper, so the coarse levels are exactly what real chunks give; only levels finest..4 are stored
         this.waitForVoxy();
         ladder.beginTile(chunkX, chunkZ, skipped, finest, coarsest);
         writer.beginTile(chunkX, chunkZ, skipped, ladder, finest);
         boolean anything = terrain.buildTile(originX, originZ, 128, 1, this.seedSettings, writer);
         ladder.endTile();
         this.stats.columns.add(columnsIn(built, 1));
         return anything;
      } else {
         this.waitForVoxy();
         ladder.beginTile(chunkX, chunkZ, skipped, finest, coarsest);
         boolean anything = terrain.buildTile(originX, originZ, 128, ladder.stride(), this.seedSettings, ladder);
         ladder.endTile();
         this.stats.columns.add(columnsIn(built, ladder.stride()));
         return anything;
      }
   }

   private static long columnsIn(int chunks, int stride) {
      if (stride <= 16) {
         int perSide = 16 / stride;
         return (long)chunks * (long)perSide * (long)perSide;
      } else {
         long perColumn = (long)(stride / 16) * (long)(stride / 16);
         return Math.max(1L, (long)chunks / perColumn);
      }
   }

   /** real chunks (through the integrated server) are only built this close to the player; further out the seed builds the LODs, which is ~100x cheaper */
   private int realRadiusChunks() {
      return Mth.clamp(this.viewDistance + 8, 16, 40);
   }

   private int finestLevelFor(int chunkX, int chunkZ) {
      int finest = 4;

      for(int level = 3; level >= 0; finest = level--) {
         int parentBlocks = 32 << level + 1;
         double focal = ViewDetail.focalFor(parentMiddleOf(chunkX << 4, parentBlocks), parentMiddleOf(chunkZ << 4, parentBlocks), (double)parentBlocks * HALF_DIAGONAL);
         if (LodLevels.levelAt(this.blocksToParentOf(chunkX, chunkZ, parentBlocks), focal) > level) {
            break;
         }
      }

      return finest;
   }

   private static double parentMiddleOf(int blocks, int parentBlocks) {
      return (double)Math.floorDiv(blocks, parentBlocks) * (double)parentBlocks + (double)parentBlocks / 2.0D;
   }

   private double blocksToParentOf(int chunkX, int chunkZ, int parentBlocks) {
      int minX = Math.floorDiv(chunkX << 4, parentBlocks) * parentBlocks;
      int minZ = Math.floorDiv(chunkZ << 4, parentBlocks) * parentBlocks;
      int playerX = this.centerChunkX << 4;
      int playerZ = this.centerChunkZ << 4;
      double awayX = (double)Math.max(0, Math.max(minX - playerX, playerX - (minX + parentBlocks - 1)));
      double awayZ = (double)Math.max(0, Math.max(minZ - playerZ, playerZ - (minZ + parentBlocks - 1)));
      return Math.sqrt(awayX * awayX + awayZ * awayZ);
   }

   private void waitForVoxy() {
      if (!this.stopRequested && !this.voxy.savingServiceRateLimiter.getAsBoolean()) {
         long waitingSince = System.nanoTime();

         try {
            while(!this.stopRequested && !this.voxy.savingServiceRateLimiter.getAsBoolean()) {
               Thread.sleep(5L);
            }
         } catch (InterruptedException var7) {
            Thread.currentThread().interrupt();
         } finally {
            this.stats.waitNanos.add(System.nanoTime() - waitingSince);
         }

      }
   }

   private void keepUp(TileGenerator terrain, WorldEngine engine) throws InterruptedException {
      if (this.announce && this.continuous && !this.pregen) {
         this.tell(Component.literal("Keeping up from here. /voxyseedgen stop ends it.").withStyle(ChatFormatting.GRAY));
      }

      CoarseFill coarse = new CoarseFill(terrain, engine, this.stats, this::waitForVoxy);
      Thread rings = this.pregen ? null : this.startRings(coarse);//a pregenerate circle has no extended rings

      try {
         this.keepUpInner(terrain, engine);
      } finally {
         if (rings != null) {
            rings.interrupt();
            rings.join(2000L);
         }
      }

   }

   private Thread startRings(CoarseFill coarse) {
      Thread rings = new Thread(() -> {
         try {
            while(!this.stopRequested && this.client.level != null) {
               int share = this.nearFieldQuiet ? this.threads : Math.max(1, this.threads / 2);
               if (coarse.writeSome(share, () -> this.stopRequested) == 0) {
                  Thread.sleep(250L);
               }
            }
         } catch (InterruptedException var3) {
            Thread.currentThread().interrupt();
         } catch (LinkageError | RuntimeException var4) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen stopped writing the extended rings", var4);
         }

      }, "VoxySeedGen rings");
      rings.setDaemon(true);
      rings.setPriority(1);
      rings.start();
      return rings;
   }

   private void keepUpInner(TileGenerator terrain, WorldEngine engine) throws InterruptedException {
      long filled = 0L;
      this.nearFieldQuiet = false;

      while(!this.stopRequested && this.failure == null && this.client.level != null && engine.isLive()) {
         if (this.client.player != null && this.client.level.dimension().equals(this.dimension)) {
            if (this.continuous) {
               this.centerChunkX = this.client.player.getBlockX() >> 4;
               this.centerChunkZ = this.client.player.getBlockZ() >> 4;
            }

            this.stats.beginPass();
            long[] tiles = this.continuous ? this.tilesAskedFor() : NO_TILES;
            String what = "Voxy asked for";
            boolean refining = true;
            if (tiles.length == 0) {
               this.demanded.clear();
               tiles = this.tilesUnwritten();
               what = "of new ground";
               refining = false;
            }

            if (tiles.length == 0 && this.detailByDistance && this.continuous) {
               tiles = this.tilesNeedingDetail();
               what = "coming closer";
               refining = true;
            }

            if (tiles.length == 0) {
               if (!this.continuous) {
                  this.nearFieldQuiet = true;
                  return;
               }

               this.nearFieldQuiet = true;
               Thread.sleep(1000L);
            } else {
               this.nearFieldQuiet = false;
               long startedPass = System.nanoTime();
               this.runPass(terrain, engine, tiles, refining);
               filled += (long)tiles.length;
               if (this.debug) {
                  VoxySeedGen.LOGGER.info("Voxy SeedGen filled {} tiles {} in {} ms, {} so far [{}]", new Object[]{tiles.length, what, (System.nanoTime() - startedPass) / 1000000L, filled, this.stats.passReport()});
               }
            }
         } else {
            DetailRequests.forget();
            Thread.sleep(1000L);
         }
      }

   }

   private long[] tilesAskedFor() {
      long[] positions = DetailRequests.drain();
      if (positions.length == 0) {
         return NO_TILES;
      } else {
         this.demanded.clear();
         long[] tiles = new long[2064];
         int count = 0;

         for(long position : this.nearestFirst(positions)) {
            if (count >= 2048) {
               break;
            }

            count = this.addAsked(position, tiles, count);
         }

         return Arrays.copyOf(tiles, count);
      }
   }

   private int addAsked(long position, long[] tiles, int count) {
      int level = WorldEngine.getLevel(position);
      if (level > 0 && level <= 4) {
         int wanted = level - 1;
         int blocks = 32 << level;
         int across = Math.max(1, blocks / 128);
         int firstTileX = Math.floorDiv(WorldEngine.getX(position) * blocks, 128);
         int firstTileZ = Math.floorDiv(WorldEngine.getZ(position) * blocks, 128);

         for(int offsetX = 0; offsetX < across; ++offsetX) {
            for(int offsetZ = 0; offsetZ < across; ++offsetZ) {
               int tileX = firstTileX + offsetX;
               int tileZ = firstTileZ + offsetZ;
               if (this.outsideRadius(tileX, tileZ)) {
                  this.stats.askedOutside.increment();
               } else {
                  long tile = packTile(tileX, tileZ);
                  if (this.written.levelOf(tileX, tileZ, 4) <= wanted) {
                     this.stats.askedHeld.increment();
                  } else {
                     this.stats.askedQueued.increment();
                     Integer already = (Integer)this.demanded.putIfAbsent(tile, wanted);
                     if (already == null) {
                        tiles[count++] = tile;
                     } else if (wanted < already) {
                        this.demanded.put(tile, wanted);
                     }
                  }
               }
            }
         }

         return count;
      } else {
         return count;
      }
   }

   private long[] nearestFirst(long[] positions) {
      long[] byDistance = new long[positions.length];

      for(int i = 0; i < positions.length; ++i) {
         long position = positions[i];
         int blocks = 32 << Mth.clamp(WorldEngine.getLevel(position), 0, 4);
         int chunks = Math.max(1, blocks >> 4);
         long away = this.nearSquared(WorldEngine.getX(position) * chunks, WorldEngine.getZ(position) * chunks, chunks);
         byDistance[i] = Math.min(away, 1099511627775L) << 23 | (long)i;
      }

      Arrays.sort(byDistance);
      long[] sorted = new long[positions.length];

      for(int i = 0; i < byDistance.length; ++i) {
         sorted[i] = positions[(int)(byDistance[i] & 8388607L)];
      }

      return sorted;
   }

   private long[] tilesUnwritten() {
      if (this.filledAround == packTile(this.centerChunkX, this.centerChunkZ)) {
         return NO_TILES;
      } else {
         int groupChunks = 32;
         int reachGroups = this.tileRadius() / groupChunks + 1;
         int centreGroupX = Math.floorDiv(this.centerChunkX, groupChunks);
         int centreGroupZ = Math.floorDiv(this.centerChunkZ, groupChunks);
         long[] tiles = new long[16 * 1024];
         int count = 0;
         int enough = -1;

         // Square rings of groups are only used to collect candidates; the pass itself is ordered by real
         // distance below, so the fill grows as a circle around the player. One extra ring is collected after
         // the cap is reached so the cut-off edge is round too, not the corner of a square.
         for(int ring = 0; ring <= reachGroups; ++ring) {
            if (enough >= 0 && ring > enough + 1) {
               break;
            }
            for(int dx = -ring; dx <= ring; ++dx) {
               for(int dz = -ring; dz <= ring; ++dz) {
                  if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                     if (count + 16 > tiles.length) {
                        tiles = Arrays.copyOf(tiles, tiles.length * 2);
                     }
                     count = this.addUnwritten(centreGroupX + dx, centreGroupZ + dz, tiles, count);
                  }
               }
            }
            if (enough < 0 && count >= 2048) {
               enough = ring;
            }
         }

         if (count == 0) {
            this.filledAround = packTile(this.centerChunkX, this.centerChunkZ);
         }

         return this.nearestTiles(tiles, count, 2048);
      }
   }

   private int addUnwritten(int groupX, int groupZ, long[] tiles, int count) {
      if (this.written.patchFull(groupX * 4, groupZ * 4)) {
         return count;
      } else {
         for(int offsetX = 0; offsetX < 4; ++offsetX) {
            for(int offsetZ = 0; offsetZ < 4; ++offsetZ) {
               int tileX = groupX * 4 + offsetX;
               int tileZ = groupZ * 4 + offsetZ;
               long tile = packTile(tileX, tileZ);
               if (!this.outsideRadius(tileX, tileZ) && !this.written.holds(tileX, tileZ)) {
                  tiles[count++] = tile;
               }
            }
         }

         return count;
      }
   }

   private int tileRadius() {
      if (this.pregen) {
         // the whole circle is built, not just what Voxy draws now: the rest waits in the store for a larger render distance
         return Math.min(this.radius, (int)((Math.sqrt(8388608.0D) - 1.0D) / 2.0D) * 8);
      }
      int drawn = (int)Math.ceil(RenderReach.voxyRingBlocks() / 16.0D);
      int wanted = Math.max(8, Math.min(this.radius, drawn));
      int most = (int)((Math.sqrt(8388608.0D) - 1.0D) / 2.0D) * 8;
      int settled = Math.min(wanted, most);
      if (settled != this.saidRadius) {
         this.saidRadius = settled;
         VoxySeedGen.LOGGER.debug("Voxy SeedGen fine fill sweeps {} ch: asked {}, Voxy draws to {}, plan fits {}", new Object[]{settled, this.radius, drawn, most});
      }

      return settled;
   }

   /** the chunks of the tile that lie outside the pregenerate circle (bit {@code z * 8 + x}, as everywhere in a tile's masks); 0 when this is no pregenerate */
   private long outsideCircle(int tileX, int tileZ) {
      if (!this.pregen) return 0L;
      return outsideCircleMask(this.targetChunks, tileX, tileZ, this.originChunkX, this.originChunkZ);
   }

   /** the tile's chunks outside a circle of {@code chunks} chunks around the chunk {@code originChunkX},{@code originChunkZ} (bit {@code z * 8 + x}) */
   static long outsideCircleMask(long chunks, int tileX, int tileZ, int originChunkX, int originChunkZ) {
      long mask = 0L;
      for (int z = 0; z < 8; ++z) {
         for (int x = 0; x < 8; ++x) {
            if (!insideCircle(chunks, tileX * 8 + x - originChunkX, tileZ * 8 + z - originChunkZ)) {
               mask |= 1L << (z * 8 + x);
            }
         }
      }
      return mask;
   }

   private boolean outsideRadius(int tileX, int tileZ) {
      if (this.pregen) return this.outsideCircle(tileX, tileZ) == -1L;
      int fromChunkX = this.continuous ? this.centerChunkX : this.originChunkX;
      int fromChunkZ = this.continuous ? this.centerChunkZ : this.originChunkZ;
      return nearSquaredFrom(fromChunkX, fromChunkZ, tileX * 8, tileZ * 8, 8) > (long)this.tileRadius() * (long)this.tileRadius();
   }

   private long[] tilesNeedingDetail() {
      int reachChunks = (int)Math.ceil(LodLevels.reachOf(3) / 16.0D);
      int groupChunks = 32;
      int reachGroups = reachChunks / groupChunks + 1;
      int centreGroupX = Math.floorDiv(this.centerChunkX, groupChunks);
      int centreGroupZ = Math.floorDiv(this.centerChunkZ, groupChunks);
      long[] tiles = new long[4096];
      int count = 0;
      int enough = -1;

      for(int ring = 0; ring <= reachGroups; ++ring) {
         if (enough >= 0 && ring > enough + 1) {
            break;
         }
         for(int dx = -ring; dx <= ring; ++dx) {
            for(int dz = -ring; dz <= ring; ++dz) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                  if (count + 16 > tiles.length) {
                     tiles = Arrays.copyOf(tiles, tiles.length * 2);
                  }
                  count = this.addGroup(centreGroupX + dx, centreGroupZ + dz, tiles, count);
               }
            }
         }
         if (enough < 0 && count >= 256) {
            enough = ring;
         }
      }

      return this.nearestTiles(tiles, count, 256);
   }

   /** the first {@code limit} of the tiles by true distance from the player, so a pass covers a disc, not a square */
   private long[] nearestTiles(long[] tiles, int count, int limit) {
      long[] keys = new long[count];

      for(int i = 0; i < count; ++i) {
         long tile = tiles[i];
         long away = this.nearSquared((int)(tile >> 32) * 8, (int)tile * 8, 8);
         keys[i] = Math.min(away, 2147483647L) << 32 | (long)i;
      }

      Arrays.sort(keys);
      long[] sorted = new long[Math.min(count, limit)];

      for(int i = 0; i < sorted.length; ++i) {
         sorted[i] = tiles[(int)(keys[i] & 4294967295L)];
      }

      return sorted;
   }

   private int addGroup(int groupX, int groupZ, long[] tiles, int count) {
      for(int offsetX = 0; offsetX < 4; ++offsetX) {
         for(int offsetZ = 0; offsetZ < 4; ++offsetZ) {
            int tileX = groupX * 4 + offsetX;
            int tileZ = groupZ * 4 + offsetZ;
            int chunkX = tileX * 8;
            int chunkZ = tileZ * 8;
            if (!this.outsideRadius(tileX, tileZ)) {
               long tile = packTile(tileX, tileZ);
               if (this.finestLevelFor(chunkX, chunkZ) < this.written.levelOf(tileX, tileZ, 4)) {
                  tiles[count++] = tile;
               }
            }
         }
      }

      return count;
   }

   /** the tile's chunks the client holds as real chunks: they get real LODs, everything else is built (the view distance does not tell which arrive) */
   private long chunksReceived(int tileChunkX, int tileChunkZ) {
      var level = this.client.level;
      return level != null && level.dimension().equals(this.dimension) ? ClientHooks.RECEIVED.tileMask(tileChunkX, tileChunkZ) : 0L;
   }

   private long[] tileOrder() {
      int centerTileX = Math.floorDiv(this.originChunkX, 8);
      int centerTileZ = Math.floorDiv(this.originChunkZ, 8);
      int reach = this.tileRadius() / 8 + 1;
      long radiusSquared = (long)this.tileRadius() * (long)this.tileRadius();
      long[] packed = new long[(2 * reach + 1) * (2 * reach + 1)];
      int count = 0;

      for(int dx = -reach; dx <= reach; ++dx) {
         for(int dz = -reach; dz <= reach; ++dz) {
            int tileX = centerTileX + dx;
            int tileZ = centerTileZ + dz;
            if (this.nearSquared(tileX * 8, tileZ * 8, 8) <= radiusSquared && !this.outsideRadius(tileX, tileZ)) {
               packed[count++] = packTile(tileX, tileZ);
            }
         }
      }

      // nearest tile first by true distance: the sweep grows as a circle around the player
      // (it used to go region by region, which left square 32x32-chunk blocks)
      return this.nearestTiles(packed, count, count);
   }

   private static long packTile(int tileX, int tileZ) {
      return (long)tileX << 32 | (long)tileZ & 4294967295L;
   }

   private long nearSquared(int minChunkX, int minChunkZ, int sideChunks) {
      return nearSquaredFrom(this.centerChunkX, this.centerChunkZ, minChunkX, minChunkZ, sideChunks);
   }

   private static long nearSquaredFrom(int fromChunkX, int fromChunkZ, int minChunkX, int minChunkZ, int sideChunks) {
      long nearX = (long)(Mth.clamp(fromChunkX, minChunkX, minChunkX + sideChunks - 1) - fromChunkX);
      long nearZ = (long)(Mth.clamp(fromChunkZ, minChunkZ, minChunkZ + sideChunks - 1) - fromChunkZ);
      return nearX * nearX + nearZ * nearZ;
   }

   private String progressLine() {
      if (this.pregen && this.plannedTiles > 0) {
         double done = Math.min(1.0D, (double)this.stats.tiles.sum() / (double)this.plannedTiles);
         double seconds = Math.max(1.0E-9D, (double)(System.nanoTime() - this.startedAt) / 1.0E9D);
         double left = done > 0.001D ? seconds * (1.0D - done) / done : -1.0D;
         return String.format(Locale.ROOT, "Pregenerating: %.1f%% of %,d chunks, %,.0f chunks/s, %s", 100.0D * done, this.targetChunks, done * (double)this.targetChunks / seconds, left < 0.0D ? "estimating the time left" : String.format(Locale.ROOT, "%d:%02d left", (long)left / 60L, (long)left % 60L));
      }
      long chunks = this.stats.tiles.sum() * 8L * 8L;
      double seconds = Math.max(1.0E-9D, (double)(System.nanoTime() - this.startedAt) / 1.0E9D);
      return String.format(Locale.ROOT, "Voxy SeedGen: %,d of %,d chunks, %,.0f chunks/s", chunks, (long)this.plannedTiles * 8L * 8L, (double)chunks / seconds);
   }

   private String summaryLine() {
      long chunks = this.stats.tiles.sum() * 8L * 8L;
      long written = this.stats.chunksWritten.sum();
      double seconds = Math.max(1.0E-9D, (double)(System.nanoTime() - this.startedAt) / 1.0E9D);
      long waitNanos = this.stats.waitNanos.sum();
      double buildMs = (double)(this.stats.tileNanos.sum() - this.stats.writeNanos.sum() - waitNanos) / 1000000.0D / (double)Math.max(1L, chunks);
      double waitMs = (double)waitNanos / 1000000.0D / (double)Math.max(1L, chunks);
      double fillMs = (double)this.stats.fillNanos.sum() / 1000000.0D / (double)Math.max(1L, written);
      double voxyMs = (double)(this.stats.writeNanos.sum() - this.stats.fillNanos.sum()) / 1000000.0D / (double)Math.max(1L, written);
      long built = chunks - this.stats.chunksSkipped.sum() - this.stats.chunksKept.sum();
      double sampled = 100.0D * (double)this.stats.columns.sum() / (double)Math.max(1L, built * 256L);
      double cpuMs = (double)this.stats.cpuNanos.sum() / 1000000.0D / (double)Math.max(1L, chunks);
      double cpuPerColumn = (double)this.stats.cpuNanos.sum() / 1000.0D / (double)Math.max(1L, this.stats.columns.sum());
      return String.format(Locale.ROOT, "Voxy SeedGen %s on seed " + this.seed + ": %,d chunks in %.1f s, %,.0f chunks/s, %.3f ms of CPU per chunk, %.1f us of CPU per sampled column. Per chunk %.3f ms building, %.2f ms filling sections, %.2f ms in Voxy and %.2f ms waiting for Voxy to save, %.1f%% of columns sampled. The game ran at %d fps on average, %d at worst. %,d written as %,d sections, %,d left to real chunks, %,d already in Voxy, %,d void tiles, %,d crowded out, coarser sections %s.", this.stopRequested ? "stopped" : "done", chunks, seconds, (double)chunks / seconds, cpuMs, cpuPerColumn, buildMs, fillMs, voxyMs, waitMs, sampled, this.fpsAverage, this.fpsWorst, written, this.stats.sectionsWritten.sum(), this.stats.chunksSkipped.sum(), this.stats.chunksKept.sum(), this.stats.voidTiles.sum(), this.stats.crowdedOut.sum(), this.sectionsPerLevel());
   }

   private String sectionsPerLevel() {
      StringBuilder counts = new StringBuilder();

      for(int level = 15; level >= 1; --level) {
         long written = this.stats.lodSections[level].sum();
         if (written > 0L) {
            counts.append(counts.isEmpty() ? "" : " ").append(level).append(':').append(String.format(Locale.ROOT, "%,d", written));
         }
      }

      return counts.isEmpty() ? "none" : counts.toString();
   }

   private void tell(Component message) {
      this.tell(message, false);
   }

   private void tell(Component message, boolean overHotbar) {
      this.client.execute(() -> {
         if (this.client.player != null) {
            this.client.player.displayClientMessage(message, overHotbar);
         }

      });
   }

   private static Component error(String text) {
      return Component.literal(text).withStyle(ChatFormatting.RED);
   }
}
