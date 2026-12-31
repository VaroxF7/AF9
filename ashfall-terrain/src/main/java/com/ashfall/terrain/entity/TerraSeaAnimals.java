package com.ashfall.terrain.entity;

import com.ashfall.terrain.registry.Props;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.bus.api.IEventBus;
import com.ashfall.terrain.registry.Register;
import net.minecraft.core.registries.Registries;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.entity.SeaAnimal.Traits;
import com.ashfall.terrain.entity.SeaAnimal.Way;

/**
 * The animals of the six oceans, each after a real one. They count against two limits of their own, so squids, dolphins and the animals of other mods do not
 * keep them out and they do not keep those out: the game allows only five water animals and twenty fish round a player, too few for a sea that is a hundred blocks
 * deep. Which animal lives in which ocean is in {@code data/ashfall_terrain/forge/biome_modifier/sea_life_*.json}; models and textures are written by
 * {@code tools/gen_sea_animals.py}.
 */
public final class TerraSeaAnimals {

    private TerraSeaAnimals() {}

    public static final MobCategory SEA_LIFE = category("ASHFALL_TERRAIN_SEA_LIFE", MobCategory.WATER_CREATURE);
    public static final MobCategory SHOALS = category("ASHFALL_TERRAIN_SHOALS", MobCategory.WATER_AMBIENT);

    /** Their limits (16 and 34 round a player) and distances are in {@code META-INF/enumextensions.json}, which the loader reads; unit tests run without it. */
    private static MobCategory category(String name, MobCategory without) {
        for (MobCategory c : MobCategory.values()) if (c.name().equals(name)) return c;
        com.mojang.logging.LogUtils.getLogger().warn("Terra: the mob category {} was not added by the loader, {} takes its place", name, without);
        return without;
    }

    public static final Register<EntityType<?>> TYPES = Register.create(Registries.ENTITY_TYPE, TerraApi.MOD_ID);
    private static final Register<Item> EGGS = Register.create(Registries.ITEM, TerraApi.MOD_ID);

    private record Entry(RegistryObject<EntityType<SeaAnimal>> type, Traits traits) {}

    private static final List<Entry> ANIMALS = new ArrayList<>();
    public static final List<RegistryObject<EntityType<ShoalFish>>> FISH = new ArrayList<>();
    public static final List<RegistryObject<Item>> EGG_ITEMS = new ArrayList<>();

    // ---- shoals
    public static final RegistryObject<EntityType<ShoalFish>> FUSILIER = fish("fusilier", 0.45F, 0.30F);
    public static final RegistryObject<EntityType<ShoalFish>> SARDINE = fish("sardine", 0.40F, 0.25F);
    public static final RegistryObject<EntityType<ShoalFish>> POLAR_COD = fish("polar_cod", 0.50F, 0.30F);

