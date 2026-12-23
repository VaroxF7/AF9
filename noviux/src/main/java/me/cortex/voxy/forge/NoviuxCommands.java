package me.cortex.voxy.forge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.cortex.voxy.client.ClientImportManager;
import me.cortex.voxy.client.VoxyClientInstance;
import me.cortex.voxy.client.core.IVoxyRenderSystemHolder;
import me.cortex.voxy.common.util.HardwareProfile;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import me.cortex.voxy.commonImpl.importers.DHImporter;
import me.cortex.voxy.commonImpl.importers.WorldImporter;
import me.cortex.voxy.seedgen.SeedGenVerify;
import me.cortex.voxy.seedgen.SeedSource;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import me.cortex.voxy.seedgen.gpu.SeedGpu;
import me.cortex.voxy.seedgen.voxy.AutoFill;
import me.cortex.voxy.seedgen.voxy.FillProgress;
import me.cortex.voxy.seedgen.voxy.SeedFill;
import me.cortex.voxy.seedgen.voxy.SeedGenBench;
import me.cortex.voxy.seedgen.voxy.WorldClosing;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Client commands of the Voxy port: /voxy reload, status, import world|raw|zip|current|bobby|distant_horizons, import cancel.
 * Imports read saved files on background threads only and write into the LOD database; nothing here touches or ticks a server.
 */
