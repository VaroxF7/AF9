package me.cortex.voxy.client;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.client.core.RenderResourceReuse;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.common.StorageConfigUtil;
import me.cortex.voxy.common.config.ConfigBuildCtx;
import me.cortex.voxy.common.config.section.SectionStorage;
import me.cortex.voxy.common.config.section.SectionStorageConfig;
import me.cortex.voxy.commonImpl.ImportManager;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/** Forge 1.20.1 port. Config is prepared in static state before super() because Java 17 cannot run code before it. */
public class VoxyClientInstance extends VoxyInstance {
    private static Config PENDING_CONFIG;
    private static Path PENDING_BASE;

    private static Object prepare() {
        var basePath = getBasePath().normalize();
        PENDING_BASE = basePath;
        PENDING_CONFIG = StorageConfigUtil.getCreateStorageConfig(Config.class, c->c.version==1&&c.sectionStorageConfig!=null, ()->DEFAULT_STORAGE_CONFIG, basePath);
        return null;
    }

    private final Config config;
    private final Path basePath;

    public VoxyClientInstance() {
        this(prepare());
    }

    private VoxyClientInstance(Object ignored) {
        super();
        this.config = PENDING_CONFIG;
        this.basePath = PENDING_BASE;
        me.cortex.voxy.common.thread.SodiumChunkThreadCoordinator.configureCallbacks(
                () -> !VoxyConfig.CONFIG.dontUseSodiumBuilderThreads,
                () -> {
                    var inst = me.cortex.voxy.commonImpl.VoxyCommon.getInstance();
                    if (inst != null && inst.isRunning()) {
                        inst.updateDedicatedThreads();
                    }
                }
        );
        this.updateDedicatedThreads();
    }

    @Override
    protected boolean shouldCreateInstance() {
        return PENDING_CONFIG != null && !PENDING_CONFIG.disabled;
    }

    @Override
    public void updateDedicatedThreads() {
        //LOD building must never fight the game for cores: at most a quarter of the cores (min 2), and when sharing Embeddium builder threads we subtract active shared workers cleanly
        int desiredTotal = Math.min(VoxyConfig.CONFIG.serviceThreads, Math.max(2, me.cortex.voxy.common.util.cpu.CpuLayout.getCoreCount() / 4));
        int sharedWorkers = VoxyConfig.CONFIG.dontUseSodiumBuilderThreads ? 0 : me.cortex.voxy.common.thread.SodiumChunkThreadCoordinator.getActiveWorkerCount();
        int dedicated = sharedWorkers > 0 ? Math.max(0, desiredTotal - sharedWorkers) : desiredTotal;
        this.setNumThreads(dedicated);
    }

    @Override
    protected ImportManager createImportManager() {
        return new ClientImportManager();
    }

    @Override
    protected SectionStorage createStorage(WorldIdentifier identifier) {
        var ctx = new ConfigBuildCtx();
        ctx.setProperty(ConfigBuildCtx.BASE_SAVE_PATH, this.basePath.toString());
        ctx.setProperty(ConfigBuildCtx.WORLD_IDENTIFIER, identifier.getWorldId());
        ctx.setProperty(ConfigBuildCtx.PLAYER_UUID, Minecraft.getInstance().getUser().getGameProfile().getId().toString().replace(':','-'));
        ctx.pushPath(ConfigBuildCtx.DEFAULT_STORAGE_PATH);
        return this.config.sectionStorageConfig.build(ctx);
    }

    public Path getStorageBasePath() {
        return this.basePath;
    }

    @Override
    public boolean isIngestEnabled(WorldIdentifier worldId) {
        return VoxyConfig.CONFIG.ingestEnabled;
    }

    @Override
    public void shutdown() {
        super.shutdown();
        RenderResourceReuse.clearResources();
    }

    private static class Config {
        public int version = 1;
        public boolean disabled = false;
        public SectionStorageConfig sectionStorageConfig;
    }

    private static final Config DEFAULT_STORAGE_CONFIG;
    static {
        var config = new Config();
        config.sectionStorageConfig = StorageConfigUtil.createDefaultSerializer();
        DEFAULT_STORAGE_CONFIG = config;
    }

    private static Path getBasePath() {
        Path basePath = Minecraft.getInstance().gameDirectory.toPath().resolve(".voxy").resolve("saves");
        var iserver = Minecraft.getInstance().getSingleplayerServer();
        if (iserver != null) {
            basePath = iserver.getWorldPath(LevelResource.ROOT).resolve("voxy");
        } else {
            var netHandle = Minecraft.getInstance().gameMode;
            if (netHandle == null) {
                Logger.error("Network handle null");
                basePath = basePath.resolve("UNKNOWN");
            } else {
                var info = Minecraft.getInstance().getCurrentServer();
                if (info == null) {
                    Logger.error("Server info null");
                    basePath = basePath.resolve("UNKNOWN");
                } else {
                    basePath = basePath.resolve(info.ip.replace(":", "_"));
                }
            }
        }
        return basePath.toAbsolutePath();
    }
}
