package com.ashfall.core.check;

import com.ashfall.core.registry.AshfallRegistrate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.ashfall.core.check.ServerCheck.check;

/** What needs no machine: the old ids, every item's and block's model, name and loot table, and the Energizing Orb Mk2. */
final class Basics {

    /** What this mod registers under GregTech's name. */
    private static final Set<Identifier> GT = new HashSet<>();

    static {
        AshfallRegistrate.GT.getAll(Registries.ITEM).forEach(entry -> GT.add(entry.getId()));
        AshfallRegistrate.GT.getAll(Registries.BLOCK).forEach(entry -> GT.add(entry.getId()));
    }

    private Basics() {}

    static void run(ServerLevel level) throws IOException {
        Identifier old = Identifier.fromNamespaceAndPath("af9", "screw_extruder_mold");
        check("old ids", BuiltInRegistries.ITEM.getValue(old) != Items.AIR, BuiltInRegistries.ITEM.getValue(old));

        JsonObject names = new JsonObject();
        for (String space : List.of("gtceu", "ashfall")) {
            var urls = Basics.class.getClassLoader().getResources("assets/" + space + "/lang/en_us.json");
            while (urls.hasMoreElements()) {
                try (var in = new InputStreamReader(urls.nextElement().openStream(), StandardCharsets.UTF_8)) {
                    JsonParser.parseReader(in).getAsJsonObject().asMap().forEach(names::add);
                }
            }
        }
        List<String> noModel = new ArrayList<>(), noState = new ArrayList<>(), noLoot = new ArrayList<>(), noName = new ArrayList<>(),
                ids = new ArrayList<>();
        for (var item : BuiltInRegistries.ITEM) {
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            if (!ours(id)) continue;
            ids.add("item " + id);
            if (!exists("assets/" + id.getNamespace() + "/items/" + id.getPath() + ".json")) noModel.add(id.toString());
            String name = new ItemStack(item).getHoverName().getString();
            if (name.contains("block.") || name.contains("item.") || name.contains("machine.")) noName.add(id + "=" + name);
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            if (!ours(id)) continue;
            ids.add("block " + id);
            if (!exists("assets/" + id.getNamespace() + "/blockstates/" + id.getPath() + ".json")) noState.add(id.toString());
            block.getLootTable().ifPresent(key -> {
                if (level.getServer().reloadableRegistries().getLootTable(key) == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                    noLoot.add(id.toString());
                }
            });
        }
        Files.write(Path.of("ids.txt"), ids);
        list("item models", noModel);
        list("block states", noState);
        list("loot tables", noLoot);
        list("names", noName);
        if (ModList.get().isLoaded("powah")) orb(level);
        for (String belt : new String[] { "asteroid_field", "ceres" }) {
            ServerLevel space = level.getServer().getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    Identifier.fromNamespaceAndPath("ashfall", belt)));
            java.util.Map<String, Integer> ores = new java.util.TreeMap<>();
            int[] rock = { 0 };
            // the field is mostly empty space: wide enough for several clusters of rocks
            int width = 40;
            for (int cx = 0; cx < width; cx++) for (int cz = 0; cz < width; cz++) for (var section : space.getChunk(cx, cz).getSections())
                section.getStates().count((state, n) -> {
                    String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                    if (!state.isAir()) rock[0] += n;
                    if (path.endsWith("_ore")) ores.merge(path, n, Integer::sum);
                });
            check("ores in " + belt, !ores.isEmpty(), rock[0] + " blocks, " + ores);
        }
        StringBuilder asteroids = new StringBuilder();
        boolean every = true;
        for (int tier = 1; tier <= 4; tier++) {
            var veins = com.ashfall.core.elevator.OreCatalog.veinIds(tier);
            every &= veins.size() == com.ashfall.core.recipes.HandRecipes.ASTEROIDS[tier - 1];
            asteroids.append(tier).append(": ").append(veins.size()).append(' ').append(veins).append("; ");
        }
        for (var vein : level.registryAccess().lookupOrThrow(com.gregtechceu.gtceu.api.registry.GTRegistries.Keys.ORE_VEIN))
            if (vein.veinGenerator().getAllMaterials().stream().noneMatch(m -> m.hasProperty(com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey.ORE)))
                ServerCheck.LOGGER.info("INFO vein without ore {} {} {}", vein.layer(), vein.veinGenerator().getAllEntries(), vein.veinGenerator().getAllMaterials());
        check("an expedition for every asteroid", every, asteroids);
    }

    private static void list(String what, List<String> missing) {
        check(what, missing.isEmpty(), missing.size() + " missing " + missing.subList(0, Math.min(400, missing.size())));
    }

    private static boolean ours(Identifier id) {
        return id.getNamespace().equals("ashfall") || GT.contains(id);
    }

    private static boolean exists(String path) {
        return Basics.class.getClassLoader().getResource(path) != null;
    }

    /** Two snowballs in, the charge of two crafts: both products wait in the output slot. */
    private static void orb(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 120, -64);
        level.setBlock(pos, com.ashfall.core.compat.powah.OrbMk2.BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        var orb = (com.ashfall.core.compat.powah.OrbMk2BlockEntity) level.getBlockEntity(pos);
        var items = level.getCapability(Capabilities.Item.BLOCK, pos, null);
        int in;
        try (var tx = Transaction.openRoot()) {
            in = items.insert(1, ItemResource.of(Items.SNOWBALL), 2, tx);
            in += items.insert(0, ItemResource.of(Items.SNOWBALL), 1, tx) + items.insert(7, ItemResource.of(Items.SNOWBALL), 1, tx);
            tx.commit();
        }
        orb.fillEnergy(orb.getBuffer().getCapacity());
        orb.fillEnergy(orb.getBuffer().getCapacity());
        ItemStack out = orb.getInventory().getStackInSlot(0);
        check("energizing orb mk2", in == 2 && out.getCount() == 2 && orb.getInventory().getStackInSlot(1).isEmpty(), in + " in, out " + out);
        level.removeBlock(pos, false);
    }
}
