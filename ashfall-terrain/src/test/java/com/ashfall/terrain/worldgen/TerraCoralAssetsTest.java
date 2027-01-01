package com.ashfall.terrain.worldgen;

import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.ashfall.terrain.TerraCorals;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every coral block, stem, sprout, anemone and fern has its blockstate, model, loot table, lang entry and texture. */
class TerraCoralAssetsTest {
    private static final Path RES = TestBootstrap.RESOURCES;

    /** TerraCorals touches the registries: without this, every later test in the same process fails when this class happens to run first. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void everyBlockHasItsAssets() throws Exception {
        java.util.List<String> ids = new java.util.ArrayList<>(java.util.List.of("sea_anemone_magenta", "sea_anemone_teal", "reef_fern"));
        for (String n : TerraCorals.NAMES) {
            ids.add(n + "_coral_block");
            ids.add(n + "_coral_stem");
            ids.add(n + "_coral_sprout");
            if (!n.equals("plate")) ids.add(n + "_coral");
        }
        ids.add("table_coral");
        String lang = Files.readString(RES.resolve("assets/ashfall_terrain/lang/en_us.json"));
        for (String id : ids) {
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/blockstates/" + id + ".json")), "blockstate " + id);
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/items/" + id + ".json")), "item " + id);
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/models/item/" + id + ".json")), "item model " + id);
            assertTrue(Files.exists(RES.resolve("data/ashfall_terrain/loot_table/blocks/" + id + ".json")), "loot " + id);
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/textures/block/sea/" + id + ".png")), "texture " + id);
            assertTrue(lang.contains("\"block.ashfall_terrain." + id + "\""), "lang " + id);
        }
        for (String n : TerraCorals.NAMES) {
            for (int age = 0; age < 4; age++) {
                assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/models/block/" + n + "_coral_sprout_age" + age + ".json")), "sprout model " + n + age);
            }
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/models/block/" + n + "_coral_block.json")));
            assertTrue(Files.exists(RES.resolve("assets/ashfall_terrain/models/block/" + n + "_coral_stem.json")));
            // the same coral as a tree of Dynamic Trees
            for (String file : new String[]{"trees/ashfall_terrain/families/" + n + "_coral", "trees/ashfall_terrain/species/" + n + "_coral", "data/ashfall_terrain/loot_table/trees/branches/" + n + "_coral_branch",
                    "assets/ashfall_terrain/blockstates/" + n + "_coral_branch", "assets/ashfall_terrain/items/" + n + "_coral_branch", "assets/ashfall_terrain/models/item/" + n + "_coral_branch"}) {
                assertTrue(Files.exists(RES.resolve(file + ".json")), file);
            }
            assertTrue(lang.contains("\"block.ashfall_terrain." + n + "_coral_branch\""), "lang " + n);
        }
    }
}
