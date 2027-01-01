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
import com.blakebr0.mysticalagriculture.container.TinkeringTableContainer;
import com.blakebr0.mysticalagriculture.container.EnchanterContainer;
import com.blakebr0.mysticalagriculture.container.EssenceFurnaceContainer;
import com.blakebr0.mysticalagriculture.container.ReprocessorContainer;
import com.blakebr0.mysticalagriculture.container.SoulExtractorContainer;
import com.blakebr0.mysticalagriculture.container.HarvesterContainer;
import com.blakebr0.mysticalagriculture.container.SouliumSpawnerContainer;
import com.blakebr0.mysticalagriculture.container.OreInfuserContainer;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class ModMenuScreens {
    @SubscribeEvent
    public void onRegisterMenuScreens(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, helper -> {
            helper.register(ModMenuTypes.TINKERING_TABLE.getId(), (MenuScreens.ScreenConstructor<TinkeringTableContainer, TinkeringTableScreen>) TinkeringTableScreen::new);
            helper.register(ModMenuTypes.ENCHANTER.getId(), (MenuScreens.ScreenConstructor<EnchanterContainer, EnchanterScreen>) EnchanterScreen::new);
            helper.register(ModMenuTypes.FURNACE.getId(), (MenuScreens.ScreenConstructor<EssenceFurnaceContainer, EssenceFurnaceScreen>) EssenceFurnaceScreen::new);
            helper.register(ModMenuTypes.REPROCESSOR.getId(), (MenuScreens.ScreenConstructor<ReprocessorContainer, ReprocessorScreen>) ReprocessorScreen::new);
            helper.register(ModMenuTypes.SOUL_EXTRACTOR.getId(), (MenuScreens.ScreenConstructor<SoulExtractorContainer, SoulExtractorScreen>) SoulExtractorScreen::new);
            helper.register(ModMenuTypes.HARVESTER.getId(), (MenuScreens.ScreenConstructor<HarvesterContainer, HarvesterScreen>) HarvesterScreen::new);
            helper.register(ModMenuTypes.SOULIUM_SPAWNER.getId(), (MenuScreens.ScreenConstructor<SouliumSpawnerContainer, SouliumSpawnerScreen>) SouliumSpawnerScreen::new);
            helper.register(ModMenuTypes.ORE_INFUSER.getId(), (MenuScreens.ScreenConstructor<OreInfuserContainer, OreInfuserScreen>) OreInfuserScreen::new);
        });
    }
}
