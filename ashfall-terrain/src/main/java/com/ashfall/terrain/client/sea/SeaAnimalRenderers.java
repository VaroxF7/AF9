package com.ashfall.terrain.client.sea;

import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.entity.TerraSeaAnimals;

/** The size at which every animal of the sea is drawn. */
public final class SeaAnimalRenderers {

    private SeaAnimalRenderers() {}

    @FunctionalInterface
    private interface Each {
        <T extends Mob> void of(RegistryObject<EntityType<T>> type, float size, float middle, boolean seeThrough);
    }

    /**
     * @param size   blocks for every 16 pixels of the model
     * @param middle pixels from the ground to the middle of the model, for the animals that stand on it; -1 for the swimmers, which are drawn round the middle of their hit box
     */
    private static void all(Each each) {
        each.of(TerraSeaAnimals.FUSILIER, 0.62F, -1, false);
        each.of(TerraSeaAnimals.SARDINE, 0.55F, -1, false);
        each.of(TerraSeaAnimals.POLAR_COD, 0.62F, -1, false);
        each.of(TerraSeaAnimals.MANTA_RAY, 1.6F, -1, false);
        each.of(TerraSeaAnimals.STINGRAY, 0.95F, -1, false);
        each.of(TerraSeaAnimals.REEF_SHARK, 0.85F, -1, false);
        each.of(TerraSeaAnimals.BLUE_SHARK, 1.1F, -1, false);
        each.of(TerraSeaAnimals.GREENLAND_SHARK, 1.6F, -1, false);
        each.of(TerraSeaAnimals.MOON_JELLYFISH, 0.7F, -1, true);
        each.of(TerraSeaAnimals.LIONS_MANE_JELLYFISH, 1.7F, -1, true);
        each.of(TerraSeaAnimals.OCEAN_SUNFISH, 1.45F, -1, false);
        each.of(TerraSeaAnimals.HUMPBACK_WHALE, 1.9F, -1, false);
        each.of(TerraSeaAnimals.BELUGA, 1.4F, -1, false);
        each.of(TerraSeaAnimals.NARWHAL, 1.4F, -1, false);
        each.of(TerraSeaAnimals.SPIDER_CRAB, 1.0F, 5.4F, false);
        each.of(TerraSeaAnimals.WALRUS, 1.25F, 7.0F, false);
    }

    public static void onRegister(RegisterEvent event) {
        if (!event.getRegistryKey().equals(ClientRegistries.ENTITY_RENDERER)) return;
        all(new Each() {
            @Override
            public <T extends Mob> void of(RegistryObject<EntityType<T>> type, float size, float middle, boolean seeThrough) {
                String name = type.getId().getPath();
                EntityRendererProvider<T> renderer = context -> new SeaAnimalRenderer<>(context, name, size, seeThrough);
                event.register(ClientRegistries.ENTITY_RENDERER, type.getId(), () -> renderer);
            }
        });
    }

    public static void onLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        all(new Each() {
            @Override
            public <T extends Mob> void of(RegistryObject<EntityType<T>> type, float size, float middle, boolean seeThrough) {
                String name = type.getId().getPath();
                event.registerLayerDefinition(SeaAnimalRenderer.layer(name), () -> SeaAnimalModel.read(name, middle >= 0.0F ? middle : type.get().getHeight() * 8.0F / size));
            }
        });
    }
}
