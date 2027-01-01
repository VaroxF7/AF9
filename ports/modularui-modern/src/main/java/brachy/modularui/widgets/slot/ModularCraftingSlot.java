package brachy.modularui.widgets.slot;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.RecipeCraftingHolder;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.transfer.IndexModifier;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

@SuppressWarnings("unused")
public class ModularCraftingSlot extends ModularSlot {

    private CraftingContainerWrapper craftSlots;
    private int cols = 3, rows = 3;
    private int inputStartIndex;
    private ResourceHandler<ItemResource> inputInventory;
    private IndexModifier<ItemResource> inputModifier;

    private int amountCrafted;
    private final Consumer<Slot> slotChangeListener = this::updateCraftResult;

    public <H extends ResourceHandler<ItemResource> & IndexModifier<ItemResource>> ModularCraftingSlot(H outputInventory, int index) {
        this(outputInventory, outputInventory, index);
    }

    public ModularCraftingSlot(ItemStacksResourceHandler outputInventory, int index) {
        this(outputInventory, outputInventory::set, index);
    }

    public ModularCraftingSlot(ResourceHandler<ItemResource> outputInventory, IndexModifier<ItemResource> modifier,
                               int index) {
        super(outputInventory, modifier, index);
        this.canPut(false);
    }

    public ModularCraftingSlot gridSize(int columns, int rows) {
        this.cols = columns;
        this.rows = rows;
        this.craftSlots = null;
        return this;
    }

    public ModularCraftingSlot inputInventory(ItemStacksResourceHandler inputInventory) {
        return inputInventory(inputInventory, inputInventory::set, 0);
    }

    public ModularCraftingSlot inputInventory(ItemStacksResourceHandler inputInventory, int startIndex) {
        return inputInventory(inputInventory, inputInventory::set, startIndex);
    }

    public ModularCraftingSlot inputInventory(ResourceHandler<ItemResource> inputInventory,
                                              IndexModifier<ItemResource> modifier) {
        return inputInventory(inputInventory, modifier, 0);
    }

    public ModularCraftingSlot inputInventory(ResourceHandler<ItemResource> inputInventory,
                                              IndexModifier<ItemResource> modifier, int startIndex) {
        this.inputInventory = inputInventory;
        this.inputModifier = modifier;
        this.inputStartIndex = startIndex;
        this.craftSlots = null;
        return this;
    }

    public CraftingContainerWrapper getCraftSlots() {
        if (this.craftSlots == null) {
            if (this.inputInventory == null || this.inputModifier == null) {
                throw new IllegalStateException(
                        "The crafting inventory of the crafting slot has not been initialised. " +
                                "Call inputInventory() with appropriate arguments and optionally gridSize().");
            }
            this.craftSlots = new CraftingContainerWrapper(this, this.cols, this.rows, this.inputInventory,
                    this.inputModifier, this.inputStartIndex);
        }
        return this.craftSlots;
    }

    @Override
    public ModularSlot slotGroup(SlotGroup slotGroup) {
        if (this.getSlotGroup() == slotGroup) return this;
        if (this.getSlotGroup() != null) {
            this.getSlotGroup().removeSlotChangeListener(this.slotChangeListener);
        }
        if (slotGroup != null) {
            slotGroup.addSlotChangeListener(this.slotChangeListener);
        }

        return super.slotGroup(slotGroup);
    }

    @Override
    public @NotNull ItemStack remove(int amount) {
        if (this.hasItem()) {
            this.amountCrafted += Math.min(amount, this.getItem().getCount());
        }

        return super.remove(amount);
    }

    @Override
    protected void onQuickCraft(@NotNull ItemStack stack, int amount) {
        this.amountCrafted += amount;
        this.checkTakeAchievements(stack);
    }

    @Override
    protected void onSwapCraft(int numItemsCrafted) {
        this.amountCrafted += numItemsCrafted;
    }

