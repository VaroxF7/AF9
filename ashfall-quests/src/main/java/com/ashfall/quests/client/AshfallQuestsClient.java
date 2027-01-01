package com.ashfall.quests.client;

import com.ashfall.quests.AshfallQuests;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

/**
 * Client-only initializer registering keybinds, the pinned quest HUD layer,
 * and keybind tick handling.
 */
public final class AshfallQuestsClient {

    public static final KeyMapping.Category KEY_CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(AshfallQuests.MOD_ID, "keys"));

    public static final KeyMapping OPEN_QUEST_BOOK_KEY = new KeyMapping(
            "key.ashfall_quests.open_book",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_G,
            KEY_CATEGORY
    );

    private AshfallQuestsClient() {
    }

    public static void init(IEventBus modBus, IEventBus gameBus) {
        modBus.addListener(AshfallQuestsClient::onRegisterKeys);
        modBus.addListener(AshfallQuestsClient::onRegisterHudLayers);
        modBus.addListener(PackPictures::onAddPackFinders);
        gameBus.addListener(AshfallQuestsClient::onClientTick);
        gameBus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> AshfallQuestsClientState.onDisconnect());
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(KEY_CATEGORY);
        event.register(OPEN_QUEST_BOOK_KEY);
    }

    private static void onRegisterHudLayers(RegisterHudLayersEvent event) {
        event.registerAbove(VanillaHudLayers.HOTBAR, PinnedQuestHudOverlay.LAYER_ID, new PinnedQuestHudOverlay());
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        if (mc.player.tickCount % 20 == 0) {
            AshfallQuestsClientState.checkLanguage();
        }
        while (mc.gui.screen() == null && OPEN_QUEST_BOOK_KEY.consumeClick()) {
            AshfallQuestsClientState.openBook("");
        }
    }
}
