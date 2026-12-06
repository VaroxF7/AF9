package novigen.compat;

import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.locating.IModFile;

import novigen.api.NovigenApi;

/**
 * Wild Croptopia crop patches generated far too often. Croptopia has no config for their rate, so a built-in data pack
 * replaces its {@code croptopia:random_crop_placed} feature with a rarer one (rarity_filter 12 to 20: about 60% as many
 * patches). The id is unchanged, so Croptopia's biome modifier and biome rules still apply.
 *
 * <p>The replacement is not a plain file under {@code data/}: it names Croptopia's configured feature, and a world fails
 * to load when that is missing. So the pack is added only when the installed Croptopia ships that feature as data.
 */
public final class CroptopiaCompat {

    private static final String CROPTOPIA = "croptopia";

    private CroptopiaCompat() {}

    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA || !ModList.get().isLoaded(CROPTOPIA)) {
            return;
        }
        IModFile croptopia = ModList.get().getModFileById(CROPTOPIA).getFile();
        if (!Files.exists(croptopia.findResource("data", CROPTOPIA, "worldgen", "configured_feature", "random_crop.json"))) {
            return;
        }
        Path root = ModList.get().getModFileById(NovigenApi.MOD_ID).getFile().findResource("compat_packs", CROPTOPIA);
        // required and on top: enabled in new and existing worlds, and above Croptopia's own file
        Pack pack = Pack.readMetaAndCreate(NovigenApi.MOD_ID + ":" + CROPTOPIA, Component.literal("Novigen: Croptopia rates"),
                true, id -> new PathPackResources(id, root, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }
}
