package com.ashfall.quests;

import com.ashfall.quests.client.AshfallQuestsClient;
import com.ashfall.quests.neoforge.AshfallQuestsServerRuntime;
import com.ashfall.quests.neoforge.GameItems;
import com.ashfall.quests.network.AshfallQuestsNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ashfall Quests — clean-room Quest &amp; Team Management mod for Minecraft 26.4.1 NeoForge.
 * Replaces FTB Quests &amp; FTB Teams ONLY (zero chunk claiming, zero ultimine, zero essentials).
 */
@Mod(AshfallQuests.MOD_ID)
public final class AshfallQuests {

    public static final String MOD_ID = "ashfall_quests";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public AshfallQuests(IEventBus modEventBus) {
        GameItems.init();
        modEventBus.addListener(AshfallQuestsNetwork::registerPayloads);
        AshfallQuestsServerRuntime.registerGameEvents(NeoForge.EVENT_BUS);

        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            AshfallQuestsClient.init(modEventBus, NeoForge.EVENT_BUS);
        }

        LOGGER.info("Ashfall Quests initialized (mod_id={})", MOD_ID);
    }
}
