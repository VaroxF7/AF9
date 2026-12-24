package me.cortex.voxy.seedgen.voxy;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
import me.cortex.voxy.seedgen.core.SeedCore;
import me.cortex.voxy.seedgen.sample.BenchProfile;
import me.cortex.voxy.seedgen.terrain.NovigenSeedTerrain;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

public final class SeedFill {
   static final int TILE_CHUNKS = 8;
   /** {@link #storedFrom} of a tile that is not stored at all: coarser than every level */
   private static final int UNWRITTEN = 5;
   /** this many rounds of {@link #keepUp} (half a second each) without anything to build: the chunks kept for their neighbours are let go */
   private static final int IDLE_ROUNDS = 20;
   private static final long[] NO_TILES = new long[0];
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
   /**
    * what is left of a fill the player stopped: nothing is built where nothing is stored yet, but what is stored gets finer as they come closer. Without it the far
    * tiles, which are stored only as fine as they were seen from where the fill was, stayed that coarse right in front of the player.
    */
   private final boolean refineOnly;
   /** a pregenerate stores every tile block for block, not only with the detail it is seen with now */
   private final boolean fullDetailPregen;
   /** how long, per tile, a worker waits at most while the game is busy with real chunks, in milliseconds */
   private final int patience;
   private final String startedWith;
   /** up to here the fill grows as a circle, then in rings this deep, see {@link #nearestTiles} */
   private static final int CIRCLE_CHUNKS = 96;
   private static final int RING_CHUNKS = 32;
   /** the farthest a fill reaches, in chunks: the plan of its tiles has to fit into memory */
   private static final int LARGEST_REACH = 11576;
   private WrittenTiles written = new WrittenTiles();
   /** tiles at the edge of a pregenerate circle, of which only the chunks inside it are built: done for this fill, but not to be remembered as done */
   private final WrittenTiles partly = new WrittenTiles();
   /** builds the chunks of a Novigen world exactly as they generate; null in other worlds, whose terrain is worked out by {@link TileGenerator} */
   private SeedCore core;
   /** the saved chunks of a single player world, null elsewhere */
   private SavedChunks saved;
   /** what the workers build; replaced by a new one, around the player, when they moved on */
   private volatile Plan plan;
   /** the tiles being built right now: a new plan names those of the old one that are not done yet again */
   private final Set<Long> building = ConcurrentHashMap.newKeySet();
   /** the player this many chunks away from the middle of the plan: the rest of it is planned again around them, nearest first */
   private static final int MOVED_ON_CHUNKS = 12;

   /** tiles in the order they are built, handed to the workers {@code batch} at a time */
   private record Plan(long[] tiles, AtomicInteger next, int batch) {
      Plan(long[] tiles, int batch) {
         this(tiles, new AtomicInteger(), batch);
      }
   }

   private final FillStats stats = new FillStats();
   private volatile Thread coordinator;
   private volatile boolean stopRequested;
   /** set when the host's world got shared while this fill built from the server's real chunks: the fill restarts building from the seed */
   private volatile boolean restartWithoutServer;
   private volatile boolean announce = true;
   private final boolean debug;
   private volatile Throwable failure;
   private volatile long startedAt;
   private volatile int plannedTiles;
   private int fpsAverage;
   private int fpsWorst;
   private long seed;
   private volatile ServerLevel realServerLevel;
   private volatile RealChunkPipeline realPipeline;

   private SeedFill(Minecraft client, VoxyInstance voxy, WorldIdentifier world, ResourceKey<Level> dimension, int centerChunkX, int centerChunkZ, int radius, int viewDistance, int threads, VoxySeedGenConfig config, long pregenChunks, boolean refineOnly) {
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
      this.refineOnly = refineOnly;
      this.detailByDistance = config.detailByDistance || refineOnly;
      this.continuous = (config.continuous || refineOnly) && !this.pregen;
      this.fullDetailPregen = config.pregenFullDetail;
      this.patience = config.giveWay.millis;
      this.startedWith = config.fillSettings();
      this.debug = config.debug;
   }

   /** starts a fill of this radius, or starts the running one over */
   public static Component start(int radius) {
      return start(radius, true);
   }

   static Component start(int radius, boolean announce) {
      return start(radius, VoxySeedGenConfig.get().workers(), announce, 0L, false);
   }

