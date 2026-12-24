package me.cortex.voxy.commonImpl;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.config.section.SectionStorage;
import me.cortex.voxy.common.thread.ServiceManager;
import me.cortex.voxy.common.thread.UnifiedServiceThreadPool;
import me.cortex.voxy.common.util.MemoryBuffer;
import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.common.world.service.SectionSavingService;
import me.cortex.voxy.common.world.service.VoxelIngestService;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.locks.StampedLock;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

//TODO: add thread access verification (I.E. only accessible on a single thread)
public abstract class VoxyInstance {
    private volatile boolean isRunning = true;
    private final Thread worldCleaner;
    public final BooleanSupplier savingServiceRateLimiter;//Can run if this returns true
    protected final UnifiedServiceThreadPool threadPool;
    protected final SectionSavingService savingService;
    protected final VoxelIngestService ingestService;

    private final StampedLock activeWorldLock = new StampedLock();
    private final HashMap<WorldIdentifier, WorldEngine> activeWorlds = new HashMap<>();

    protected final ImportManager importManager;

    public VoxyInstance() {
        if (!this.shouldCreateInstance()) {
            throw new DontCreateInstance();
        }
        Logger.info("Initializing voxy instance");
        this.threadPool = new UnifiedServiceThreadPool();
        this.savingService = new SectionSavingService(this.getServiceManager());
        this.ingestService = new VoxelIngestService(this.getServiceManager());
        this.importManager = this.createImportManager();
        this.savingServiceRateLimiter = ()->this.savingService.getTaskCount()<1200;
        this.worldCleaner = new Thread(()->{
            try {
                while (this.isRunning) {
                    //noinspection BusyWait
                    Thread.sleep(1000);
                    this.cleanIdle();
                }
            } catch (InterruptedException e) {
                //We are exiting, so just exit
            } catch (Exception e) {
                Logger.error("Exception in world cleaner",e);
            }
        });
        this.worldCleaner.setPriority(Thread.MIN_PRIORITY);
        this.worldCleaner.setName("Active world cleaner");
        this.worldCleaner.setDaemon(true);
        this.worldCleaner.start();
    }

    protected boolean shouldCreateInstance() {
        return true;
    }

    protected void setNumThreads(int threads) {
        if (threads<0) throw new IllegalArgumentException("Num threads <0");
        if (this.threadPool.setNumThreads(threads)) {
            Logger.info("Dedicated voxy thread pool size: " + threads);
        }
    }

    public void updateDedicatedThreads() {
        this.setNumThreads(3);
    }

    protected ImportManager createImportManager() {
        return new ImportManager();
    }

    public ServiceManager getServiceManager() {
        return this.threadPool.serviceManager;
    }
    public UnifiedServiceThreadPool getThreadPool() {
        return this.threadPool;
    }
    public VoxelIngestService getIngestService() {
        return this.ingestService;
    }
    public ImportManager getImportManager() {
        return this.importManager;
    }

    //TODO: reference count the world object
    // have automatic world cleanup after ~1 minute of inactivity and the reference count equaling zero possibly
    // note, the reference count should be separate from the number of active chunks to prevent many issues
    // a world is no longer active once it has no reference counts and no active chunks associated with it
    public WorldEngine getNullable(WorldIdentifier identifier) {
        if (!this.isRunning) return null;
        var cache = identifier.cachedEngineObject;
        WorldEngine world;
        if (cache == null) {
            world = null;
        } else {
            world = cache.get();
            if (world == null) {
                identifier.cachedEngineObject = null;
            } else {
                if (world.isLive()) {
                    if (world.instanceIn != this) {
                        //an engine of an instance that was shut down and could not be freed (still referenced): forget it, this instance makes its own
                        identifier.cachedEngineObject = null;
                        world = null;
                    }
                    //Successful cache hit
                } else {
                    identifier.cachedEngineObject = null;
                    world = null;
                }
            }
        }
        if (world == null) {//If the cached world is null, try get from the active worlds
            long stamp = this.activeWorldLock.readLock();
            world = this.activeWorlds.get(identifier);
            this.activeWorldLock.unlockRead(stamp);
            if (world != null) {//Setup cache
                identifier.cachedEngineObject = new WeakReference<>(world);
            }
        }
        if (world != null) {
            //Mark the world as active
            world.markActive();
        }
        return world;
    }

    public WorldEngine getOrCreate(WorldIdentifier identifier) {
        return this.getOrCreate(identifier, false);
    }

