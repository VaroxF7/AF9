package com.ashfall.lod.render;

import com.ashfall.lod.world.LodPalette;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The biome colours blocks can ask for (grass, foliage, water, and whatever mods add) and their value in every biome.
 */
final class BiomeTints {

    /** Entries per biome in the colour table. Slot 0 means no tint. */
    static final int SLOTS = 16;

    private final List<ColorResolver> resolvers = new CopyOnWriteArrayList<>();

    /** @return the slot of a colour, 0 for none or when all slots are taken */
    synchronized int slot(@Nullable ColorResolver resolver) {
        if (resolver == null) {
            return 0;
        }
        int known = resolvers.indexOf(resolver);
        if (known >= 0) {
            return known + 1;
        }
        if (resolvers.size() == SLOTS - 1) {
            return 0;
        }
        resolvers.add(resolver);
        return resolvers.size();
    }

    /** @return {@code biomes * SLOTS} colours as ABGR, the byte order of an RGBA8 buffer */
    int[] table(LodPalette palette, ClientLevel level) {
        int biomes = Math.max(1, palette.biomeCount());
        int[] out = new int[biomes * SLOTS];
        java.util.Arrays.fill(out, -1);
        Registry<Biome> registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
        for (int biome = 0; biome < palette.biomeCount(); biome++) {
            Identifier id = Identifier.tryParse(palette.biomeName(biome));
            Biome value = id != null ? registry.getValue(id) : null;
            if (value == null) {
                continue;
            }
            for (int i = 0; i < resolvers.size(); i++) {
                int rgb = resolvers.get(i).getColor(value, 0, 0);
                out[biome * SLOTS + i + 1] = 0xFF000000 | (rgb & 255) << 16 | rgb & 0xFF00 | rgb >> 16 & 255;
            }
        }
        return out;
    }
}