   /** goes on with only making finer what is stored, on half the threads: the player wanted the processor back */
   private static Component startRefining(int radius) {
      return start(radius, (VoxySeedGenConfig.get().workers() + 1) / 2, false, 0L, true);
   }

   /** The settings were changed: a fill that keeps up with the player goes on with the new ones. What it stored stays. */
   public static void settingsChanged() {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill != null && !fill.stopRequested && !fill.pregen && !fill.startedWith.equals(VoxySeedGenConfig.get().fillSettings())) {
         if (fill.refineOnly) startRefining(fill.radius);
         else start(VoxySeedGenConfig.get().fillRadius, false);
      }
   }

   /**
    * Pregenerates a circle of {@code chunks} chunks around the player (the total number, not a distance): far terrain is built from the seed only (surface, water,
    * trees, structures; no caves below the surface and no real chunk generation), written to the LOD store as fast as the machine allows. Real chunks, with their
    * caves, are still generated the normal way when the player gets there.
    */
   public static Component pregen(long chunks) {
      return pregen(chunks, VoxySeedGenConfig.get().pregenWorkers());
   }

   public static Component pregen(long chunks, int threads) {
      long clamped = Math.max(MIN_PREGEN_CHUNKS, Math.min(MAX_PREGEN_CHUNKS, chunks));
      return start(radiusFor(clamped), threads, true, clamped, false);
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

   private static Component start(int radius, int threads, boolean announce, long pregenChunks, boolean refineOnly) {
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
                  SeedFill fill = new SeedFill(client, voxy, world, client.level.dimension(), client.player.getBlockX() >> 4, client.player.getBlockZ() >> 4, radius, client.options.getEffectiveRenderDistance(), threads, VoxySeedGenConfig.get(), pregenChunks, refineOnly);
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


   /** what {@link #stop} came to */
   public enum Stopped {
      NOTHING_RAN,
      /** no new land is built, what is stored still gets finer as the player comes closer */
      STILL_REFINES,
      ENDED
   }

   /** The player stops the fill: it builds no new land from now on, but keeps what is there as fine as it is seen. Stopping that too ends it. */
   public static Stopped stop() {
      AutoFill.userStopped();
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill == null) return Stopped.NOTHING_RAN;
      if (!fill.refineOnly && !fill.stopRequested) {
         startRefining(fill.radius);
         if (RUNNING.get() != fill) return Stopped.STILL_REFINES;
      }
      endFill();
      return Stopped.ENDED;
   }

   /** whether a fill is at work that builds new land, not only {@link #refineOnly} */
   public static boolean filling() {
      SeedFill fill = (SeedFill)RUNNING.get();
      return fill != null && !fill.refineOnly && stillWorking();
   }

   /** whether the running fill is one that was asked to pregenerate a number of chunks and is still at it */
   public static boolean pregenerating() {
      SeedFill fill = (SeedFill)RUNNING.get();
      return fill != null && fill.pregen && !fill.continuous && stillWorking();
   }

   /** Ends the fill for something that is over soon; null when none is running. */
   static Paused pause() {
      SeedFill fill = (SeedFill)RUNNING.get();
      return fill != null && stillWorking() && endFill() ? new Paused(fill, fill.dimension) : null;
   }

   record Paused(SeedFill fill, ResourceKey<Level> dimension) {
      void awaitEnd() {
         this.fill.awaitEnd();
      }

      /** client thread: goes on where the fill was, when the player is still there */
      void resume() {
         Minecraft client = Minecraft.getInstance();
         if (client.level != null && client.level.dimension().equals(this.dimension) && !stillWorking()) {
            if (this.fill.refineOnly) startRefining(this.fill.radius);
            else start(VoxySeedGenConfig.get().fillRadius, false);
         }
      }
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

   public static Component status() {
      SeedFill fill = (SeedFill)RUNNING.get();
      if (fill == null) return Component.literal("No fill is running.");
      return Component.literal(fill.refineOnly ? "SeedGen was stopped: it builds no new land, what is there gets finer as you come closer. " + fill.progressLine() : fill.progressLine());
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

            this.core = this.coreFor(terrain);
            // other generators than Novigen's: near the player real chunks are made by the server's own generator, further out the terrain is worked out from the seed
            if (sl != null && !this.pregen && this.core == null) {
               this.realServerLevel = sl;
               this.realPipeline = new RealChunkPipeline(sl, this.threads, () -> this.stopRequested);
            }

            engine = this.voxy.getOrCreate(this.world, true);
            if (engine == null) {
               this.tell(error("Voxy has no storage open for this world."));
               return;
            }

            this.saved = SeedSource.savedRegions(this.dimension).map(SavedChunks::new).orElse(null);
            this.written = FillProgress.tiles(engine, this.recordKey(terrain));
            this.registerBiomes(engine);
            long[] tiles = this.owed(this.tileOrder());
            this.startedAt = System.nanoTime();
            this.seed = sl != null ? sl.getSeed() : terrain.seed();
            String detail = this.detailByDistance && !(this.pregen && this.fullDetailPregen) ? "Voxy's levels (block detail to " + Math.round(LodLevels.reachOf(0)) + " blocks)" : "block detail everywhere";
            String modeDesc = this.core != null ? "whole chunks from the seed, " + detail
                    : this.realPipeline != null ? "real chunks within " + this.realRadiusChunks() + " chunks, then the seed, " + detail : "terrain from the seed, " + detail;
            VoxySeedGen.LOGGER.info("Voxy SeedGen fill started in {} of seed {}: radius {} {} chunk {}, {}, {} tiles, {} threads, received chunks left to real chunks (view distance {}), {}, {}", new Object[]{this.dimension.location(), this.seed, this.radius, this.refineOnly ? "only what is stored gets finer around you, from" : this.continuous ? "kept up around you, from" : "around", this.centerChunkX, this.centerChunkZ, tiles.length, this.threads, this.viewDistance, modeDesc, this.settings});

            double drawnTo = LodLevels.renderReach();
            if (this.announce && drawnTo > 0.0D && (double)this.radius * 16.0D > drawnTo) {
               this.tell(Component.literal("Noviux draws " + Math.round(drawnTo / 16.0D) + " chunks of this. The rest is stored until the LOD distance is raised.").withStyle(ChatFormatting.GRAY));
            }

            BenchProfile.Session profile = BenchProfile.forFill();
            this.runPass(terrain, engine, tiles);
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
         if (this.core != null) this.core.clear();

         if (engine != null) {
            engine.releaseRef();
         }

         RUNNING.compareAndSet(this, null);
         if (this.restartWithoutServer) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen: other players are in this world now, the fill continues from the seed instead of the server's real chunks");
            this.client.execute(() -> {
               if (this.refineOnly) startRefining(this.radius);
               else this.tell(start(this.radius, this.announce));
            });
         }
      }
   }

   /** the builder of whole chunks, when the world is Novigen's */
   private SeedCore coreFor(TileGenerator terrain) {
      if (!(terrain instanceof NovigenSeedTerrain novigen) || this.client.level == null) return null;
      try {
         return novigen.core(this.dimension, this.client.level.dimensionTypeId(), this.settings.structures() && SeedSource.generatesStructures(), VoxySeedGenConfig.get().memoryBytes());
      } catch (LinkageError | RuntimeException e) {
         VoxySeedGen.LOGGER.error("Voxy SeedGen cannot build whole chunks in this world", e);
         this.tell(error("SeedGen cannot rebuild this world's chunks exactly (" + e.getMessage() + "). The far terrain is drawn without exact plants and trees."));
         return null;
      }
   }

   /** names the way tiles are built, see {@link FillProgress} */
   private String recordKey(TileGenerator terrain) {
      if (this.core != null) return "core " + this.core.fingerprint();
      return "terrain-1 " + terrain.seed() + " " + this.settings + (this.realPipeline != null ? " real near" : "");
   }

   /** the tiles of these that are not stored yet with the detail they are seen with; of a fill that only refines, those that are stored at all */
   private long[] owed(long[] tiles) {
      int count = 0;
      long[] owed = new long[tiles.length];
      for (long tile : tiles) {
         int tileX = (int)(tile >> 32);
         int tileZ = (int)tile;
         if (owes(this.storedFrom(tileX, tileZ, UNWRITTEN), this.finestFor(tileX * 8, tileZ * 8), this.refineOnly)) owed[count++] = tile;
      }
      return Arrays.copyOf(owed, count);
   }

   /**
    * @param stored the finest level a tile is stored with, {@link #UNWRITTEN} when it is not
    * @param seen   the finest level it is seen with
    */
   static boolean owes(int stored, int seen, boolean refineOnly) {
      return stored > seen && !(refineOnly && stored == UNWRITTEN);
   }

   /** the finest level the tile is stored with, {@code unwritten} when it is not stored */
   private int storedFrom(int tileX, int tileZ, int unwritten) {
      int level = this.written.levelOf(tileX, tileZ, unwritten);
      return this.pregen ? Math.min(level, this.partly.levelOf(tileX, tileZ, unwritten)) : level;
   }

   private int finestFor(int chunkX, int chunkZ) {
      return this.detailByDistance && !(this.pregen && !this.continuous && this.fullDetailPregen) ? this.finestLevelFor(chunkX, chunkZ) : 0;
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

   /** builds the tiles, and what is owed around the player instead of the rest of them when they move on */
   private void runPass(TileGenerator terrain, WorldEngine engine, long[] tiles) throws InterruptedException {
      this.plan(tiles);
      List<Thread> workers = new ArrayList();
      this.startWorkers(workers, terrain, engine);

      long reportAt = System.nanoTime() + 2000000000L;
      long logAt = 0L;
      long fpsTotal = 0L;
      int fpsReadings = 0;
      int fpsLowest = Integer.MAX_VALUE;

      while(workers.stream().anyMatch(Thread::isAlive)) {
         Thread.sleep(20L);
         if (this.continuous && !this.stopRequested && this.playerMovedOn()) {
            this.plan(this.owedAroundPlayer());
            this.startWorkers(workers, terrain, engine);
         }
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
    * fill ran. So a worker waits (up to {@link #patience} per tile, so the fill never stops for good) while the game is generating or loading real chunks.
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
         for (int waited = 0; !this.stopRequested && waited < this.patience && (serverBehind(level) || realWorldgenBusy()); waited += 25) {
            Thread.sleep(25L);
         }
      } catch (InterruptedException var5) {
         Thread.currentThread().interrupt();
      }
   }

   private static boolean serverBehind(ServerLevel level) {
      return level != null && (level.getChunkSource().getPendingTasksCount() > 12 || level.getServer().getAverageTickTime() > 55.0F);
   }

   /** True while Minecraft's worldgen executor (where the real chunks are generated and loaded) has work queued or running. Thread-safe reads. */
   private static boolean realWorldgenBusy() {
      if (Util.backgroundExecutor() instanceof ForkJoinPool pool) {
         return pool.getActiveThreadCount() > 0 || pool.hasQueuedSubmissions() || pool.getQueuedTaskCount() > 0L;
      }
      return false;
   }

   /** as many workers as the plan keeps busy, besides those that are still at work */
   private void startWorkers(List<Thread> workers, TileGenerator terrain, WorldEngine engine) {
      workers.removeIf((worker) -> !worker.isAlive());
      int batches = (this.plan.tiles().length + this.plan.batch() - 1) / this.plan.batch();
      while(workers.size() < Math.min(batches, this.threads)) {
         Thread worker = new Thread(() -> this.work(terrain, engine), "VoxySeedGen worker #" + workers.size());
         worker.setDaemon(true);
         worker.setPriority(1);
         workers.add(worker);
         worker.start();
      }
   }

   private void plan(long[] tiles) {
      this.plannedTiles = (int)this.stats.tiles.sum() + tiles.length;
      // whole chunks are shared between the workers, so a worker need not stay among its own; a few tiles in a row share their coarse levels
      this.plan = new Plan(tiles, this.core != null ? 4 : tiles.length >= this.threads * 16 ? 16 : Math.max(1, (tiles.length + this.threads - 1) / this.threads));
   }

   /** the player if they are in the world this fill belongs to */
   private Player playerHere() {
      return this.client.level != null && this.client.level.dimension().equals(this.dimension) ? this.client.player : null;
   }

   private boolean playerMovedOn() {
      Player player = this.playerHere();
      return player != null && Math.max(Math.abs((player.getBlockX() >> 4) - this.centerChunkX), Math.abs((player.getBlockZ() >> 4) - this.centerChunkZ)) >= MOVED_ON_CHUNKS;
   }

   /** what is not there yet, or coarser than it is seen, nearest to the player first */
   private long[] owedAroundPlayer() {
      Player player = this.playerHere();
      if (player != null) {
         this.centerChunkX = player.getBlockX() >> 4;
         this.centerChunkZ = player.getBlockZ() >> 4;
      }
      return this.owed(this.tileOrder());
   }

   private void work(TileGenerator terrain, WorldEngine engine) {
      RealChunkPipeline pipeline = this.realPipeline;
      ServerLevel serverLevel = this.realServerLevel;
      boolean realAvailable = pipeline != null && serverLevel != null;
      // hybrid: real chunks only close to the player (exact, but 50-100 ms of CPU per chunk), the seed-based LOD ladder everywhere further out
      long realRadiusSquared = (long)this.realRadiusChunks() * (long)this.realRadiusChunks();

      VoxyChunkWriter writer = new VoxyChunkWriter(engine, terrain.minY(), terrain.maxY(), this::waitForVoxy, this.stats);
      LadderWriter ladder = new LadderWriter(engine, terrain.minY(), terrain.maxY(), this.stats, true, this::waitForVoxy);
      CoreTileWriter whole = this.core == null ? null : new CoreTileWriter(this.core, engine, this.stats, ladder, this::waitForVoxy);

      try {
         int from;
         try {
            while(!this.stopRequested) {
               Plan plan = this.plan;
               long[] tiles = plan.tiles();
               from = plan.next().getAndAdd(plan.batch());
               if (from >= tiles.length) {
                  if (plan == this.plan) break;
                  continue;
               }
               int to = Math.min(from + plan.batch(), tiles.length);

               for(int index = from; index < to && !this.stopRequested && plan == this.plan; ++index) {
                  this.yieldToRealChunks(serverLevel);
                  long tile = tiles[index];
                  if (!this.building.add(tile)) continue; // whoever builds it writes down with what detail; what is still missing then is in the next plan
                  try {
                     int tileX = (int)(tile >> 32);
                     int tileZ = (int)tile;
                     int chunkX = tileX * 8;
                     int chunkZ = tileZ * 8;
                     boolean useReal = realAvailable && this.nearSquared(chunkX, chunkZ, 8) <= realRadiusSquared;
                     int checkMinY = useReal ? serverLevel.getMinBuildHeight() : terrain.minY();
                     int checkMaxY = useReal ? serverLevel.getMaxBuildHeight() - 1 : terrain.maxY();
                     int finest = useReal ? 0 : ExistingChunks.finestAllowed(engine, tileX, tileZ, checkMinY, checkMaxY, this.finestFor(chunkX, chunkZ));
                     int coarsest = this.storedFrom(tileX, tileZ, UNWRITTEN) - 1;
                     if (coarsest < finest) {
                        this.stats.passNothingOwed.increment();
                     } else {
                        long tileStartedAt = System.nanoTime();
                        long inView = this.chunksReceived(chunkX, chunkZ);
                        long seen = ClientHooks.RECEIVED.seenMask(chunkX, chunkZ);
                        long skipped = ExistingChunks.find(engine, tileX, tileZ, checkMinY, checkMaxY, inView);
                        if (whole != null) {
                           long known = inView | skipped & seen;
                           skipped = known | ExistingChunks.real(engine, tileX, tileZ, checkMinY, checkMaxY, skipped & ~known, this.saved);
                        }
                        // the first time a tile is built in this world: the real chunks in it may still carry something of an earlier fill in their coarse levels
                        if (whole != null && coarsest == 4 && (skipped & ~inView) != 0L) ExistingChunks.refreshCoarseLevels(engine, tileX, tileZ, checkMinY, checkMaxY, skipped & ~inView);
                        this.stats.chunksSkipped.add((long)Long.bitCount(inView));
                        this.stats.chunksKept.add((long)Long.bitCount(skipped & ~inView));
                        // a pregenerate circle builds exactly its chunks: the edge tiles' chunks outside it are left out
                        long outside = this.outsideCircle(tileX, tileZ);
                        skipped |= outside;
                        int built = 64 - Long.bitCount(skipped);
                        if (built > 0) {
                           boolean wrote = useReal
                                   ? RealChunkVoxelizer.writeTile(pipeline, serverLevel, engine, this.stats, this::waitForVoxy, tileX, tileZ, skipped)
                                   : whole != null ? whole.write(tileX, tileZ, skipped, finest, coarsest)
                                   : this.writeTile(terrain, tileX, tileZ, skipped, built, finest, coarsest, writer, ladder);
                           if (!wrote) {
                              this.stats.voidTiles.increment();
                           }
                           if (finest > 0) {
                              int allowed = ExistingChunks.finestAllowed(engine, tileX, tileZ, checkMinY, checkMaxY, finest);
                              if (allowed < finest) {
                                 // a chunk was visited here in the meantime
                                 if (whole != null) whole.write(tileX, tileZ, skipped, allowed, finest - 1);
                                 else this.writeTile(terrain, tileX, tileZ, skipped, built, allowed, finest - 1, writer, ladder);
                                 finest = allowed;
                              }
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
                        } else {
                           this.stats.passNothingBuilt.increment();
                        }

                        // a tile the circle cuts through is only partly there: whoever comes by later builds the rest
                        if (!this.stopRequested) (outside == 0L ? this.written : this.partly).wrote(tileX, tileZ, finest);
                        this.stats.tileNanos.add(System.nanoTime() - tileStartedAt);
                        this.stats.tiles.increment();
                     }
                  } finally {
                     this.building.remove(tile);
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
         boolean anything = terrain.buildTile(originX, originZ, 128, 1, this.settings, writer);
         this.stats.columns.add(columnsIn(built, 1));
         return anything;
      } else {
         this.waitForVoxy();
         ladder.beginTile(chunkX, chunkZ, skipped, finest, coarsest);
         boolean anything = terrain.buildTile(originX, originZ, 128, ladder.stride(), this.settings, ladder);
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

   /** the finest level the renderer asks for in this tile, seen from the fill's middle: the level a node is split into depends on how far the node above it is */
   private int finestLevelFor(int chunkX, int chunkZ) {
      double reach = LodLevels.reachOf(0);
      if (reach <= 0.0D) return 0;
      int finest = 4;
      for(int level = 3; level >= 0; finest = level--) {
         if (this.blocksToParentOf(chunkX, chunkZ, 32 << level + 1) >= reach * (double)(2 << level)) {
            break;
         }
      }

      return finest;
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

   /** fills the ground the player moves to and refines what they come close to, until the fill is stopped */
   private void keepUp(TileGenerator terrain, WorldEngine engine) throws InterruptedException {
      if (this.announce && this.continuous && !this.pregen) {
         this.tell(Component.literal("Keeping up with you from here. /voxy seedgen stop ends it.").withStyle(ChatFormatting.GRAY));
      }

      long plannedAt = Long.MIN_VALUE;
      int idle = 0;
      while(!this.stopRequested && this.failure == null && this.client.level != null && engine.isLive()) {
         long[] tiles = NO_TILES;
         Player player = this.playerHere();
         if (player != null) {
            long at = this.continuous ? packTile(player.getBlockX() >> 4, player.getBlockZ() >> 4) : 0L;
            if (at != plannedAt) {
               this.stats.beginPass();
               tiles = this.continuous ? this.owedAroundPlayer() : this.owed(this.tileOrder());
               if (tiles.length == 0) plannedAt = at;
            }
         }

         if (tiles.length > 0) {
            idle = 0;
            long startedPass = System.nanoTime();
            this.runPass(terrain, engine, tiles);
            if (this.debug) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen filled {} tiles in {} ms [{}]", tiles.length, (System.nanoTime() - startedPass) / 1000000L, this.stats.passReport());
            }
         } else if (this.continuous) {
            Thread.sleep(500L);
            if (++idle == IDLE_ROUNDS && this.core != null) this.core.clear();
         } else {
            return;
         }
      }

   }

   private int tileRadius() {
      if (this.pregen) {
         // the whole circle is built, not just what Voxy draws now: the rest waits in the store for a larger render distance
         return Math.min(this.radius, LARGEST_REACH);
      }
      double drawnTo = LodLevels.renderReach();
      // one section of the coarsest level more than is drawn, so the next step of the player finds it there
      int drawn = drawnTo > 0.0D ? (int)Math.ceil(drawnTo / 16.0D) + 32 : this.radius;
      return Math.min(Math.max(8, Math.min(this.radius, drawn)), LARGEST_REACH);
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

   /**
    * The tiles in the order they are built. Near the player that is by distance, so the fill grows as a circle. Further out a circle
    * is so long that the chunks along its inner side, which the next one needs again, are forgotten before it comes round: there the tiles are built in rings four
    * tiles deep, each from where the player looks around to their back, so that neighbours follow each other.
    */
   private long[] nearestTiles(long[] tiles, int count) {
      long[] keys = new long[count];

      for(int i = 0; i < count; ++i) {
         long tile = tiles[i];
         long away = this.nearSquared((int)(tile >> 32) * 8, (int)tile * 8, 8);
         keys[i] = Math.min(away, 2147483647L) << 32 | (long)i;
      }

      var player = this.client.player;
      double looking = player == null ? 0.0D : Math.toRadians((double)player.getYRot() + 90.0D);

      for(int i = 0; i < keys.length; ++i) {
         int from = (int)(keys[i] & 4294967295L);
         double away = Math.sqrt((double)(keys[i] >>> 32));
         if (away >= (double)CIRCLE_CHUNKS) {
            long tile = tiles[from];
            double angle = Math.atan2((double)((int)tile * 8 + 4 - this.centerChunkZ), (double)((int)(tile >> 32) * 8 + 4 - this.centerChunkX)) - looking;
            long ring = 1L + (long)((away - (double)CIRCLE_CHUNKS) / (double)RING_CHUNKS);
            // 0 straight ahead, 1 behind the player
            double turned = Math.abs(Math.IEEEremainder(angle, 2.0D * Math.PI)) / Math.PI;
            keys[i] = ring << 47 | (long)(turned * 32767.0D) << 32 | (long)from;
         } else {
            // squared distance of up to CIRCLE_CHUNKS fits below the rings
            keys[i] = Math.min(keys[i] >>> 32, (1L << 15) - 1L) << 32 | (long)from;
         }
      }

      Arrays.sort(keys);
      long[] sorted = new long[keys.length];

      for(int i = 0; i < sorted.length; ++i) {
         sorted[i] = tiles[(int)(keys[i] & 4294967295L)];
      }

      return sorted;
   }

   /** the tile's chunks the client holds as real chunks: they get real LODs, everything else is built (the view distance does not tell which arrive) */
   private long chunksReceived(int tileChunkX, int tileChunkZ) {
      var level = this.client.level;
      return level != null && level.dimension().equals(this.dimension) ? ClientHooks.RECEIVED.tileMask(tileChunkX, tileChunkZ) : 0L;
   }

   /** every tile the fill reaches: of the circle around the player, or around the place it was started at */
   private long[] tileOrder() {
      boolean follows = this.continuous && !this.pregen;
      int middleTileX = Math.floorDiv(follows ? this.centerChunkX : this.originChunkX, 8);
      int middleTileZ = Math.floorDiv(follows ? this.centerChunkZ : this.originChunkZ, 8);
      int reach = this.tileRadius() / 8 + 1;
      long[] packed = new long[(2 * reach + 1) * (2 * reach + 1)];
      int count = 0;

      for(int tileX = middleTileX - reach; tileX <= middleTileX + reach; ++tileX) {
         for(int tileZ = middleTileZ - reach; tileZ <= middleTileZ + reach; ++tileZ) {
            if (!this.outsideRadius(tileX, tileZ)) packed[count++] = packTile(tileX, tileZ);
         }
      }

      return this.nearestTiles(packed, count);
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
      if (this.refineOnly) return String.format(Locale.ROOT, "Voxy SeedGen, only refining what is stored: %,d of %,d chunks", chunks, (long)this.plannedTiles * 8L * 8L);
      return String.format(Locale.ROOT, "Voxy SeedGen: %,d of %,d chunks, %,.0f chunks/s", chunks, (long)this.plannedTiles * 8L * 8L, (double)chunks / seconds);
   }

   private String summaryLine() {
      long chunks = this.stats.tiles.sum() * 8L * 8L;
      long written = this.stats.chunksWritten.sum();
      double seconds = Math.max(1.0E-9D, (double)(System.nanoTime() - this.startedAt) / 1.0E9D);
      if (this.core != null) {
         return String.format(Locale.ROOT, "Voxy SeedGen %s on seed %d: %,d chunks in %.1f s, %,.0f chunks/s with %d threads. %,d written as %,d sections, %.2f ms making and %.2f ms storing per chunk (thread time); %s. %,d chunks left to the server's, %,d already real in Voxy. The game ran at %d fps on average, %d at worst.",
            this.stopRequested ? "stopped" : "done", this.seed, chunks, seconds, (double)chunks / seconds, this.threads, written, this.stats.sectionsWritten.sum(),
            (double)this.stats.fillNanos.sum() / 1000000.0D / (double)Math.max(1L, written), (double)this.stats.writeNanos.sum() / 1000000.0D / (double)Math.max(1L, written),
            this.core.report(), this.stats.chunksSkipped.sum(), this.stats.chunksKept.sum(), this.fpsAverage, this.fpsWorst);
      }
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
