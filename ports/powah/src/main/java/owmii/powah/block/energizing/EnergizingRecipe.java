package owmii.powah.block.energizing;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import owmii.powah.Powah;
import owmii.powah.recipe.Recipes;

public class EnergizingRecipe implements Recipe<RecipeInput> {
    public static final Identifier ID = Powah.id("energizing");
    public static final int MAX_COUNT = 64;

    public record CountedIngredient(Ingredient ingredient, int count, boolean nonConsumed) {
        public CountedIngredient {
            count = Math.clamp(count, 1, MAX_COUNT);
        }

        public CountedIngredient(Ingredient ingredient) {
            this(ingredient, 1, false);
        }

        private static final Codec<CountedIngredient> WRAPPED_CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Ingredient.CODEC.fieldOf("ingredient").forGetter(CountedIngredient::ingredient),
                Codec.INT.optionalFieldOf("count", 1).forGetter(CountedIngredient::count),
                Codec.BOOL.optionalFieldOf("nc", false).forGetter(CountedIngredient::nonConsumed))
                .apply(instance, CountedIngredient::new));

        public static final Codec<CountedIngredient> CODEC = new Codec<>() {
            @Override
            public <T> DataResult<Pair<CountedIngredient, T>> decode(DynamicOps<T> ops, T input) {
                DataResult<MapLike<T>> mapResult = ops.getMap(input);
                if (mapResult.result().isPresent()) {
                    MapLike<T> map = mapResult.result().get();
                    T ingredientVal = map.get("ingredient");
                    T itemVal = map.get("item");
                    T tagVal = map.get("tag");
                    if (ingredientVal != null) {
                        return parseWithMeta(ops, Ingredient.CODEC.parse(ops, ingredientVal), map);
                    }
                    if (itemVal != null) {
                        return parseWithMeta(ops, Ingredient.CODEC.parse(ops, itemVal), map);
                    }
                    if (tagVal != null) {
                        DataResult<String> tagStr = ops.getStringValue(tagVal);
                        DataResult<Ingredient> tagIng = tagStr.flatMap(tag -> Ingredient.CODEC.parse(ops,
                                ops.createString(tag.startsWith("#") ? tag : "#" + tag)));
                        return parseWithMeta(ops, tagIng, map);
                    }
                    return parseWithMeta(ops, Ingredient.CODEC.parse(ops, input), map);
                }
                return Ingredient.CODEC.decode(ops, input)
                        .map(pair -> pair.mapFirst(CountedIngredient::new));
            }

            private <T> DataResult<Pair<CountedIngredient, T>> parseWithMeta(
                    DynamicOps<T> ops, DataResult<Ingredient> ingredientResult, MapLike<T> map) {
                int count = 1;
                T countVal = map.get("count");
                if (countVal != null) {
                    DataResult<Number> num = ops.getNumberValue(countVal);
                    if (num.error().isPresent()) {
                        return DataResult.error(() -> "Invalid energizing ingredient count: " + num.error().get().message());
                    }
                    count = num.result().orElse(1).intValue();
                }
                boolean nc = false;
                T ncVal = map.get("nc");
                if (ncVal != null) {
                    DataResult<Boolean> bool = ops.getBooleanValue(ncVal);
                    if (bool.error().isPresent()) {
                        return DataResult.error(() -> "Invalid energizing ingredient nc flag: " + bool.error().get().message());
                    }
                    nc = bool.result().orElse(false);
                }
                final int finalCount = count;
                final boolean finalNc = nc;
                return ingredientResult.map(ing -> Pair.of(new CountedIngredient(ing, finalCount, finalNc), ops.empty()));
            }

            @Override
            public <T> DataResult<T> encode(CountedIngredient value, DynamicOps<T> ops, T prefix) {
                if (value.count() == 1 && !value.nonConsumed()) {
                    return Ingredient.CODEC.encode(value.ingredient(), ops, prefix);
                }
                return WRAPPED_CODEC.encode(value, ops, prefix);
            }
        };

        public static final StreamCodec<RegistryFriendlyByteBuf, CountedIngredient> STREAM_CODEC = StreamCodec.composite(
                Ingredient.CONTENTS_STREAM_CODEC, CountedIngredient::ingredient,
                ByteBufCodecs.VAR_INT, CountedIngredient::count,
                ByteBufCodecs.BOOL, CountedIngredient::nonConsumed,
                CountedIngredient::new);
    }

    private final ItemStackTemplate output;
    private final long energy;
    private final NonNullList<Ingredient> ingredients;
    private final List<CountedIngredient> countedIngredients;
    private final int[] ingredientCounts;
    private final boolean[] nonConsumed;
    private final boolean countedOrNonConsumed;

    public static final MapCodec<EnergizingRecipe> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(e -> e.output),
            Codec.LONG.fieldOf("energy").forGetter(e -> e.energy),
            CountedIngredient.CODEC.listOf(1, 16)
                    .fieldOf("ingredients")
                    .forGetter(e -> e.countedIngredients))
            .apply(builder, EnergizingRecipe::of));

    public static final StreamCodec<RegistryFriendlyByteBuf, EnergizingRecipe> STREAM_CODEC = StreamCodec.composite(
            ItemStackTemplate.STREAM_CODEC,
            EnergizingRecipe::getResultItem,
            ByteBufCodecs.VAR_LONG, EnergizingRecipe::getEnergy,
            CountedIngredient.STREAM_CODEC.apply(ByteBufCodecs.list()),
            EnergizingRecipe::getCountedIngredients,
            EnergizingRecipe::of);

    public EnergizingRecipe(ItemStackTemplate output, long energy, List<Ingredient> ingredients) {
        this(output, energy, ingredients, null, null);
    }

    public EnergizingRecipe(ItemStackTemplate output, long energy, List<Ingredient> ingredients,
            int @Nullable [] counts, boolean @Nullable [] nonConsumed) {
        this.output = output;
        this.energy = energy;
        int size = ingredients.size();
        this.ingredients = NonNullList.copyOf(ingredients);
        this.ingredientCounts = new int[size];
        this.nonConsumed = new boolean[size];
        List<CountedIngredient> counted = new ArrayList<>(size);
        boolean special = false;
        for (int i = 0; i < size; i++) {
            int c = counts != null && i < counts.length ? Math.clamp(counts[i], 1, MAX_COUNT) : 1;
            boolean nc = nonConsumed != null && i < nonConsumed.length && nonConsumed[i];
            this.ingredientCounts[i] = c;
            this.nonConsumed[i] = nc;
            if (c > 1 || nc) {
                special = true;
            }
            counted.add(new CountedIngredient(this.ingredients.get(i), c, nc));
        }
        this.countedIngredients = Collections.unmodifiableList(counted);
        this.countedOrNonConsumed = special;
    }

    public static EnergizingRecipe of(ItemStackTemplate output, long energy, List<CountedIngredient> countedIngredients) {
        int size = countedIngredients.size();
        List<Ingredient> rawIngredients = new ArrayList<>(size);
        int[] counts = new int[size];
        boolean[] nc = new boolean[size];
        for (int i = 0; i < size; i++) {
            CountedIngredient ci = countedIngredients.get(i);
            rawIngredients.add(ci.ingredient());
            counts[i] = ci.count();
            nc[i] = ci.nonConsumed();
        }
        return new EnergizingRecipe(output, energy, rawIngredients, counts, nc);
    }

    public static boolean hasOutputRoom(ItemStack existing, ItemStack result) {
        if (result.isEmpty()) {
            return false;
        }
        if (existing.isEmpty()) {
            return true;
        }
        if (!ItemStack.isSameItemSameComponents(existing, result)) {
            return false;
        }
        return existing.getCount() + result.getCount() <= Math.min(MAX_COUNT, Math.min(existing.getMaxStackSize(), result.getMaxStackSize()));
    }

    public static ItemStack addOutput(ItemStack existing, ItemStack result) {
        if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, result)) {
            return result.copy();
        }
        ItemStack combined = existing.copy();
        combined.grow(result.getCount());
        return combined;
    }

    @Override
    public boolean matches(RecipeInput inv, Level world) {
        boolean allowCounted = true;
        boolean allowOutputStacking = true;
        if (inv instanceof EnergizingOrbBlockEntity.OrbInput orbInput) {
            allowCounted = orbInput.allowCounted();
            allowOutputStacking = orbInput.allowOutputStacking();
        }
        if (this.countedOrNonConsumed && !allowCounted) {
            return false;
        }
        if (inv.size() > 0 && !inv.getItem(0).isEmpty()) {
            if (!allowOutputStacking || !hasOutputRoom(inv.getItem(0), this.output.create())) {
                return false;
            }
        }
        return matchIngredientSlots(inv) != null;
    }

    /**
     * Computes a 1-to-1 assignment from each ingredient index {@code 0..ingredients.size()-1} to a distinct non-empty
     * input slot index ({@code >= 1}) in {@code inv} whose stack matches the ingredient and satisfies its required count.
     * Returns {@code null} if the non-empty input slots do not match the recipe exactly.
     */
    public int @Nullable [] matchIngredientSlots(RecipeInput inv) {
        int needed = this.ingredients.size();
        int[] filledSlots = new int[needed];
        int filledCount = 0;
        for (int slot = 1; slot < inv.size(); slot++) {
            if (!inv.getItem(slot).isEmpty()) {
                if (filledCount >= needed) {
                    return null;
                }
                filledSlots[filledCount++] = slot;
            }
        }
        if (filledCount != needed) {
            return null;
        }

        int[] slotToIngredient = new int[needed];
        Arrays.fill(slotToIngredient, -1);
        for (int ing = 0; ing < needed; ing++) {
            boolean[] visited = new boolean[needed];
            if (!augmentMatch(ing, inv, filledSlots, slotToIngredient, visited)) {
                return null;
            }
        }

        int[] ingredientToSlot = new int[needed];
        for (int s = 0; s < needed; s++) {
            ingredientToSlot[slotToIngredient[s]] = filledSlots[s];
        }
        return ingredientToSlot;
    }

    private boolean augmentMatch(int ing, RecipeInput inv, int[] filledSlots, int[] slotToIngredient, boolean[] visited) {
        Ingredient ingredient = this.ingredients.get(ing);
        int reqCount = this.ingredientCounts[ing];
        for (int s = 0; s < filledSlots.length; s++) {
            if (visited[s]) {
                continue;
            }
            ItemStack stack = inv.getItem(filledSlots[s]);
            if (stack.getCount() >= reqCount && ingredient.test(stack)) {
                visited[s] = true;
                if (slotToIngredient[s] < 0 || augmentMatch(slotToIngredient[s], inv, filledSlots, slotToIngredient, visited)) {
                    slotToIngredient[s] = ing;
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Computes the remaining stacks for every slot {@code 0..inv.size()-1} after one craft: slot 0 is preserved as-is
     * (the caller writes or stacks the craft output there), each consumed input slot is decremented by its matched
     * ingredient count, and non-consumed (mold) ingredient slots are left intact.
     */
    public ItemStack[] computeRemainingSlots(RecipeInput inv) {
        int size = inv.size();
        ItemStack[] remaining = new ItemStack[size];
        for (int i = 0; i < size; i++) {
            remaining[i] = i == 0 ? inv.getItem(0).copy() : ItemStack.EMPTY;
        }
        int[] ingredientToSlot = matchIngredientSlots(inv);
        if (ingredientToSlot == null) {
            return remaining;
        }
        for (int ing = 0; ing < ingredientToSlot.length; ing++) {
            int slot = ingredientToSlot[ing];
            ItemStack stack = inv.getItem(slot);
            if (this.nonConsumed[ing]) {
                remaining[slot] = stack.copy();
            } else {
                ItemStack rest = stack.copy();
                rest.shrink(this.ingredientCounts[ing]);
                remaining[slot] = rest.isEmpty() ? ItemStack.EMPTY : rest;
            }
        }
        return remaining;
    }

    @Override
    public ItemStack assemble(RecipeInput inv) {
        return this.output.create();
    }

    public ItemStackTemplate getResultItem() {
        return output;
    }

    @Override
    public PlacementInfo placementInfo() {
        return PlacementInfo.NOT_PLACEABLE;
    }

    @Override
    public RecipeBookCategory recipeBookCategory() {
        return RecipeBookCategories.CRAFTING_MISC;
    }

    @Override
    public RecipeSerializer<EnergizingRecipe> getSerializer() {
        return Recipes.ENERGIZING_SERIALIZER.get();
    }

    @Override
    public RecipeType<EnergizingRecipe> getType() {
        return Recipes.ENERGIZING.get();
    }

    public long getEnergy() {
        return this.energy;
    }

    public long getScaledEnergy() {
        return Math.max(1, (long) (energy * Powah.config().general.energizing_energy_ratio));
    }

    public NonNullList<Ingredient> getIngredients() {
        return this.ingredients;
    }

    public List<CountedIngredient> getCountedIngredients() {
        return this.countedIngredients;
    }

    public int[] getIngredientCounts() {
        return this.ingredientCounts.clone();
    }

    public boolean[] getNonConsumed() {
        return this.nonConsumed.clone();
    }

    public int getIngredientCount(int index) {
        return index >= 0 && index < this.ingredientCounts.length ? this.ingredientCounts[index] : 1;
    }

    public boolean isNonConsumed(int index) {
        return index >= 0 && index < this.nonConsumed.length && this.nonConsumed[index];
    }

    public boolean isCountedOrNonConsumed() {
        return this.countedOrNonConsumed;
    }

    public boolean isMoldItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (int i = 0; i < this.ingredients.size(); i++) {
            if (this.nonConsumed[i] && this.ingredients.get(i).test(stack)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public boolean showNotification() {
        return false;
    }

    @Override
    public String group() {
        return "";
    }

}
