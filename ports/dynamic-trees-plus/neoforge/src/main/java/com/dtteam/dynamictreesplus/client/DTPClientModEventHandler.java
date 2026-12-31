package com.dtteam.dynamictreesplus.client;

import com.dtteam.dynamictreesplus.DynamicTreesPlus;
import com.dtteam.dynamictreesplus.model.blockstate.UnbakedCactusBranchModel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = DynamicTreesPlus.MOD_ID, value = Dist.CLIENT)
public final class DTPClientModEventHandler {

    @SubscribeEvent
    public static void onRegisterClientRegistries(RegisterEvent event) {
        event.register(NeoForgeClientRegistries.Keys.BLOCK_STATE_MODEL_TYPE, helper ->
                helper.register(DynamicTreesPlus.CACTUS, UnbakedCactusBranchModel.CODEC));
    }

}
