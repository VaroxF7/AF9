package com.blakebr0.mysticalagriculture.init;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.container.EnchanterContainer;
import com.blakebr0.mysticalagriculture.container.EssenceFurnaceContainer;
import com.blakebr0.mysticalagriculture.container.HarvesterContainer;
import com.blakebr0.mysticalagriculture.container.OreInfuserContainer;
import com.blakebr0.mysticalagriculture.container.ReprocessorContainer;
import com.blakebr0.mysticalagriculture.container.SoulExtractorContainer;
import com.blakebr0.mysticalagriculture.container.SouliumSpawnerContainer;
import com.blakebr0.mysticalagriculture.container.TinkeringTableContainer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenuTypes {
    public static final DeferredRegister<MenuType<?>> REGISTRY = DeferredRegister.create(Registries.MENU, MysticalAgriculture.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<TinkeringTableContainer>> TINKERING_TABLE = REGISTRY.register("tinkering_table", () -> IMenuTypeExtension.create(TinkeringTableContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<EnchanterContainer>> ENCHANTER = REGISTRY.register("enchanter", () -> IMenuTypeExtension.create(EnchanterContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<EssenceFurnaceContainer>> FURNACE = REGISTRY.register("furnace", () -> IMenuTypeExtension.create(EssenceFurnaceContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<ReprocessorContainer>> REPROCESSOR = REGISTRY.register("reprocessor", () -> IMenuTypeExtension.create(ReprocessorContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<SoulExtractorContainer>> SOUL_EXTRACTOR = REGISTRY.register("soul_extractor", () -> IMenuTypeExtension.create(SoulExtractorContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<HarvesterContainer>> HARVESTER = REGISTRY.register("harvester", () -> IMenuTypeExtension.create(HarvesterContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<SouliumSpawnerContainer>> SOULIUM_SPAWNER = REGISTRY.register("soulium_spawner", () -> IMenuTypeExtension.create(SouliumSpawnerContainer::new));
    public static final DeferredHolder<MenuType<?>, MenuType<OreInfuserContainer>> ORE_INFUSER = REGISTRY.register("ore_infuser", () -> IMenuTypeExtension.create(OreInfuserContainer::new));
}