    public WorldEngine getOrCreate(WorldIdentifier identifier, boolean incrementRef) {
        if (!this.isRunning) {
            Logger.error("Tried getting world object on voxy instance but its not running");
            return null;
        }
        var world = this.getNullable(identifier);
        if (world != null) {
            world.markActive();
            if (incrementRef) world.acquireRef();
            return world;
        }
        long stamp = this.activeWorldLock.writeLock();
        try {
            if (!this.isRunning) {
                Logger.error("Tried getting world object on voxy instance but its not running");
                return null;
            }

            world = this.activeWorlds.get(identifier);
            if (world == null) {
                //Create world here
                world = this.createWorld(identifier);
            }
            world.markActive();

            if (incrementRef) world.acquireRef();
        } finally {
            //also when the store cannot be opened: a lock that stays held freezes every later caller (the game hung in the loading screen)
            this.activeWorldLock.unlockWrite(stamp);
        }
        identifier.cachedEngineObject = new WeakReference<>(world);
        return world;
    }


    protected abstract SectionStorage createStorage(WorldIdentifier identifier);

    private WorldEngine createWorld(WorldIdentifier identifier) {
        if (!this.isRunning) {
            throw new IllegalStateException("Cannot create world while not running");
        }
        if (this.activeWorlds.containsKey(identifier)) {
            throw new IllegalStateException("Existing world with identifier");
        }
        awaitAbandoned(identifier);
        Logger.info("Creating new world engine: " + identifier.getLongHash() + "@" + System.identityHashCode(this));
        var world = new WorldEngine(this.createStorage(identifier), this);
        world.abandonKey = identifier.getLongHash();
        world.setSaveCallback(this.savingService::enqueueSave);
        this.activeWorlds.put(identifier, world);
        this.worldCreated(identifier, world);
        return world;
    }

    /** a world engine was created (the client tracks where its sections came from) */
    protected void worldCreated(WorldIdentifier identifier, WorldEngine world) {}

    /** a world engine is about to be closed */
    protected void worldClosing(WorldEngine world) {}

    public void cleanIdle() {
        List<WorldIdentifier> idleWorlds = null;
        {
            long stamp = this.activeWorldLock.readLock();
            for (var pair : this.activeWorlds.entrySet()) {
                if (pair.getValue().isWorldIdle()) {
                    if (idleWorlds == null) idleWorlds = new ArrayList<>();
                    idleWorlds.add(pair.getKey());
                }
            }
            this.activeWorldLock.unlockRead(stamp);
        }

        if (idleWorlds != null) {
            //Shutdown and clear all idle worlds
            long stamp = this.activeWorldLock.writeLock();
            for (var id : idleWorlds) {
                var world = this.activeWorlds.remove(id);
                if (world == null) continue;//Race condition between unlock read and acquire write
                if (!world.isWorldIdle()) {this.activeWorlds.put(id, world); continue;}//No longer idle
                Logger.info("Shutting down idle world: " + id.getLongHash());
                //If is here close and free the world
                this.worldClosing(world);
                world.free();
            }
            this.activeWorldLock.unlockWrite(stamp);
        }
    }

    public void addDebug(List<String> debug) {
        debug.add("MemoryBuffer, Count/Size (mb): " + MemoryBuffer.getCount() + "/" + (MemoryBuffer.getTotalSize()/1_000_000));
        //TODO: fixme, doing this.activeWorlds.values() is not thread safe
        debug.add("I/S/AWSC: " + this.ingestService.getTaskCount() + "/" + this.savingService.getTaskCount() + "/[" + this.activeWorlds.values().stream().map(a->""+a.getActiveSectionCount()).collect(Collectors.joining(", ")) + "]");//Active world section count
    }

