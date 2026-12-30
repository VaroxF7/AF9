package brachy.modularui.utils.sides;

import brachy.modularui.ModularUI;
import brachy.modularui.utils.RegistryAccessContainer;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import io.netty.buffer.ByteBuf;
import org.jetbrains.annotations.Nullable;

public final class SidedAccessHelper {

    private SidedAccessHelper() {}

    public static RegistryAccess getRegistries() {
        if (ModularUI.isClientThread()) {
            RegistryAccess registries = ClientCallWrapper.getClientRegistries();
            if (registries != null) return registries;
        } else {
            MinecraftServer server = getServer();
            if (server != null) return server.registryAccess();
        }
        return RegistryAccessContainer.current();
    }

    public static RecipeAccess getRecipeAccess() {
        if (ModularUI.isClientThread()) {
            return ClientCallWrapper.getClientRecipeAccess();
        } else {
            return getServer().getRecipeManager();
        }
    }

    public static RegistryFriendlyByteBuf makeRegistryByteBuf(ByteBuf buffer) {
        return new RegistryFriendlyByteBuf(buffer, getRegistries(), ConnectionType.NEOFORGE);
    }

    private static @Nullable MinecraftServer getServer() {
        return ServerLifecycleHooks.getCurrentServer();
    }
}