    @Override
    protected void checkTakeAchievements(@NotNull ItemStack stack) {
        if (this.amountCrafted > 0) {
            stack.onCraftedBy(getPlayer(), this.amountCrafted);
            EventHooks.firePlayerCraftingEvent(getPlayer(), stack, this.getCraftSlots());
        }

        this.amountCrafted = 0;

        if (this.getItemHandler() instanceof RecipeCraftingHolder recipeHolder) {
            recipeHolder.awardUsedRecipes(getPlayer(), this.craftSlots.getItems());
        }
    }

    @Override
    public void onCraftShiftClick(Player playerIn, ItemStack itemStack) {
        if (!itemStack.isEmpty()) {
            playerIn.drop(itemStack, false, Prediction.PREDICTED);
        }
    }

    @Override
    public void onTake(@NotNull Player player, @NotNull ItemStack stack) {
        this.checkTakeAchievements(stack);

        CraftingInput.Positioned positioned = this.getCraftSlots().asPositionedCraftInput();
        CraftingInput input = positioned.input();
        int left = positioned.left();
        int top = positioned.top();

        CommonHooks.setCraftingPlayer(player);
        NonNullList<ItemStack> recipeInputs = getRemainingItems(input, player.level());
        CommonHooks.setCraftingPlayer(null);

        for (int y = 0; y < input.height(); ++y) {
            for (int x = 0; x < input.width(); ++x) {
                int slotIdx = x + left + (y + top) * this.getCraftSlots().getWidth();
                ItemStack slotItem = this.getCraftSlots().getItem(slotIdx);
                ItemStack recipeItem = recipeInputs.get(x + y * input.width());

                if (!slotItem.isEmpty()) {
                    this.getCraftSlots().removeItem(slotIdx, 1);
                    slotItem = this.getCraftSlots().getItem(slotIdx);
                }

                if (recipeItem.isEmpty()) {
                    continue;
                }
                if (slotItem.isEmpty()) {
                    this.getCraftSlots().setItem(slotIdx, recipeItem);
                } else if (ItemStack.isSameItemSameComponents(slotItem, recipeItem)) {
                    recipeItem.grow(slotItem.getCount());
                    this.getCraftSlots().setItem(slotIdx, recipeItem);
                } else if (!player.getInventory().add(recipeItem)) {
                    player.drop(recipeItem, false, Prediction.PREDICTED);
                }
            }
        }

        // force update recipe
        updateCraftResult(null);
    }

    private static NonNullList<ItemStack> getRemainingItems(CraftingInput input, Level level) {
        if (level instanceof ServerLevel serverLevel) {
            return serverLevel.recipeAccess()
                    .getRecipeFor(RecipeType.CRAFTING, input, serverLevel)
                    .map(recipe -> recipe.value().getRemainingItems(input))
                    .orElseGet(() -> CraftingRecipe.defaultCraftingReminder(input));
        }
        return CraftingRecipe.defaultCraftingReminder(input);
    }

    protected void updateCraftResult(Slot slot) {
        if (slot == this) return;
        if (!(getSyncHandler().getSyncManager().getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        ItemStack result = ItemStack.EMPTY;
        CraftingInput input = getCraftSlots().asCraftInput();

        Optional<RecipeHolder<CraftingRecipe>> possibleRecipe = level.recipeAccess()
                .getRecipeFor(RecipeType.CRAFTING, input, level);
        if (possibleRecipe.isPresent()) {
            RecipeHolder<CraftingRecipe> recipe = possibleRecipe.get();
            if (setRecipeUsed(getItemHandler(), player, recipe)) {
                result = recipe.value().assemble(input);
                if (!result.isItemEnabled(level.enabledFeatures())) {
                    result = ItemStack.EMPTY;
                }
            }
        }

        set(result);
    }

    protected boolean setRecipeUsed(@Nullable Object possibleRecipeHolder, ServerPlayer player,
                                    RecipeHolder<CraftingRecipe> recipe) {
        if (possibleRecipeHolder instanceof RecipeCraftingHolder recipeHolder) {
            return recipeHolder.setRecipeUsed(player, recipe);
        }
        return true;
    }
}