    public void shutdown() {
        Logger.info("Shutting down voxy instance");
        this.isRunning = false;
        try {
            this.worldCleaner.join();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        this.cleanIdle();

        if (!this.activeWorlds.isEmpty()) {
            long stamp = this.activeWorldLock.readLock();
            for (var world : this.activeWorlds.values()) {
                this.importManager.cancelImport(world);
            }
            this.activeWorldLock.unlockRead(stamp);
        }

        try {this.ingestService.shutdown();} catch (Exception e) {Logger.error(e);}
        try {this.savingService.shutdown();} catch (Exception e) {Logger.error(e);}


        long stamp = this.activeWorldLock.writeLock();

        if (!this.activeWorlds.isEmpty()) {
            boolean printedNotice = false;
            for (var world : new ArrayList<>(this.activeWorlds.values())) {
                if (world.isWorldUsed()) {
                    if (!printedNotice) {
                        printedNotice = true;
                        Logger.error("Not all worlds shutdown, force closing worlds");
                    }
                    //Dont lock in the loopy thing, this should basicly never happen if it does something horrific happened
                    this.activeWorldLock.unlockWrite(stamp);
                    long waitDeadline = System.nanoTime() + 10_000_000_000L;
                    while (world.isWorldUsed() && System.nanoTime() < waitDeadline) {
                        try {
                            //noinspection BusyWait
                            Thread.sleep(10);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    stamp = this.activeWorldLock.writeLock();
                }
                if (!world.isWorldUsed()) {
                    //Free the world
                    this.worldClosing(world);
                    world.free();
                } else {
                    Logger.error("Timed out waiting for world references to release during shutdown; skipping world.free() to avoid hanging the render thread. " + world.describeUse());
                    logWhoUsesVoxy();
                    abandon(world);
                }
            }
            this.activeWorlds.clear();
        }

        try {this.threadPool.shutdown();} catch (Exception e) {Logger.error(e);}

        Logger.info("Instance shutdown");
        this.activeWorldLock.unlockWrite(stamp);
    }

    //Worlds of a shut down instance that something still used when it closed: their store stays open (and locked) until the last user lets go. They are freed
    //as soon as that happens, and a new world for the same store waits for it, instead of failing on the store's lock file.
    private static final java.util.Map<Long, WorldEngine> ABANDONED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long ABANDONED_GIVE_UP_NANOS = 5L * 60 * 1_000_000_000L;
    private static final long ABANDONED_WAIT_NANOS = 20L * 1_000_000_000L;

    private void abandon(WorldEngine world) {
        long key = world.abandonKey;
        if (ABANDONED.put(key, world) != null) return;
        Thread thread = new Thread(() -> {
            long deadline = System.nanoTime() + ABANDONED_GIVE_UP_NANOS;
            try {
                while (System.nanoTime() < deadline) {
                    if (ABANDONED.get(key) != world) return;
                    if (!world.isWorldUsed()) {
                        //taken out of the map only after the store is closed, so a new world waits for the lock to be gone
                        Logger.info("Freeing the world " + key + " that was still in use when its instance shut down");
                        try {
                            this.worldClosing(world);
                            world.free();
                        } finally {
                            ABANDONED.remove(key, world);
                        }
                        return;
                    }
                    Thread.sleep(250);
                }
                Logger.error("World " + key + " is still in use five minutes after its instance shut down, its store stays locked. " + world.describeUse());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable t) {
                Logger.error("Freeing an abandoned world failed", t);
            }
        }, "Voxy abandoned world cleaner");
        thread.setDaemon(true);
        thread.start();
    }

    private static void awaitAbandoned(WorldIdentifier identifier) {
        long key = identifier.getLongHash();
        if (!ABANDONED.containsKey(key)) return;
        Logger.info("The store of world " + key + " is still held by a world of a closed instance, waiting for it to be freed");
        long deadline = System.nanoTime() + ABANDONED_WAIT_NANOS;
        while (ABANDONED.containsKey(key) && System.nanoTime() < deadline) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (ABANDONED.containsKey(key)) {
            throw new IllegalStateException("The LOD store of this world is still in use by the previous LOD instance (" + ABANDONED.get(key).describeUse() + "); see the log for who holds it");
        }
    }

    /** a world could not be closed: the threads that have voxy code on their stack say who still holds it */
    private static void logWhoUsesVoxy() {
        try {
            StringBuilder out = new StringBuilder("Threads with Voxy/Noviux code running while the world could not be closed:");
            for (var entry : Thread.getAllStackTraces().entrySet()) {
                var frames = entry.getValue();
                boolean ours = false;
                for (var f : frames) if (f.getClassName().startsWith("me.cortex.voxy.")) { ours = true; break; }
                if (!ours || entry.getKey() == Thread.currentThread()) continue;
                out.append("\n  ").append(entry.getKey().getName()).append(':');
                int shown = 0;
                for (var f : frames) {
                    if (shown++ == 12) break;
                    out.append("\n      at ").append(f);
                }
            }
            Logger.error(out.toString());
        } catch (Throwable ignored) {
        }
    }

    public boolean isIngestEnabled(WorldIdentifier worldId) {
        return true;
    }

    public boolean isRunning() {
        return this.isRunning;
    }
}