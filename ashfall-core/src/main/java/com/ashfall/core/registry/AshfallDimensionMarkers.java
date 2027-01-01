package com.ashfall.core.registry;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.data.DimensionMarker;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The dimension markers: the cube "planets" GregTech shows in the dimension slot of a recipe page and of an ore vein's
 * page (JEI / EMI). GregTech has three of its own (Overworld, Nether, End) and shows a barrier for every other
 * dimension; these are Ashfall's, for its own dimensions and for the four of other mods its recipes and veins name (the
 * Mining Dimension, the Moon, Mars, Venus). They are icons and nothing else: items no recipe makes and no tab lists, as
 * GregTech's own are.
 * <p>
 * To add one: a line in the static block, its name ({@code item.ashfall.<id>}) in the lang files, and its faces and model
 * from {@code tools/textures/dimension_markers.py}.
 */
public final class AshfallDimensionMarkers {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AshfallCore.MOD_ID);

    /** A marker: its dimension, the tier GregTech sorts and labels it by, its item. */
    private record Marker(Identifier dimension, int tier, DeferredItem<Item> item) {}

    private static final List<Marker> MARKERS = new ArrayList<>();

    static {
        // the tier is the rocket's that gets there (data/ashfall/planets, Ad Astra's own for the Moon)
        marker("ashfall_space:moon", "moon_marker", 1);
        marker("ashfall:asteroid_field", "asteroid_field_marker", 2);
        marker("ashfall:ceres", "ceres_marker", 2);
        marker("ashfall:zephyr", "zephyr_marker", 3);
        marker("ashfall:kronos", "kronos_marker", 4);
        marker("ashfall:helios", "helios_marker", 4);
    }

    private AshfallDimensionMarkers() {}

    private static void marker(String dimension, String id, int tier) {
        MARKERS.add(new Marker(Identifier.tryParse(dimension), tier,
                ITEMS.registerSimpleItem(id)));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(AshfallDimensionMarkers::bind);
    }

    /** Whether an item is one of the markers (the creative tab leaves them out). */
    public static boolean isMarker(Item item) {
        for (Marker marker : MARKERS) {
            if (marker.item().isBound() && marker.item().get() == item) return true;
        }
        return false;
    }

    /** Binds the markers to their dimensions: GregTech looks a marker up by the dimension's id. */
    private static void bind(RegisterEvent event) {
        event.register(GTRegistries.Keys.DIMENSION_MARKER, helper -> {
            for (Marker marker : MARKERS) {
                helper.register(marker.dimension(), new DimensionMarker(marker.tier(), marker.item(), null));
            }
        });
    }
}
