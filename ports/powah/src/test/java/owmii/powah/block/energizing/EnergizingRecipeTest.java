package owmii.powah.block.energizing;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeInput;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import owmii.powah.lib.logistics.inventory.Inventory;

@ExtendWith(EphemeralTestServerProvider.class)
class EnergizingRecipeTest {

    private static Inventory inventoryOf(int size, ItemStack... slots) {
        Inventory inv = new Inventory(size);
        for (int i = 0; i < slots.length && i < size; i++) {
            inv.setStackInSlot(i, slots[i]);
        }
        return inv;
    }

    @Test
    void decodesStandardVanillaPowahJsonWithoutCountOrNc(MinecraftServer server) {
        String json = """
                {
                  "energy": 120000,
                  "ingredients": [
                    "minecraft:iron_ingot",
                    "minecraft:gold_ingot"
                  ],
                  "result": {
                    "id": "minecraft:diamond",
                    "count": 2
                  }
                }
                """;
        var parsed = EnergizingRecipe.CODEC.codec()
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();

        assertEquals(120000L, parsed.getEnergy());
        assertEquals(2, parsed.getIngredients().size());
        assertArrayEquals(new int[] { 1, 1 }, parsed.getIngredientCounts());
        assertArrayEquals(new boolean[] { false, false }, parsed.getNonConsumed());
        assertFalse(parsed.isCountedOrNonConsumed());
        assertEquals(2, parsed.getResultItem().count());
    }

    @Test
    void decodesWrappedAndLegacyCountedAndNcJsonWithClamping(MinecraftServer server) {
        String json = """
                {
                  "energy": 50000,
                  "ingredients": [
                    { "ingredient": "minecraft:iron_ingot", "count": 4 },
                    { "item": "minecraft:gold_ingot", "count": 999 },
                    { "ingredient": "minecraft:stick", "nc": true },
                    { "item": "minecraft:redstone", "count": 0, "nc": false }
                  ],
                  "result": {
                    "id": "minecraft:diamond"
                  }
                }
                """;
        var parsed = EnergizingRecipe.CODEC.codec()
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();

        assertTrue(parsed.isCountedOrNonConsumed());
        assertArrayEquals(new int[] { 4, 64, 1, 1 }, parsed.getIngredientCounts());
        assertArrayEquals(new boolean[] { false, false, true, false }, parsed.getNonConsumed());
        assertEquals(4, parsed.getIngredientCount(0));
        assertEquals(64, parsed.getIngredientCount(1));
        assertTrue(parsed.isNonConsumed(2));
        assertFalse(parsed.isNonConsumed(0));
        assertTrue(parsed.isMoldItem(new ItemStack(Items.STICK)));
        assertFalse(parsed.isMoldItem(new ItemStack(Items.IRON_INGOT)));

        // Re-encoding preserves counts & nc
        var encoded = EnergizingRecipe.CODEC.codec().encodeStart(JsonOps.INSTANCE, parsed).getOrThrow();
        var roundTripped = EnergizingRecipe.CODEC.codec().parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertArrayEquals(parsed.getIngredientCounts(), roundTripped.getIngredientCounts());
        assertArrayEquals(parsed.getNonConsumed(), roundTripped.getNonConsumed());
    }

    @Test
    void decodesLegacyTagWithCountAndNc(MinecraftServer server) {
        String json = """
                {
                  "energy": 25000,
                  "ingredients": [
                    { "tag": "minecraft:planks", "count": 4 },
                    { "ingredient": "#minecraft:logs", "nc": true }
                  ],
                  "result": {
                    "id": "minecraft:stick",
                    "count": 8
                  }
                }
                """;
        var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var parsed = EnergizingRecipe.CODEC.codec()
                .parse(ops, JsonParser.parseString(json))
                .getOrThrow();

        assertTrue(parsed.isCountedOrNonConsumed());
        assertArrayEquals(new int[] { 4, 1 }, parsed.getIngredientCounts());
        assertArrayEquals(new boolean[] { false, true }, parsed.getNonConsumed());
        assertTrue(parsed.getIngredients().get(0).test(new ItemStack(Items.OAK_PLANKS)));
        assertTrue(parsed.isMoldItem(new ItemStack(Items.OAK_LOG)));
    }

