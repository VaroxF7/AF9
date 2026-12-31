package com.ashfall.terrain.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.locating.IModFile;

import com.ashfall.terrain.api.TerraApi;

/**
 * Built-in data packs that change one file of another mod so that it fits Terra's worlds. They are not plain files under {@code data/}: each names
 * something only the other mod has, and a world fails to load when that is missing. So a pack is added only when the mod is installed and still ships the file
 * the pack replaces or needs.
 *
 * <ul>
 * <li>Croptopia: wild crop patches generated far too often and there is no config for their rate, so {@code croptopia:random_crop_placed} gets a rarity
 * filter of 12 to 20, about 60% as many patches. Its biome modifier and biome rules still apply.</li>
 * <li>YUNG's Better Ocean Monuments: its monument hangs from a height of 54 to 64, right for the game's flat sea floor at about 40 and far off the ground of
 * these deeper oceans. Here it stands on the sea floor, a little sunk in, and the floor is levelled under it.</li>
 * </ul>
 */
public final class CompatPacks {

    private CompatPacks() {}

    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        add(event, "croptopia", "Terra: Croptopia rates", "configured_feature", "random_crop.json");
        add(event, "betteroceanmonuments", "Terra: monuments on the deep sea floor", "structure", "ocean_monument.json");
    }

    /** @param needed the file under the mod's {@code data/<mod>/worldgen/} that must be there */
    private static void add(AddPackFindersEvent event, String mod, String title, String... needed) {
        if (!ModList.get().isLoaded(mod)) return;
        IModFile file = ModList.get().getModFileById(mod).getFile();
        if (!file.getContents().containsFile("data/" + mod + "/worldgen/" + needed[0] + "/" + needed[1])) return;
        // required and on top: enabled in new and existing worlds, and above the mod's own file
        event.addPackFinders(Identifier.fromNamespaceAndPath(TerraApi.MOD_ID, "compat_packs/" + mod), PackType.SERVER_DATA, Component.literal(title), PackSource.BUILT_IN, true,
                Pack.Position.TOP);
    }
}
