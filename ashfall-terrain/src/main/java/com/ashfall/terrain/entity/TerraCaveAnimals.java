package com.ashfall.terrain.entity;

import java.util.List;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;
import com.ashfall.terrain.TerraBlocks;

/** The animals of the caves: the Sulfur Cube of the sulfur caves. Where it lives is in {@code data/ashfall_terrain/worldgen/biome/sulfur_caves.json}. */
public final class TerraCaveAnimals {

    private TerraCaveAnimals() {}

    /** The slime rules make it half a block (small) or a block (grown) wide. */
    public static final RegistryObject<EntityType<SulfurCube>> SULFUR_CUBE = TerraSeaAnimals.TYPES.register("sulfur_cube",
            () -> EntityType.Builder.of(SulfurCube::new, MobCategory.MONSTER).sized(1.92F, 1.92F).clientTrackingRange(10).updateInterval(1).build("sulfur_cube"));

    public static final RegistryObject<Item> SULFUR_CUBE_EGG = TerraBlocks.ITEMS.register("sulfur_cube_spawn_egg",
            () -> new ForgeSpawnEggItem(SULFUR_CUBE, 0xDDD879, 0x9C7D33, new Item.Properties()));
    public static final RegistryObject<Item> SULFUR_CUBE_BUCKET = TerraBlocks.ITEMS.register("sulfur_cube_bucket",
            () -> new SulfurCubeBucketItem(new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET)));

    /** what belongs in the creative tab of the spawn eggs */
    public static final List<RegistryObject<Item>> ITEMS = List.of(SULFUR_CUBE_EGG, SULFUR_CUBE_BUCKET);

    /** Call before the registries are attached to the mod bus. */
    public static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(SULFUR_CUBE.get(), Monster.createMonsterAttributes().build()));
        modBus.addListener((SpawnPlacementRegisterEvent event) -> event.register(SULFUR_CUBE.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mob::checkMobSpawnRules, SpawnPlacementRegisterEvent.Operation.REPLACE));
    }
}