    @Test
    void streamCodecRoundTripsCountsAndNonConsumed(MinecraftServer server) {
        var recipe = EnergizingRecipe.of(
                new ItemStackTemplate(Items.DIAMOND, 2),
                40000L,
                List.of(
                        new EnergizingRecipe.CountedIngredient(Ingredient.of(Items.IRON_INGOT), 4, false),
                        new EnergizingRecipe.CountedIngredient(Ingredient.of(Items.STICK), 1, true)));

        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        EnergizingRecipe.STREAM_CODEC.encode(buf, recipe);
        var decoded = EnergizingRecipe.STREAM_CODEC.decode(buf);

        assertEquals(40000L, decoded.getEnergy());
        assertArrayEquals(new int[] { 4, 1 }, decoded.getIngredientCounts());
        assertArrayEquals(new boolean[] { false, true }, decoded.getNonConsumed());
        assertTrue(decoded.isCountedOrNonConsumed());
    }

    @Test
    void vanillaOrbRejectsCountedAndNcRecipesWhileMk2AcceptsThem(MinecraftServer server) {
        var counted = new EnergizingRecipe(
                new ItemStackTemplate(Items.DIAMOND),
                10000L,
                List.of(Ingredient.of(Items.IRON_INGOT), Ingredient.of(Items.STICK)),
                new int[] { 4, 1 },
                new boolean[] { false, true });

        Inventory inv = inventoryOf(8,
                ItemStack.EMPTY,
                new ItemStack(Items.IRON_INGOT, 8),
                ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK, 1));

        RecipeInput vanillaInput = new EnergizingOrbBlockEntity.OrbInput(inv, false, false);
        RecipeInput mk2Input = new EnergizingOrbBlockEntity.OrbInput(inv, true, true);

        assertFalse(counted.matches(vanillaInput, null), "Vanilla orb must reject counted/nc recipes");
        assertTrue(counted.matches(mk2Input, null), "Mk2 orb must accept counted/nc recipes");
    }

    @Test
    void bipartiteMatchingHandlesOverlappingIngredientsAndDifferentCounts(MinecraftServer server) {
        // Ingredient 0 accepts iron or gold (count 1), Ingredient 1 requires iron (count 4).
        // Slot 1 has iron x4, Slot 2 has iron x1: greedy matching would fail, bipartite must succeed!
        var recipe = new EnergizingRecipe(
                new ItemStackTemplate(Items.DIAMOND),
                10000L,
                List.of(Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT), Ingredient.of(Items.IRON_INGOT)),
                new int[] { 1, 4 },
                new boolean[] { false, false });

        Inventory inv = inventoryOf(8,
                ItemStack.EMPTY,
                new ItemStack(Items.IRON_INGOT, 4),
                new ItemStack(Items.IRON_INGOT, 1));
        RecipeInput mk2Input = new EnergizingOrbBlockEntity.OrbInput(inv, true, true);

        assertTrue(recipe.matches(mk2Input, null));
        ItemStack[] remaining = recipe.computeRemainingSlots(mk2Input);
        assertTrue(remaining[1].isEmpty(), "4-count iron slot should be fully consumed");
        assertTrue(remaining[2].isEmpty(), "1-count iron slot should be fully consumed");
    }

    @Test
    void consumptionPreservesMoldAndOutputStackingChecksRoom(MinecraftServer server) {
        var recipe = new EnergizingRecipe(
                new ItemStackTemplate(Items.DIAMOND, 2),
                10000L,
                List.of(Ingredient.of(Items.IRON_INGOT), Ingredient.of(Items.STICK)),
                new int[] { 4, 1 },
                new boolean[] { false, true });

        // Output slot already has 62 diamonds (room for +2 = 64)
        Inventory inv = inventoryOf(8,
                new ItemStack(Items.DIAMOND, 62),
                new ItemStack(Items.IRON_INGOT, 10),
                ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK, 1));

        RecipeInput mk2Input = new EnergizingOrbBlockEntity.OrbInput(inv, true, true);
        RecipeInput noStackInput = new EnergizingOrbBlockEntity.OrbInput(inv, true, false);
        assertTrue(recipe.matches(mk2Input, null));
        assertFalse(recipe.matches(noStackInput, null));

        ItemStack[] remaining = recipe.computeRemainingSlots(mk2Input);
        assertEquals(6, remaining[1].getCount(), "10 - 4 = 6 iron ingots should remain");
        assertEquals(1, remaining[7].getCount(), "Non-consumed mold must remain intact");
        assertEquals(Items.STICK, remaining[7].getItem());

        ItemStack stacked = EnergizingRecipe.addOutput(inv.getStackInSlot(0), recipe.assemble(mk2Input));
        assertEquals(64, stacked.getCount());

        // Now slot 0 has 64 diamonds -> no room for another craft of 2!
        inv.setStackInSlot(0, stacked);
        assertFalse(recipe.matches(mk2Input, null), "Full output stack must block further crafts");
    }
}
