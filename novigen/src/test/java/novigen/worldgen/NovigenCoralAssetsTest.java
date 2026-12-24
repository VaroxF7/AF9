package novigen.worldgen;

import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import novigen.NovigenCorals;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every coral block, stem, sprout, anemone and fern has its blockstate, model, loot table, lang entry and texture. */
class NovigenCoralAssetsTest {
    private static final Path RES = Path.of("src/main/resources");

    /** NovigenCorals touches the registries: without this, every later test in the same process fails when this class happens to run first. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void everyBlockHasItsAssets() throws Exception {
        java.util.List<String> ids = new java.util.ArrayList<>(java.util.List.of("sea_anemone_magenta", "sea_anemone_teal", "reef_fern"));
        for (String n : NovigenCorals.NAMES) {
            ids.add(n + "_coral_block");
            ids.add(n + "_coral_stem");
            ids.add(n + "_coral_sprout");
            if (!n.equals("plate")) ids.add(n + "_coral");
        }
        ids.add("table_coral");
        String lang = Files.readString(RES.resolve("assets/novigen/lang/en_us.json"));
        for (String id : ids) {
            assertTrue(Files.exists(RES.resolve("assets/novigen/blockstates/" + id + ".json")), "blockstate " + id);
            assertTrue(Files.exists(RES.resolve("assets/novigen/models/item/" + id + ".json")), "item model " + id);
            assertTrue(Files.exists(RES.resolve("data/novigen/loot_tables/blocks/" + id + ".json")), "loot " + id);
            assertTrue(Files.exists(RES.resolve("assets/novigen/textures/block/sea/" + id + ".png")), "texture " + id);
            assertTrue(lang.contains("\"block.novigen." + id + "\""), "lang " + id);
        }
        for (String n : NovigenCorals.NAMES) {
            for (int age = 0; age < 4; age++) {
                assertTrue(Files.exists(RES.resolve("assets/novigen/models/block/" + n + "_coral_sprout_age" + age + ".json")), "sprout model " + n + age);
            }
            assertTrue(Files.exists(RES.resolve("assets/novigen/models/block/" + n + "_coral_block.json")));
            assertTrue(Files.exists(RES.resolve("assets/novigen/models/block/" + n + "_coral_stem.json")));
            // the same coral as a tree of Dynamic Trees
            for (String file : new String[]{"trees/novigen/families/" + n + "_coral", "trees/novigen/species/" + n + "_coral", "data/novigen/loot_tables/trees/branches/" + n + "_coral",
                    "assets/novigen/blockstates/" + n + "_coral_branch", "assets/novigen/models/block/" + n + "_coral_branch", "assets/novigen/models/item/" + n + "_coral_branch"}) {
                assertTrue(Files.exists(RES.resolve(file + ".json")), file);
            }
            assertTrue(lang.contains("\"block.novigen." + n + "_coral_branch\""), "lang " + n);
        }
    }
}
