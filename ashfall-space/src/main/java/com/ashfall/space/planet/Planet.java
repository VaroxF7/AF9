package com.ashfall.space.planet;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.Registry;
import net.minecraft.world.level.Level;

import com.ashfall.space.AshfallSpace;

/**
 * A place a rocket can fly to. Planets are data: {@code data/<pack>/ashfall_space/planet/<name>.json}, so packs can add their own.
 *
 * @param dimension  the dimension of its surface
 * @param parent     the body it circles on the planet map; empty for planets, which circle the sun
 * @param tier       the lowest rocket tier that reaches it
 * @param gravity    gravity compared with the Overworld (1 = the same)
 * @param oxygen     whether the air can be breathed
 * @param travelFuel rocket fuel in millibuckets for the way there, on top of the lift-off
 * @param orbit      where the planet map draws it
 */
public record Planet(ResourceKey<Level> dimension, Optional<Identifier> parent, int tier, float gravity, boolean oxygen, int travelFuel, Orbit orbit) {

    /** @param radius distance from the body it circles, in map units; @param period seconds for one round on the map; @param size drawn size */
    public record Orbit(float radius, float period, int size) {
        static final Codec<Orbit> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 1000).fieldOf("radius").forGetter(Orbit::radius),
                Codec.floatRange(1, 100000).fieldOf("period").forGetter(Orbit::period),
                Codec.intRange(4, 128).fieldOf("size").forGetter(Orbit::size)).apply(i, Orbit::new));
    }

    public static final ResourceKey<Registry<Planet>> REGISTRY = ResourceKey.createRegistryKey(AshfallSpace.id("planet"));

    public static final Codec<Planet> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Planet::dimension),
            Identifier.CODEC.optionalFieldOf("parent").forGetter(Planet::parent),
            Codec.intRange(0, 100).fieldOf("tier").forGetter(Planet::tier),
            Codec.floatRange(0.01F, 10F).fieldOf("gravity").forGetter(Planet::gravity),
            Codec.BOOL.fieldOf("oxygen").forGetter(Planet::oxygen),
            Codec.intRange(0, 1_000_000).fieldOf("travel_fuel").forGetter(Planet::travelFuel),
            Orbit.CODEC.fieldOf("orbit").forGetter(Planet::orbit)).apply(i, Planet::new));

    /** The planet whose surface this level is, or null (Nether, End, dimensions of other mods). */
    public static @Nullable Planet of(Level level) {
        var registry = level.registryAccess().lookup(REGISTRY);
        if (registry.isEmpty()) {
            return null;
        }
        return registry.get().listElements().map(Holder::value).filter(p -> p.dimension().equals(level.dimension())).findFirst().orElse(null);
    }

    public static @Nullable Planet byId(Level level, Identifier id) {
        return level.registryAccess().lookup(REGISTRY).flatMap(r -> r.get(ResourceKey.create(REGISTRY, id))).map(Holder::value).orElse(null);
    }

    public static Component name(Identifier id) {
        return Component.translatable("planet." + id.getNamespace() + "." + id.getPath());
    }

    public static Identifier texture(Identifier id) {
        return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/planet/" + id.getPath() + ".png");
    }
}
