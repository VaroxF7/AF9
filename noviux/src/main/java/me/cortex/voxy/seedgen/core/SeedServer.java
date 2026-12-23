package me.cortex.voxy.seedgen.core;

import com.mojang.authlib.GameProfile;
import net.minecraft.SystemReport;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * What a world generation feature finds behind {@code level.getServer()} while SeedGen builds far terrain: the structure templates, the registries and the data
 * of the world, and nothing else. It is no server: it is never constructed, started or ticked, and it is not the server of the world being played.
 */
final class SeedServer extends MinecraftServer {
    private SeedLevel level;
    private RegistryAccess.Frozen access;
    private StructureTemplateManager templates;
    private ResourceManager resources;

    private SeedServer() {
        super(null, null, null, null, null, null, null, null);
    }

    /** @param level null while there is only data and no world yet
     *  @param storage an empty save folder of its own, for mods that keep files next to the world */
    static SeedServer create(SeedLevel level, RegistryAccess.Frozen access, StructureTemplateManager templates, ResourceManager resources, LevelStorageSource.LevelStorageAccess storage) {
        SeedServer server = Phantom.allocate(SeedServer.class);
        server.level = level;
        server.access = access;
        server.templates = templates;
        server.resources = resources;
        Phantom.setFields(server, MinecraftServer.class, LevelStorageSource.LevelStorageAccess.class, storage);
        return server;
    }

    @Override public StructureTemplateManager getStructureManager() { return this.templates; }
    @Override public RegistryAccess.Frozen registryAccess() { return this.access; }
    @Override public ResourceManager getResourceManager() { return this.resources; }
    @Override public ServerLevel getLevel(ResourceKey<Level> dimension) { return this.level != null && dimension == this.level.dimension() ? this.level : null; }
    @Override public Iterable<ServerLevel> getAllLevels() { return this.level == null ? java.util.List.of() : java.util.List.of(this.level); }
    @Override public boolean isSameThread() { return true; }
    @Override public int getTickCount() { return 0; }
    @Override public String toString() { return "SeedGen's stand-in server"; }
    @Override public int hashCode() { return System.identityHashCode(this); }

    // the abstract methods of a server; nothing asks for them here
    @Override protected boolean initServer() { return false; }
    @Override public int getOperatorUserPermissionLevel() { return 0; }
    @Override public int getFunctionCompilationLevel() { return 0; }
    @Override public boolean shouldRconBroadcast() { return false; }
    @Override public SystemReport fillServerSystemReport(SystemReport report) { return report; }
    @Override public boolean isDedicatedServer() { return false; }
    @Override public int getRateLimitPacketsPerSecond() { return 0; }
    @Override public boolean isEpollEnabled() { return false; }
    @Override public boolean isCommandBlockEnabled() { return false; }
    @Override public boolean isPublished() { return false; }
    @Override public boolean shouldInformAdmins() { return false; }
    @Override public boolean isSingleplayerOwner(GameProfile profile) { return false; }

    static FeatureFlagSet flags() { return FeatureFlags.DEFAULT_FLAGS; }
}
