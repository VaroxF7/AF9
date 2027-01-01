package com.ashfall.core.recipes;

import com.ashfall.core.common.OxygenatedCondition;
import com.ashfall.core.startup.AshfallRecipeTypes;

import com.gregtechceu.gtceu.api.machine.multiblock.CleanroomType;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.item.GTDataComponents;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;

import java.util.ArrayList;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The builder the generated recipe classes use ({@code recipes/gen}). It takes the same strings KubeJS did
 * ({@code "4x gtceu:iron_dust"}, {@code "#c:ingots/iron"}, a fluid as id + amount) and applies them, in the order
 * the script gave them, to GregTech's {@link GTRecipeBuilder}. One place to fix when GregTech's builder changes.
 */
public final class Dsl {

    private static final Pattern COUNTED = Pattern.compile("^(\\d+)x\\s+(.+)$");

    private static final org.apache.logging.log4j.Logger LOGGER = org.apache.logging.log4j.LogManager.getLogger("Ashfall/Recipes");
    /** The first unknown item or fluid of the recipe being built; the recipe is skipped (and logged) instead of aborting every recipe. */
    private static String error;

    private static final String MISSING = "unknown item ";
    private static final String MISSING_FLUID = "unknown fluid ";
    private static final String MISSING_TYPE = "unknown recipe type ";
    /** Recipes left out because an item is missing (a removed mod's), by that item. */
    private static final java.util.Map<String, java.util.List<String>> SKIPPED = new java.util.TreeMap<>();

    private Dsl() {}

    /** One summary of the recipes left out for missing items, fluids or recipe types (instead of an error each); the recipe ids at debug level. */
    public static void logSkipped() {
        if (SKIPPED.isEmpty()) return;
        int recipes = SKIPPED.values().stream().mapToInt(java.util.List::size).sum();
        LOGGER.info("{} recipes left out, their items, fluids or recipe types are not in this pack (the base pack's or a removed mod's): {}", recipes,
                SKIPPED.entrySet().stream().map(e -> e.getKey() + " (" + e.getValue().size() + ")").collect(java.util.stream.Collectors.joining(", ")));
        SKIPPED.forEach((item, ids) -> LOGGER.debug("missing {}: {}", item, ids));
        SKIPPED.clear();
    }

    /** A recipe of the GT recipe type {@code type}, id {@code ashfall:<name>} (or the given namespace). */
    public static B gt(RecipeOutput out, String type, String id) {
        Identifier rl = Identifier.parse(id.contains(":") ? id : "ashfall:" + id);
        GTRecipeType t = AshfallRecipeTypes.get(type);
        if (t == null) {
            // a type of the base pack's machines (docs: tools/lint/data/pack.txt) that this pack does not have: the recipe is left out,
            // reported once in the summary, and the builder calls that follow go to a throw-away builder
            if (error == null) error = MISSING_TYPE + type;
            return new B(out, GTRecipeTypes.DUMMY_RECIPES.recipeBuilder(rl), rl.toString());
        }
        // GregTech files the recipe under <type>/<path>; that is the id a removal filter would see
        Removals.protect(rl.withPrefix(type + "/"));
        return new B(out, t.recipeBuilder(rl), rl.toString());
    }

    /** A recipe given as JSON (crafting table, smelting, other mods' types), fed into the same recipe pack. */
    public static void json(RecipeOutput out, String id, String json) {
        Identifier rl = Identifier.parse(id);
        com.google.gson.JsonObject body = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        Identifier type = Identifier.parse(body.get("type").getAsString());
        net.minecraft.world.item.crafting.RecipeSerializer<?> serializer = BuiltInRegistries.RECIPE_SERIALIZER.getValue(type);
        if (serializer == null) {
            SKIPPED.computeIfAbsent("recipe type " + type, k -> new java.util.ArrayList<>()).add(id);
            return;
        }
        Recipe<?> recipe;
        try {
            recipe = Recipe.DIRECT_CODEC.parse(OPS.get(), modernize(body, null)).getOrThrow(Unknown::new);
        } catch (Unknown unknown) {
            // an item this pack does not have (another mod's): left out, in the summary
            SKIPPED.computeIfAbsent(unknown.getMessage(), k -> new ArrayList<>()).add(id);
            return;
        }
        Removals.protect(rl);
        out.accept(ResourceKey.create(Registries.RECIPE, rl), recipe, null);
    }