    // ---- warm seas
    public static final RegistryObject<EntityType<SeaAnimal>> MANTA_RAY = animal("manta_ray", 2.4F, 0.6F,
            new Traits(Way.GLIDE, 24, 0.13F, 3.0F, 2, 40, false, 0, false, 0, 0, 3.4F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> STINGRAY = animal("stingray", 1.1F, 0.3F,
            new Traits(Way.GLIDE, 10, 0.09F, 5.0F, 1, 60, true, 0, false, 0, 3, 1.4F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> REEF_SHARK = animal("reef_shark", 1.0F, 0.7F,
            new Traits(Way.SWIM, 20, 0.14F, 4.0F, 3, 45, false, 0, false, 4, 0, 2.3F, null, 1.0F));

    // ---- temperate seas
    public static final RegistryObject<EntityType<SeaAnimal>> MOON_JELLYFISH = animal("moon_jellyfish", 0.6F, 0.6F,
            new Traits(Way.DRIFT, 5, 0.03F, 3.0F, 2, 32, false, 0, false, 0, 0, 0.7F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> OCEAN_SUNFISH = animal("ocean_sunfish", 1.3F, 1.9F,
            new Traits(Way.SWIM, 26, 0.06F, 2.0F, 1, 40, false, 0, false, 0, 0, 2.2F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> BLUE_SHARK = animal("blue_shark", 1.2F, 0.8F,
            new Traits(Way.SWIM, 26, 0.15F, 3.5F, 3, 70, false, 0, false, 5, 0, 3.0F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> HUMPBACK_WHALE = animal("humpback_whale", 4.2F, 3.0F,
            new Traits(Way.SWIM, 120, 0.13F, 1.1F, 3, 58, false, 1500, true, 0, 0, 13.0F, SoundEvents.DOLPHIN_AMBIENT_WATER, 0.5F));

    // ---- cold seas
    public static final RegistryObject<EntityType<SeaAnimal>> LIONS_MANE_JELLYFISH = animal("lions_mane_jellyfish", 1.3F, 1.2F,
            new Traits(Way.DRIFT, 12, 0.03F, 2.0F, 3, 36, false, 0, false, 0, 2, 2.0F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> SPIDER_CRAB = animal("spider_crab", 0.9F, 0.7F,
            new Traits(Way.CRAWL, 12, 0.035F, 6.0F, 0, 200, true, 0, false, 0, 0, 1.0F, null, 1.0F));
    public static final RegistryObject<EntityType<SeaAnimal>> GREENLAND_SHARK = animal("greenland_shark", 1.5F, 1.1F,
            new Traits(Way.SWIM, 45, 0.055F, 1.6F, 14, 110, false, 0, false, 6, 0, 4.3F, null, 1.0F));

    // ---- the Arctic
    public static final RegistryObject<EntityType<SeaAnimal>> BELUGA = animal("beluga", 1.5F, 1.2F,
            new Traits(Way.SWIM, 40, 0.13F, 3.0F, 2, 45, false, 1100, false, 0, 0, 3.6F, SoundEvents.DOLPHIN_AMBIENT_WATER, 1.25F));
    public static final RegistryObject<EntityType<SeaAnimal>> NARWHAL = animal("narwhal", 1.5F, 1.2F,
            new Traits(Way.SWIM, 40, 0.13F, 3.0F, 2, 60, false, 1300, false, 0, 0, 3.6F, SoundEvents.DOLPHIN_AMBIENT_WATER, 0.8F));

    public static final RegistryObject<EntityType<Walrus>> WALRUS = TYPES.register("walrus",
            () -> EntityType.Builder.of(Walrus::new, MobCategory.CREATURE).sized(1.7F, 1.5F).clientTrackingRange(10).eyeHeight(1.125F).build(key("walrus")));

    static {
        EGG_ITEMS.add(EGGS.register("walrus_spawn_egg", () -> egg(WALRUS.get())));
    }

    static ResourceKey<EntityType<?>> key(String name) {
        return ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(TerraApi.MOD_ID, name));
    }

    /** The animals are registered before the items, so an egg can name its own. */
    static Item egg(EntityType<?> type) {
        return new SpawnEggItem(Props.item().spawns(type).dispensed(DispenseBehaviorIds.SPAWN_EGG));
    }

    private static RegistryObject<EntityType<ShoalFish>> fish(String name, float width, float height) {
        RegistryObject<EntityType<ShoalFish>> type = TYPES.register(name, () -> EntityType.Builder.<ShoalFish>of(ShoalFish::new, SHOALS).sized(width, height).clientTrackingRange(5).build(key(name)));
        FISH.add(type);
        EGG_ITEMS.add(EGGS.register(name + "_spawn_egg", () -> egg(type.get())));
        return type;
    }

    private static RegistryObject<EntityType<SeaAnimal>> animal(String name, float width, float height, Traits traits) {
        RegistryObject<EntityType<SeaAnimal>> type = TYPES.register(name, () -> EntityType.Builder.<SeaAnimal>of((t, level) -> new SeaAnimal(t, level, traits), SEA_LIFE)
                .sized(width, height).clientTrackingRange(traits.length() > 6.0F ? 14 : 8).build(key(name)));
        ANIMALS.add(new Entry(type, traits));
        EGG_ITEMS.add(EGGS.register(name + "_spawn_egg", () -> egg(type.get())));
        return type;
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        EGGS.register(modBus);
        modBus.addListener(TerraSeaAnimals::onAttributes);
        modBus.addListener(TerraSeaAnimals::onPlacements);
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        for (Entry e : ANIMALS) event.put(e.type.get(), SeaAnimal.attributes(e.traits).build());
        for (RegistryObject<EntityType<ShoalFish>> f : FISH) event.put(f.get(), AbstractFish.createAttributes().build());
        event.put(WALRUS.get(), Walrus.attributes().build());
    }

    private static void onPlacements(RegisterSpawnPlacementsEvent event) {
        for (Entry e : ANIMALS) {
            Traits t = e.traits;
            place(event, e.type.get(), t.shallow(), t.deep(), t.floor(), Math.max(2, (int) (t.length() * 1.3F)));
        }
        for (RegistryObject<EntityType<ShoalFish>> f : FISH) place(event, f.get(), 1, 55, false, 2);
        event.register(WALRUS.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Walrus::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static <T extends Mob> void place(RegisterSpawnPlacementsEvent event, EntityType<T> type, int shallow, int deep, boolean floor, int room) {
        event.register(type, SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (t, level, reason, pos, random) -> reason == EntitySpawnReason.SPAWNER || inOpenSea(level, pos, shallow, deep, floor, room), RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    /** In the sea itself, not in flooded caves or in ponds, with {@code room} blocks of water below or above; under sea ice as well. */
    static boolean inOpenSea(LevelAccessor level, BlockPos pos, int shallow, int deep, boolean floor, int room) {
        int sea = level.getSeaLevel(), depth = sea - pos.getY();
        if (depth < shallow || depth > deep) return false;
        BlockPos.MutableBlockPos at = pos.mutable();
        while (level.getFluidState(at).is(FluidTags.WATER)) at.move(0, 1, 0);
        int top = at.getY();
        if (top < sea && !level.getBlockState(at).is(BlockTags.ICE)) return false; // rock overhead
        at.set(pos);
        int below = 0, look = floor ? 6 : room;
        while (below < look && level.getFluidState(at.move(0, -1, 0)).is(FluidTags.WATER)) below++;
        return floor ? below < 6 : below + top - pos.getY() >= room;
    }
}
