package com.blakebr0.mysticalagriculture.client;

import com.blakebr0.mysticalagriculture.client.screen.EnchanterScreen;
import com.blakebr0.mysticalagriculture.client.screen.EssenceFurnaceScreen;
import com.blakebr0.mysticalagriculture.client.screen.HarvesterScreen;
import com.blakebr0.mysticalagriculture.client.screen.OreInfuserScreen;
import com.blakebr0.mysticalagriculture.client.screen.ReprocessorScreen;
import com.blakebr0.mysticalagriculture.client.screen.SoulExtractorScreen;
import com.blakebr0.mysticalagriculture.client.screen.SouliumSpawnerScreen;
import com.blakebr0.mysticalagriculture.client.screen.TinkeringTableScreen;
import com.blakebr0.mysticalagriculture.init.ModMenuTypes;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ModMenuScreens {
    @SubscribeEvent
    public void onRegisterMenuScreens(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, helper -> {
            helper.register(ModMenuTypes.TINKERING_TABLE.getId(), (MenuScreens.ScreenConstructor<?, ?>) TinkeringTableScreen::new);
            helper.register(ModMenuTypes.ENCHANTER.getId(), (MenuScreens.ScreenConstructor<?, ?>) EnchanterScreen::new);
            helper.register(ModMenuTypes.FURNACE.getId(), (MenuScreens.ScreenConstructor<?, ?>) EssenceFurnaceScreen::new);
            helper.register(ModMenuTypes.REPROCESSOR.getId(), (MenuScreens.ScreenConstructor<?, ?>) ReprocessorScreen::new);
            helper.register(ModMenuTypes.SOUL_EXTRACTOR.getId(), (MenuScreens.ScreenConstructor<?, ?>) SoulExtractorScreen::new);
            helper.register(ModMenuTypes.HARVESTER.getId(), (MenuScreens.ScreenConstructor<?, ?>) HarvesterScreen::new);
            helper.register(ModMenuTypes.SOULIUM_SPAWNER.getId(), (MenuScreens.ScreenConstructor<?, ?>) SouliumSpawnerScreen::new);
            helper.register(ModMenuTypes.ORE_INFUSER.getId(), (MenuScreens.ScreenConstructor<?, ?>) OreInfuserScreen::new);
        });
    }
}