    /** Why a JSON recipe cannot be read: nearly always an item or a tag that is not in this pack. */
    private static final class Unknown extends RuntimeException {

        private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

        private Unknown(String error) {
            super(ID.matcher(error).results().map(java.util.regex.MatchResult::group)
                    .filter(id -> !id.startsWith("minecraft:")).findFirst().orElse(error), null, false, false);
        }
    }

    private static final Supplier<DynamicOps<JsonElement>> OPS = () -> RegistryAccess
            .fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).createSerializationContext(JsonOps.INSTANCE);

    private static final Set<String> RESULTS = Set.of("result", "results", "output", "outputs", "transitionalItem",
            "transitional_item");

    /**
     * The recipes were written for Minecraft 1.20: an ingredient was {@code {"item": id}} or {@code {"tag": id}} and is
     * the id or {@code #id} now; a result was {@code {"item": id, "count": n}} and its id is called {@code id} now.
     */
    private static JsonElement modernize(JsonElement json, String key) {
        if (json.isJsonArray()) {
            JsonArray array = new JsonArray();
            for (JsonElement element : json.getAsJsonArray()) array.add(modernize(element, key));
            return array;
        }
        if (!json.isJsonObject()) {
            return RESULTS.contains(String.valueOf(key)) && json.isJsonPrimitive() && json.getAsString().contains(":") ?
                    result(json.getAsString()) : json;
        }
        JsonObject old = json.getAsJsonObject();
        boolean result = RESULTS.contains(String.valueOf(key));
        if (!result && old.size() == 1 && old.has("item")) return old.get("item");
        if (!result && old.size() == 1 && old.has("tag")) return new JsonPrimitive("#" + commonTag(old.get("tag").getAsString()));
        JsonObject now = new JsonObject();
        for (var entry : old.entrySet()) {
            String name = result && entry.getKey().equals("item") ? "id" : entry.getKey();
            now.add(name, modernize(entry.getValue(), name));
        }
        return now;
    }

    private static JsonObject result(String id) {
        JsonObject result = new JsonObject();
        result.addProperty("id", id);
        return result;
    }

    /** The common tags moved from {@code forge:} to {@code c:}. */
    static String commonTag(String id) {
        return id.startsWith("forge:") ? "c:" + id.substring("forge:".length()) : id;
    }

    /** A recipe that threw while it was built: logged and skipped, the others still register. */
    public static void fail(String id, RuntimeException e) {
        error = null;
        // a research recipe for something of a mod that is not installed has nothing to scan
        if (String.valueOf(e.getMessage()).startsWith("Research recipe must have")) LOGGER.info("recipe {} skipped: what it researches is not in this pack", id);
        else LOGGER.error("recipe {} skipped: {}", id, e.toString());
    }

    public static FluidStack fluid(String id, int amount) {
        Fluid fluid = BuiltInRegistries.FLUID.getValue(Identifier.parse(id));
        if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
            if (error == null) error = MISSING_FLUID + id;
            return FluidStack.EMPTY;
        }
        return new FluidStack(fluid, amount);
    }

    /** One more item input for a recipe that already exists, null when this pack does not have the item. */
    static Content itemInput(String spec) {
        ItemStack st = stack(spec);
        if (st.isEmpty()) {
            error = null;
            return null;
        }
        return new Content(RecipeHelper.makeSizedIngredient(st), ChanceLogic.getMaxChancedValue(), ChanceLogic.getMaxChancedValue());
    }

    /** A fluid tag ({@code #ns:path}) and an amount. */
    public static SizedFluidIngredient fluidTag(String tag, int amount) {
        TagKey<Fluid> key = TagKey.create(Registries.FLUID, Identifier.parse(commonTag(tag)));
        if (BuiltInRegistries.FLUID.get(key).isEmpty() && error == null) error = MISSING_FLUID + "#" + key.location();
        return GTIngredients.sizedFluid(key, amount);
    }

    public static ItemStack stack(String spec) {
        if (spec.startsWith(CELL)) return filledCell(spec.substring(CELL.length()));
        Matcher m = COUNTED.matcher(spec);
        int count = 1;
        String id = spec;
        if (m.matches()) {
            count = Integer.parseInt(m.group(1));
            id = m.group(2);
        }
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            if (error == null) error = MISSING + id;
            return ItemStack.EMPTY;
        }
        return new ItemStack(item, count);
    }

    private static final String CELL = "cell of ";

    /** A Universal Fluid Cell holding 1000 mB of a fluid, as an item spec. */
    public static String cell(String fluid) {
        return CELL + fluid;
    }

    private static ItemStack filledCell(String fluid) {
        ItemStack cell = GTItems.FLUID_CELL_UNIVERSAL.asStack();
        FluidStack content = fluid(fluid, 1000);
        if (content.isEmpty()) return ItemStack.EMPTY;
        cell.set(GTDataComponents.FLUID_CONTENT, SimpleFluidContent.copyOf(content));
        return cell;
    }

    private static boolean isTag(String spec) {
        return spec.startsWith("#") || (COUNTED.matcher(spec).matches() && COUNTED.matcher(spec).replaceFirst("$2").startsWith("#"));
    }

    private static int tagCount(String spec) {
        Matcher m = COUNTED.matcher(spec);
        return m.matches() ? Integer.parseInt(m.group(1)) : 1;
    }

    private static TagKey<Item> tag(String spec) {
        Matcher m = COUNTED.matcher(spec);
        String id = m.matches() ? m.group(2) : spec;
        TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(commonTag(id.substring(1))));
        // an empty tag makes a recipe nobody can run
        if (BuiltInRegistries.ITEM.get(tag).isEmpty() && error == null) error = MISSING + "#" + tag.location();
        return tag;
    }

    public static final class B {

        private final RecipeOutput out;
        private final GTRecipeBuilder b;
        private final String id;

        B(RecipeOutput out, GTRecipeBuilder b, String id) {
            this.out = out;
            this.b = b;
            this.id = id;
        }

        public B itemInputs(String... specs) {
            for (String s : specs) {
                if (isTag(s)) {
                    b.inputItems(tag(s), tagCount(s));
                } else {
                    ItemStack st = stack(s);
                    if (!st.isEmpty()) b.inputItems(st);
                }
            }
            return this;
        }

        /** A cell that holds 1000 mB of a fluid. */
        public B inputCell(String fluid) {
            ItemStack cell = stack(cell(fluid));
            if (!cell.isEmpty()) b.inputItems(cell);
            return this;
        }

        public B notConsumable(String spec) {
            if (isTag(spec)) b.notConsumable(tag(spec));
            else {
                ItemStack st = stack(spec);
                if (!st.isEmpty()) b.notConsumable(st);
            }
            return this;
        }

        public B itemOutputs(String... specs) {
            for (String s : specs) {
                ItemStack st = stack(s);
                if (!st.isEmpty()) b.outputItems(st);
            }
            return this;
        }

        /** An output item rolled between min and max when the run ends (GT's ranged outputs). */
        public B itemOutputsRanged(String spec, int min, int max) {
            ItemStack st = stack(spec);
            if (!st.isEmpty()) b.outputItemsRanged(st, net.minecraft.util.valueproviders.UniformInt.of(min, max));
            return this;
        }

        public B inputFluids(Object... fluids) {
            for (Object f : fluids) {
                if (f instanceof FluidStack s) {
                    if (!s.isEmpty()) b.inputFluids(s);
                } else {
                    b.inputFluids((SizedFluidIngredient) f);
                }
            }
            return this;
        }

        public B outputFluids(Object... fluids) {
            for (Object f : fluids) {
                if (f instanceof FluidStack s) {
                    if (!s.isEmpty()) b.outputFluids(s);
                } else {
                    b.outputFluids((SizedFluidIngredient) f);
                }
            }
            return this;
        }

        public B notConsumableFluid(Object fluid) {
            if (fluid instanceof FluidStack s) {
                if (!s.isEmpty()) b.notConsumableFluid(s);
            } else {
                b.notConsumableFluid((SizedFluidIngredient) fluid);
            }
            return this;
        }

        public B EUt(long eut, long amperage) {
            b.EUt(eut, amperage);
            return this;
        }

        public B fusionStartEU(long eu) {
            b.fusionStartEU(eu);
            return this;
        }

        public B dimension(String dimension) {
            b.dimension(Identifier.parse(dimension));
            return this;
        }

        /** Research Station research; -1 leaves a value at the builder's default. */
        public B stationResearch(String stack, String researchId, long eut, long amperage, int cwut, int totalCwu) {
            b.stationResearch(r -> {
                r.researchStack(stack(stack));
                if (researchId != null) r.researchId(researchId);
                if (eut >= 0) r.EUt(eut, amperage);
                if (cwut >= 0) {
                    if (totalCwu >= 0) r.CWUt(cwut, totalCwu);
                    else r.CWUt(cwut);
                }
                return r;
            });
            return this;
        }

        /** Scanner research; -1 leaves a value at the builder's default. */
        public B scannerResearch(String stack, String researchId, long eut, long amperage, int duration) {
            b.scannerResearch(r -> {
                r.researchStack(stack(stack));
                if (researchId != null) r.researchId(researchId);
                if (eut >= 0) r.EUt(eut, amperage);
                if (duration >= 0) r.duration(duration);
                return r;
            });
            return this;
        }

        /** GregTech 8 has no chance boost by voltage tier any more; the number of the old recipe is kept for the record. */
        public B chancedOutput(String spec, int chance, int tierBoost) {
            ItemStack st = stack(spec);
            if (!st.isEmpty()) b.chancedOutput(st, chance);
            return this;
        }

        public B chancedInput(String spec, int chance, int tierBoost) {
            ItemStack st = stack(spec);
            if (!st.isEmpty()) b.chancedInput(st, chance);
            return this;
        }

        public B circuit(int n) {
            b.circuitMeta(n);
            return this;
        }

        public B duration(int ticks) {
            b.duration(ticks);
            return this;
        }

        public B EUt(long eut) {
            b.EUt(eut);
            return this;
        }

        public B CWUt(int cwut) {
            b.CWUt(cwut);
            return this;
        }

        public B cleanroom(String type) {
            b.cleanroom("sterile".equals(type) ? CleanroomType.STERILE_CLEANROOM : CleanroomType.CLEANROOM);
            return this;
        }

        public B blastFurnaceTemp(int kelvin) {
            b.blastFurnaceTemp(kelvin);
            return this;
        }

        public B oxygenated(boolean reverse, boolean oxygenated) {
            b.addCondition(new OxygenatedCondition(reverse, oxygenated));
            return this;
        }

        /**
         * The staged-assembly data: the first {@code globalItems} item inputs and {@code globalFluids} fluid inputs belong to every
         * stage, then each layer takes the next run of items and fluids. {@code layers} is (ticks, items, fluids) per layer.
         */
        public B addStaged(int globalItems, int globalFluids, int... layers) {
            int count = layers.length / 3;
            if (count < 1 || count > 7 || layers.length % 3 != 0) throw new IllegalArgumentException("staged " + id + ": needs 1-7 layers");
            net.minecraft.nbt.ListTag layerList = new net.minecraft.nbt.ListTag();
            int item = globalItems;
            int fluid = globalFluids;
            for (int i = 0; i < count; i++) {
                int ticks = layers[i * 3];
                int items = layers[i * 3 + 1];
                int fluids = layers[i * 3 + 2];
                if (items + fluids < 1 || items + fluids > 5) throw new IllegalArgumentException("staged " + id + ": layer " + (i + 1) + " has " + (items + fluids) + " inputs (needs 1-5)");
                net.minecraft.nbt.CompoundTag layer = new net.minecraft.nbt.CompoundTag();
                layer.putInt("duration", ticks);
                layer.put("items", range(item, items));
                layer.put("fluids", range(fluid, fluids));
                layerList.add(layer);
                item += items;
                fluid += fluids;
            }
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            tag.put("layers", layerList);
            tag.put("globalItems", range(0, globalItems));
            tag.put("globalFluids", range(0, globalFluids));
            b.addData("ashfall_staged", tag);
            return this;
        }

        private static net.minecraft.nbt.ListTag range(int from, int count) {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (int i = 0; i < count; i++) list.add(net.minecraft.nbt.IntTag.valueOf(from + i));
            return list;
        }

        public B addData(String key, int value) {
            b.addData(key, value);
            return this;
        }

        public B addData(String key, String value) {
            b.addData(key, value);
            return this;
        }

        public void save() {
            if (error != null) {
                if (error.startsWith(MISSING) || error.startsWith(MISSING_FLUID) || error.startsWith(MISSING_TYPE)) {
                    // an item, fluid or recipe type of a mod that is not installed (or not in this pack): the recipe is left out, reported once in the summary
                    SKIPPED.computeIfAbsent(error.startsWith(MISSING) ? error.substring(MISSING.length()) : error.substring("unknown ".length()),
                            k -> new java.util.ArrayList<>()).add(id);
                } else {
                    LOGGER.error("recipe {} skipped: {}", id, error);
                }
                error = null;
                return;
            }
            b.save(out);
        }
    }
}
