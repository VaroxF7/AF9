package me.cortex.voxy.server;

import me.cortex.voxy.common.StorageConfigUtil;
import me.cortex.voxy.common.config.ConfigBuildCtx;
import me.cortex.voxy.common.config.section.SectionStorage;
import me.cortex.voxy.common.config.section.SectionStorageConfig;
import me.cortex.voxy.commonImpl.VoxyInstance;
import me.cortex.voxy.commonImpl.WorldIdentifier;

import java.nio.file.Path;

/**
 * The LOD store of a dedicated server: the same storage as a hosted world's ({@code <world>/voxy}, one folder per dimension), with no renderer.
 * Config is prepared in static state before super() because Java 17 cannot run code before it (as in VoxyClientInstance).
 */
public final class ServerVoxyInstance extends VoxyInstance {
    private static Config PENDING_CONFIG;
    private static Path PENDING_BASE;

    private final Config config;
    private final Path basePath;

    static ServerVoxyInstance create(Path worldRoot) {
        PENDING_BASE = worldRoot.resolve("voxy").toAbsolutePath().normalize();
        PENDING_CONFIG = StorageConfigUtil.getCreateStorageConfig(Config.class, c -> c.version == 1 && c.sectionStorageConfig != null, ServerVoxyInstance::defaultConfig, PENDING_BASE);
        return new ServerVoxyInstance();
    }

    private ServerVoxyInstance() {
        super();
        this.config = PENDING_CONFIG;
        this.basePath = PENDING_BASE;
        this.updateDedicatedThreads();
    }

    @Override
    protected boolean shouldCreateInstance() {
        return PENDING_CONFIG != null && !PENDING_CONFIG.disabled;
    }

    @Override
    public void updateDedicatedThreads() {
        // LOD building on a server must leave the cores to the game: a quarter of them, at least one
        this.setNumThreads(Math.max(1, Runtime.getRuntime().availableProcessors() / 4));
    }

    @Override
    protected SectionStorage createStorage(WorldIdentifier identifier) {
        var ctx = new ConfigBuildCtx();
        ctx.setProperty(ConfigBuildCtx.BASE_SAVE_PATH, this.basePath.toString());
        ctx.setProperty(ConfigBuildCtx.WORLD_IDENTIFIER, identifier.getWorldId());
        ctx.setProperty(ConfigBuildCtx.PLAYER_UUID, "server");
        ctx.pushPath(ConfigBuildCtx.DEFAULT_STORAGE_PATH);
        return this.config.sectionStorageConfig.build(ctx);
    }

    @Override
    public boolean isIngestEnabled(WorldIdentifier worldId) {
        return LodServerConfig.get().enabled;
    }

    /** same fields as the client's storage config, so a hosted world's config.json reads on both */
    private static class Config {
        public int version = 1;
        public boolean disabled = false;
        public SectionStorageConfig sectionStorageConfig;
    }

    private static Config defaultConfig() {
        var config = new Config();
        config.sectionStorageConfig = StorageConfigUtil.createDefaultSerializer();
        return config;
    }
}