public final class NoviuxCommands {
    private NoviuxCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> d) {
        var imports = Commands.literal("import")
                .then(Commands.literal("world")
                        .then(Commands.argument("world_name", StringArgumentType.string())
                                .suggests((c, sb) -> dirSuggester(Minecraft.getInstance().gameDirectory.toPath().resolve("saves"), sb))
                                .executes(NoviuxCommands::importWorld)))
                .then(Commands.literal("bobby")
                        .then(Commands.argument("world_name", StringArgumentType.string())
                                .suggests((c, sb) -> dirSuggester(Minecraft.getInstance().gameDirectory.toPath().resolve(".bobby"), sb))
                                .executes(NoviuxCommands::importBobby)))
                .then(Commands.literal("raw")
                        .then(Commands.argument("path", StringArgumentType.string())
                                .executes(NoviuxCommands::importRaw)))
                .then(Commands.literal("zip")
                        .then(Commands.argument("zipPath", StringArgumentType.string())
                                .executes(NoviuxCommands::importZip)
                                .then(Commands.argument("innerPath", StringArgumentType.string())
                                        .executes(NoviuxCommands::importZip))))
                .then(Commands.literal("current")
                        .executes(NoviuxCommands::importCurrent))
                .then(Commands.literal("cancel")
                        .executes(NoviuxCommands::cancelImport));
        if (DHImporter.HasRequiredLibraries) {
            imports = imports.then(Commands.literal("distant_horizons")
                    .then(Commands.argument("sqlDbPath", StringArgumentType.string())
                            .executes(NoviuxCommands::importDistantHorizons)));
        }
        var seedgen = Commands.literal("seedgen")
                .then(Commands.literal("start")
                        .executes(c -> seedgenStart(c, VoxySeedGenConfig.get().fillRadius))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(VoxySeedGenConfig.MIN_RADIUS, VoxySeedGenConfig.MAX_RADIUS))
                                .executes(c -> seedgenStart(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("pregen")
                        .then(Commands.argument("chunks", LongArgumentType.longArg(64L, 400000000L))
                                .executes(c -> tell(c, SeedFill.pregen(LongArgumentType.getLong(c, "chunks"))))
                                .then(Commands.argument("threads", IntegerArgumentType.integer(1, VoxySeedGenConfig.maxThreads()))
                                        .executes(c -> tell(c, SeedFill.pregen(LongArgumentType.getLong(c, "chunks"), IntegerArgumentType.getInteger(c, "threads")))))))
                .then(Commands.literal("stop").executes(c -> say(c, switch (SeedFill.stop()) {
                    case NOTHING_RAN -> "SeedGen is not running.";
                    case STILL_REFINES -> "SeedGen stopped: it builds no new land. What it built still gets finer as you come closer; /voxy seedgen stop once more ends that too. /voxy seedgen start goes on.";
                    case ENDED -> "SeedGen stopped completely. What it built stays, but it gets no finer when you come closer. /voxy seedgen start goes on.";
                })))
                .then(Commands.literal("status").executes(c -> {
                    tell(c, SeedFill.status());
                    say(c, HardwareProfile.get().describe());
                    return say(c, SeedGpu.status().describe());
                }))
                .then(Commands.literal("rebuild").executes(c -> {
                    FillProgress.forget();
                    return seedgenStart(c, VoxySeedGenConfig.get().fillRadius);
                }))
                .then(Commands.literal("seed")
                        .then(Commands.literal("clear").executes(c -> {
                            SeedSource.forget();
                            return say(c, "The typed seed is forgotten.");
                        }))
                        .then(Commands.argument("seed", LongArgumentType.longArg()).executes(c -> {
                            SeedSource.typeSeed(LongArgumentType.getLong(c, "seed"));
                            return say(c, "SeedGen uses this seed until you leave the game. Start it with /voxy seedgen start");
                        })))
                .then(Commands.literal("verify")
                        .executes(c -> seedgenVerify(c, 8))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 32))
                                .executes(c -> seedgenVerify(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("bench")
                        .executes(c -> seedgenBench(c, 3))
                        .then(Commands.argument("tiles", IntegerArgumentType.integer(1, 8))
                                .executes(c -> seedgenBench(c, IntegerArgumentType.getInteger(c, "tiles")))));
        d.register(Commands.literal("voxy")
                .then(Commands.literal("reload").executes(NoviuxCommands::reload))
                .then(seedgen)
                .then(Commands.literal("mapsync")
                        .then(Commands.literal("status").executes(c -> say(c, "Map sync: " + me.cortex.voxy.forge.mapsync.MapSync.status())))
                        .then(Commands.literal("reset").executes(c -> say(c, me.cortex.voxy.forge.mapsync.MapSync.reset()))))
                .then(Commands.literal("status").executes(NoviuxCommands::status))
                .then(imports));
    }

    private static int say(CommandContext<CommandSourceStack> ctx, String msg) {
        return tell(ctx, Component.literal(msg));
    }

    private static int tell(CommandContext<CommandSourceStack> ctx, Component msg) {
        ctx.getSource().sendSuccess(() -> msg, false);
        return 0;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String msg) {
        ctx.getSource().sendFailure(Component.literal(msg));
        return 1;
    }

    private static VoxyClientInstance instance(CommandContext<CommandSourceStack> ctx) {
        var instance = VoxyCommon.getInstance();
        if (!(instance instanceof VoxyClientInstance ci)) {
            fail(ctx, "Voxy (Noviux) must be enabled in settings to use this");
            return null;
        }
        return ci;
    }

    private static int seedgenStart(CommandContext<CommandSourceStack> ctx, int radius) {
        return tell(ctx, SeedFill.start(radius));
    }

    /** compares what SeedGen builds with the chunks the client has loaded around the player; all differences are in noviux-seedgen-verify.txt */
    private static int seedgenVerify(CommandContext<CommandSourceStack> ctx, int radius) {
        SeedGenVerify.start(radius, line -> say(ctx, line));
        return 0;
    }

    private static int seedgenBench(CommandContext<CommandSourceStack> ctx, int tiles) {
        SeedGenBench.start(tiles, line -> say(ctx, line));
        return 0;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        if (instance(ctx) == null) return 1;
        var holder = IVoxyRenderSystemHolder.getNullableHolder();
        if (holder != null) holder.voxy$shutdownRenderer();
        // a running fill holds the store open: it stops first (the shutdown hooks do the sync), and starts again after the reload
        WorldClosing.closing();
        VoxyCommon.shutdownInstance();
        System.gc();
        VoxyCommon.createInstance();
        WorldClosing.opened();
        AutoFill.restart();
        var r = Minecraft.getInstance().levelRenderer;
        if (r != null) r.allChanged();
        say(ctx, "Noviux: LOD instance reloaded");
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        var instance = VoxyCommon.getInstance();
        if (instance == null) {
            say(ctx, "Noviux: no LOD instance active");
            return 0;
        }
        var engine = WorldIdentifier.ofEngineNullable(Minecraft.getInstance().level);
        boolean importing = false;
        if (engine != null && instance instanceof VoxyClientInstance ci) {
            importing = ci.getImportManager().isImporting(engine);
        }
        say(ctx, "Noviux: LOD instance active, renderer " + (IVoxyRenderSystemHolder.getNullable() != null ? "running" : "not running")
                + ", ingest " + (me.cortex.voxy.client.config.VoxyConfig.CONFIG.ingestEnabled ? "on" : "off")
                + (importing ? ", import running: " + ClientImportManager.lastCompleted + "/" + ClientImportManager.lastOutOf + " chunks" : ", no import running"));
        return 0;
    }

    private static boolean fileBasedImporter(CommandContext<CommandSourceStack> ctx, File directory) {
        var instance = instance(ctx);
        if (instance == null) return false;
        if (!directory.isDirectory()) {
            fail(ctx, "Not a directory: " + directory);
            return false;
        }
        var engine = WorldIdentifier.ofEngine(Minecraft.getInstance().level);
        if (engine == null) return false;
        boolean started = instance.getImportManager().makeAndRunIfNone(engine, () -> {
            var importer = new WorldImporter(engine, Minecraft.getInstance().level, instance.getServiceManager(), instance.savingServiceRateLimiter);
            importer.importRegionDirectoryAsync(directory);
            return importer;
        });
        if (started) say(ctx, "Noviux: import started from " + directory);
        else fail(ctx, "An import is already running for this world (/voxy import cancel)");
        return started;
    }

    private static int importRaw(CommandContext<CommandSourceStack> ctx) {
        return fileBasedImporter(ctx, new File(StringArgumentType.getString(ctx, "path"))) ? 0 : 1;
    }

    private static int importBobby(CommandContext<CommandSourceStack> ctx) {
        var file = new File(".bobby").toPath().resolve(StringArgumentType.getString(ctx, "world_name")).toFile();
        return fileBasedImporter(ctx, file) ? 0 : 1;
    }

    private static int importWorld(CommandContext<CommandSourceStack> ctx) {
        var name = StringArgumentType.getString(ctx, "world_name");
        var file = new File("saves").toPath().resolve(name);
        name = name.toLowerCase(Locale.ROOT);
        if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
        if (file.resolve("level.dat").toFile().exists()) {
            var dimFile = DimensionType.getStorageFolder(Minecraft.getInstance().level.dimension(), file).resolve("region").toFile();
            if (!dimFile.isDirectory()) return fail(ctx, "No region folder for the current dimension in that world");
            return fileBasedImporter(ctx, dimFile) ? 0 : 1;
        } else {
            if (!name.endsWith("region")) file = file.resolve("region");
            return fileBasedImporter(ctx, file.toFile()) ? 0 : 1;
        }
    }

    private static int importCurrent(CommandContext<CommandSourceStack> ctx) {
        var localServer = Minecraft.getInstance().getSingleplayerServer();
        if (localServer == null) return fail(ctx, "You must be in single player to use this command");
        var regionPath = DimensionType.getStorageFolder(Minecraft.getInstance().level.dimension(), localServer.getWorldPath(LevelResource.ROOT)).resolve("region");
        if (!regionPath.toFile().isDirectory()) return fail(ctx, "Cannot find the region folder for the current dimension");
        return fileBasedImporter(ctx, regionPath.toFile()) ? 0 : 1;
    }

    private static int importZip(CommandContext<CommandSourceStack> ctx) {
        var instance = instance(ctx);
        if (instance == null) return 1;
        var zip = new File(StringArgumentType.getString(ctx, "zipPath"));
        if (!zip.isFile()) return fail(ctx, "Zip file not found: " + zip);
        String innerDir = "region/";
        try {
            innerDir = StringArgumentType.getString(ctx, "innerPath");
        } catch (Exception ignored) {}
        String finalInner = innerDir;
        var engine = WorldIdentifier.ofEngine(Minecraft.getInstance().level);
        if (engine == null) return 1;
        boolean started = instance.getImportManager().makeAndRunIfNone(engine, () -> {
            var importer = new WorldImporter(engine, Minecraft.getInstance().level, instance.getServiceManager(), instance.savingServiceRateLimiter);
            importer.importZippedRegionDirectoryAsync(zip, finalInner);
            return importer;
        });
        if (started) say(ctx, "Noviux: zip import started");
        else fail(ctx, "An import is already running for this world (/voxy import cancel)");
        return started ? 0 : 1;
    }

    private static int importDistantHorizons(CommandContext<CommandSourceStack> ctx) {
        var instance = instance(ctx);
        if (instance == null) return 1;
        var dbFile = new File(StringArgumentType.getString(ctx, "sqlDbPath"));
        if (dbFile.isDirectory()) dbFile = dbFile.toPath().resolve("DistantHorizons.sqlite").toFile();
        if (!dbFile.exists()) return fail(ctx, "Database not found: " + dbFile);
        File db = dbFile;
        var engine = WorldIdentifier.ofEngine(Minecraft.getInstance().level);
        if (engine == null) return 1;
        boolean started = instance.getImportManager().makeAndRunIfNone(engine, () ->
                new DHImporter(db, engine, Minecraft.getInstance().level, instance.getServiceManager(), instance.savingServiceRateLimiter));
        if (started) say(ctx, "Noviux: Distant Horizons import started");
        else fail(ctx, "An import is already running for this world (/voxy import cancel)");
        return started ? 0 : 1;
    }

    private static int cancelImport(CommandContext<CommandSourceStack> ctx) {
        var instance = instance(ctx);
        if (instance == null) return 1;
        var world = WorldIdentifier.ofEngineNullable(Minecraft.getInstance().level);
        if (world != null && instance.getImportManager().cancelImport(world)) {
            say(ctx, "Noviux: import cancelled");
            return 0;
        }
        return fail(ctx, "No import is running");
    }

    private static CompletableFuture<Suggestions> dirSuggester(Path dir, SuggestionsBuilder sb) {
        var str = sb.getRemaining().replace("\\\\", "\\").replace("\\", "/");
        if (str.startsWith("\"")) str = str.substring(1);
        if (str.endsWith("\"")) str = str.substring(0, str.length() - 1);
        var remaining = str;
        if (str.contains("/")) {
            int idx = str.lastIndexOf('/');
            remaining = str.substring(idx + 1);
            try {
                dir = dir.resolve(str.substring(0, idx));
            } catch (Exception e) {
                return Suggestions.empty();
            }
            str = str.substring(0, idx + 1);
        } else {
            str = "";
        }
        try (var list = Files.list(dir)) {
            for (var world : list.toList()) {
                if (!world.toFile().isDirectory()) continue;
                var wn = world.getFileName().toString();
                if (wn.equals(remaining)) continue;
                if (SharedSuggestionProvider.matchesSubStr(remaining, wn) || SharedSuggestionProvider.matchesSubStr(remaining, '"' + wn)) {
                    sb.suggest(StringArgumentType.escapeIfRequired(str + wn + "/"));
                }
            }
        } catch (IOException ignored) {}
        return sb.buildFuture();
    }
}
