package novigen.client.sea;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.registries.RegistryObject;
import novigen.entity.NovigenSeaAnimals;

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
        each.of(NovigenSeaAnimals.FUSILIER, 0.62F, -1, false);
        each.of(NovigenSeaAnimals.SARDINE, 0.55F, -1, false);
        each.of(NovigenSeaAnimals.POLAR_COD, 0.62F, -1, false);
        each.of(NovigenSeaAnimals.MANTA_RAY, 1.6F, -1, false);
        each.of(NovigenSeaAnimals.STINGRAY, 0.95F, -1, false);
        each.of(NovigenSeaAnimals.REEF_SHARK, 0.85F, -1, false);
        each.of(NovigenSeaAnimals.BLUE_SHARK, 1.1F, -1, false);
        each.of(NovigenSeaAnimals.GREENLAND_SHARK, 1.6F, -1, false);
        each.of(NovigenSeaAnimals.MOON_JELLYFISH, 0.7F, -1, true);
        each.of(NovigenSeaAnimals.LIONS_MANE_JELLYFISH, 1.7F, -1, true);
        each.of(NovigenSeaAnimals.OCEAN_SUNFISH, 1.45F, -1, false);
        each.of(NovigenSeaAnimals.HUMPBACK_WHALE, 1.9F, -1, false);
        each.of(NovigenSeaAnimals.BELUGA, 1.4F, -1, false);
        each.of(NovigenSeaAnimals.NARWHAL, 1.4F, -1, false);
        each.of(NovigenSeaAnimals.SPIDER_CRAB, 1.0F, 5.4F, false);
        each.of(NovigenSeaAnimals.WALRUS, 1.25F, 7.0F, false);
    }

    public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        all(new Each() {
            @Override
            public <T extends Mob> void of(RegistryObject<EntityType<T>> type, float size, float middle, boolean seeThrough) {
                String name = type.getId().getPath();
                event.registerEntityRenderer(type.get(), context -> new SeaAnimalRenderer<>(context, name, size, seeThrough));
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
