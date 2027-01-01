package brachy.modularui.client;

import brachy.modularui.drawable.schema.SchemaPipRenderer;
import brachy.modularui.drawable.schema.SchemaRenderState;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import brachy.modularui.ModularUI;
import brachy.modularui.ModularUIMenuTypes;
import brachy.modularui.animation.AnimatorManager;
import brachy.modularui.api.drawable.IIcon;
import brachy.modularui.drawable.DrawableTooltipComponent;
import brachy.modularui.drawable.HoverableIcon;
import brachy.modularui.drawable.Icon;
import brachy.modularui.drawable.InteractableIcon;
import brachy.modularui.drawable.TooltipComponentIcon;
import brachy.modularui.drawable.DelegateIcon;
import brachy.modularui.drawable.text.KeyIcon;
import brachy.modularui.drawable.text.TextIcon;
import brachy.modularui.network.ModularNetwork;
import brachy.modularui.screen.ContainerScreenWrapper;
import brachy.modularui.screen.ModularContainerMenu;
import brachy.modularui.test.TestHandler;
import brachy.modularui.theme.ThemeManager;
import brachy.modularui.utils.CursorHandler;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import it.unimi.dsi.fastutil.floats.FloatUnaryOperator;
import lombok.Getter;

import java.util.function.Function;

@Mod(value = ModularUI.MOD_ID, dist = Dist.CLIENT)
public class ModularUIClient {

    @Getter
    private static final DeltaTracker.Timer timer60Fps = new DeltaTracker.Timer(60f, 0, FloatUnaryOperator.identity());

    public ModularUIClient(IEventBus modBus, ModContainer modContainer) {
        modBus.addListener(this::onPreInit);
        modBus.addListener(this::registerScreens);
        modBus.addListener((RegisterPictureInPictureRenderersEvent event) -> event.register(SchemaRenderState.class,
                SchemaPipRenderer::new));
        modBus.addListener(this::onRegisterClientTooltipComponents);
        modBus.addListener(this::onRegisterAssetReloadListeners);

        IEventBus forgeBus = NeoForge.EVENT_BUS;
        forgeBus.addListener(this::onUnloadWorld);

        if (!ModularUI.isDataGen()) {
            CursorHandler.init();
            AnimatorManager.init();
        }
    }

    protected void onPreInit(FMLConstructModEvent event) {
        TestHandler.onPreInit();
    }

    public void registerScreens(final RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, helper -> helper.register(
                ModularUIMenuTypes.MODULAR_CONTAINER.getId(),
                (MenuScreens.ScreenConstructor<ModularContainerMenu, ContainerScreenWrapper>) ContainerScreenWrapper::new));
    }

    private void onRegisterClientTooltipComponents(RegisterClientTooltipComponentFactoriesEvent event) {
        Function<IIcon, ClientTooltipComponent> factory = DrawableTooltipComponent::new;
        event.register(Icon.class, factory);
        event.register(DelegateIcon.class, factory);
        event.register(HoverableIcon.class, factory);
        event.register(InteractableIcon.class, factory);
        event.register(KeyIcon.class, factory);
        event.register(TextIcon.class, factory);
        event.register(TooltipComponentIcon.class, TooltipComponentIcon::clientComponent);
    }

    public void onRegisterAssetReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(ModularUI.id("themes"), ThemeManager.INSTANCE);
    }

    private void onUnloadWorld(LevelEvent.Unload event) {
        Player player = Minecraft.getInstance().player;
        if (player != null) {
            ModularNetwork.CLIENT.onPlayerLeave(player);

            if (Minecraft.getInstance().hasSingleplayerServer()) {
                ModularNetwork.SERVER.onPlayerLeave(player);
            }
        }
    }
}
