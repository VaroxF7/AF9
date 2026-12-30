package brachy.modularui.test;

import brachy.modularui.ModularUI;
import brachy.modularui.api.IPanelHandler;
import brachy.modularui.api.IThemeApi;
import brachy.modularui.api.IUIHolder;
import brachy.modularui.api.drawable.Text;
import brachy.modularui.api.value.IDoubleValue;
import brachy.modularui.api.widget.IGuiAction;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.drawable.GuiTextures;
import brachy.modularui.drawable.progress.ProgressDrawable;
import brachy.modularui.factory.PosGuiData;
import brachy.modularui.integration.recipeviewer.RecipeSlotRole;
import brachy.modularui.screen.ModularPanel;
import brachy.modularui.screen.ModularScreen;
import brachy.modularui.screen.UISettings;
import brachy.modularui.utils.Color;
import brachy.modularui.utils.handlers.fluid.CombinedFluidHandlerWrapper;
import brachy.modularui.utils.handlers.fluid.IMultiTankFluidHandler;
import brachy.modularui.utils.handlers.fluid.MultiTankFluidHandler;
import brachy.modularui.value.StringValue;
import brachy.modularui.value.sync.BooleanSyncValue;
import brachy.modularui.value.sync.DoubleSyncValue;
import brachy.modularui.value.sync.FluidSlotSyncHandler;
import brachy.modularui.value.sync.PanelSyncManager;
import brachy.modularui.widget.ParentWidget;
import brachy.modularui.widget.SingleChildWidget;
import brachy.modularui.widgets.ButtonWidget;
import brachy.modularui.widgets.ProgressWidget;
import brachy.modularui.widgets.SlotGroupWidget;
import brachy.modularui.widgets.ToggleButton;
import brachy.modularui.widgets.layout.Flow;
import brachy.modularui.widgets.menu.DropdownWidget;
import brachy.modularui.widgets.slot.FluidSlot;
import brachy.modularui.widgets.slot.ItemSlot;
import brachy.modularui.widgets.slot.ModularSlot;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.CombinedResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@ApiStatus.Experimental
public class TestMachine {

    private static final int FLUID_SLOT_CAPACITY = 10_000;

    public static class BE extends AbstractBlockEntity implements IUIHolder<PosGuiData> {

        private final ItemStacksResourceHandler inputItems = new ItemStacksResourceHandler(4);
        private final ItemStacksResourceHandler outputItems = new ItemStacksResourceHandler(4);
        private final MultiTankFluidHandler inputFluids = new MultiTankFluidHandler(2, FLUID_SLOT_CAPACITY);
        private final MultiTankFluidHandler outputFluids = new MultiTankFluidHandler(2, FLUID_SLOT_CAPACITY);
        private final ResourceHandler<ItemResource> items = new CombinedResourceHandler<>(inputItems, outputItems);
        private final ResourceHandler<FluidResource> fluids = new CombinedFluidHandlerWrapper(inputFluids,
                outputFluids);

        private int ticks = 0;
        private boolean running = false, paused = false;
        private int recipeProgress = 0;
        @Nullable
        private Recipe lastRecipe = null;

        public BE(BlockPos pos, BlockState blockState) {
            super(TestRegistration.TEST_MACHINE_BLOCK_ENTITY.get(), pos, blockState);
        }

        public @NotNull ResourceHandler<ItemResource> getItemHandler() {
            return items;
        }

        public @NotNull ResourceHandler<FluidResource> getFluidHandler() {
            return fluids;
        }

        @Override
        public ModularScreen createScreen(PosGuiData data, ModularPanel<?> mainPanel) {
            return new ModularScreen(ModularUI.MOD_ID, mainPanel);
        }

        @Override
        public ModularPanel<?> buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings settings) {
            var panel = new ModularPanel<>("machine");
            return panel
                    .coverChildren()
                    .invisible()
                    .child(Flow.col()
                            .coverChildren()
                            .childPadding(2)
                            .child(new ParentWidget<>()
                                    .coverChildren(176, 30)
                                    .padding(7)
                                    .widgetThemeKey(IThemeApi.PANEL)
                                    .child(Recipes.buildMachineUI(panel, this.inputItems, this.outputItems,
                                            this.inputFluids, this.outputFluids, new DoubleSyncValue(this::getProgress),
                                            false))
                                    .child(new ParentWidget<>()
                                            .coverChildren()
                                            .decoration()
                                            .padding(4)
                                            .background(GuiTextures.MC_BACKGROUND.getSubArea(0, 0, 1, 0.5f))
                                            .horizontalCenter()
                                            .anchorTop(1)
                                            .child(Text.str("Machine Name").asWidget())
                                            .name("title"))
                                    .child(new ParentWidget<>()
                                            .coverChildren()
                                            .decoration()
                                            .padding(4)
                                            .paddingLeft(1)
                                            .background(GuiTextures.MC_BACKGROUND.getSubArea(0.5f, 0, 1, 1f))
                                            .bottom(7)
                                            .rightRelAnchor(0, 1f)
                                            .child(new ToggleButton()
                                                    .value(new BooleanSyncValue(() -> this.paused, v -> this.paused = v)
                                                            .allowC2S())
                                                    .overlay(true, GuiTextures.PLAY)
                                                    .overlay(false, GuiTextures.PAUSE))
                                            .name("side_options")))
                            .child(new SingleChildWidget<>()
                                    .coverChildren()
                                    .padding(7)
                                    .widgetThemeKey(IThemeApi.PANEL)
                                    .child(SlotGroupWidget.playerInventory(false))));
        }

        @Override
        public void update() {
            if (hasLevel() && !getLevel().isClientSide()) {
                if (this.running && this.lastRecipe != null && !this.paused) {
                    if (++this.recipeProgress >= this.lastRecipe.ticks) {
                        this.lastRecipe.finishRecipe(this.outputItems, this.outputFluids);
                        this.recipeProgress = 0;
                        if (this.lastRecipe.startRecipe(this.inputItems, this.inputFluids, true)) {
                            this.lastRecipe.startRecipe(this.inputItems, this.inputFluids, false);
                        } else {
                            this.running = false;
                        }
                    }
                } else if (this.ticks % 20 == 0) {
                    Recipe recipe = Recipes.findRecipe(this.inputItems, this.inputFluids, this.lastRecipe);
                    if (recipe != null) {
                        this.lastRecipe = recipe;
                        this.recipeProgress = 0;
                        this.lastRecipe.startRecipe(this.inputItems, this.inputFluids, false);
                        this.running = true;
                    }
                }
            }
            this.ticks++;
        }

        public double getProgress() {
            if (this.lastRecipe == null || !this.running) return 0;
            return (double) this.recipeProgress / this.lastRecipe.ticks;
        }
    }

    public static class Recipe {

        protected final Identifier id;
        protected final List<ItemStack> inItems = new ArrayList<>(), outItems = new ArrayList<>();
        protected final List<FluidStack> inFluids = new ArrayList<>(), outFluids = new ArrayList<>();
        private int ticks = 80;

        public Recipe(String name) {
            this.id = ModularUI.id(name);
        }

        public Recipe itemIn(ItemStack stack) {
            if (!stack.isEmpty()) this.inItems.add(stack);
            return this;
        }

        public Recipe itemIn(Item item, int count) {
            return itemIn(new ItemStack(item, count));
        }

        public Recipe itemIn(Item item) {
            return itemIn(item, 1);
        }

        public Recipe itemOut(ItemStack stack) {
            if (!stack.isEmpty()) this.outItems.add(stack);
            return this;
        }

        public Recipe itemOut(Item item, int count) {
            return itemOut(new ItemStack(item, count));
        }

        public Recipe itemOut(Item item) {
            return itemOut(item, 1);
        }

        public Recipe fluidIn(FluidStack stack) {
            if (!stack.isEmpty()) this.inFluids.add(stack);
            return this;
        }

        public Recipe fluidIn(Fluid fluid, int count) {
            return fluidIn(new FluidStack(fluid, count));
        }

        public Recipe fluidIn(Fluid fluid) {
            return fluidIn(fluid, FluidInstance.BUCKET_VOLUME);
        }

        public Recipe fluidOut(FluidStack stack) {
            if (!stack.isEmpty()) this.outFluids.add(stack);
            return this;
        }

        public Recipe fluidOut(Fluid fluid, int count) {
            return fluidOut(new FluidStack(fluid, count));
        }

        public Recipe fluidOut(Fluid fluid) {
            return fluidOut(fluid, FluidInstance.BUCKET_VOLUME);
        }

        public Recipe ticks(int ticks) {
            this.ticks = ticks;
            return this;
        }

        public boolean startRecipe(ResourceHandler<ItemResource> itemHandler,
                                   ResourceHandler<FluidResource> fluidHandler, boolean simulate) {
            try (var tx = Transaction.openRoot()) {
                for (ItemStack in : this.inItems) {
                    if (in.isEmpty()) continue;
                    int extracted = itemHandler.extract(ItemResource.of(in), in.getCount(), tx);
                    if (extracted < in.getCount()) return false;
                }
                for (FluidStack in : this.inFluids) {
                    if (in.isEmpty()) continue;
                    int extracted = fluidHandler.extract(FluidResource.of(in), in.getAmount(), tx);
                    if (extracted < in.getAmount()) return false;
                }
                if (!simulate) {
                    tx.commit();
                }
                return true;
            }
        }

        public void finishRecipe(ResourceHandler<ItemResource> itemHandler,
                                 ResourceHandler<FluidResource> fluidHandler) {
            try (var tx = Transaction.openRoot()) {
                for (ItemStack out : this.outItems) {
                    if (!out.isEmpty()) {
                        ResourceHandlerUtil.insertStacking(itemHandler, ItemResource.of(out), out.getCount(), tx);
                    }
                }
                for (FluidStack out : this.outFluids) {
                    if (!out.isEmpty()) {
                        ResourceHandlerUtil.insertStacking(fluidHandler, FluidResource.of(out), out.getAmount(), tx);
                    }
                }
                tx.commit();
            }
        }
    }

    public static class Recipes {

        public static final List<Recipe> list = Util.make(new ArrayList<>(), list -> {
            list.add(new Recipe("/stuff_to_nether_star")
                    .itemIn(Items.DIAMOND)
                    .itemIn(Items.EMERALD)
                    .itemIn(Items.GOLD_INGOT, 4)
                    .itemOut(Items.NETHER_STAR));

            final int VERY_MANY_RECIPES = 256;
            RandomSource rng = RandomSource.create("""
                      // chosen by fair dice roll.
                      // guaranteed to be random.
                    """.hashCode());

            for (int i = 1; i < VERY_MANY_RECIPES; i++) {
                int inItems = rng.nextIntBetweenInclusive(1, 4), inFluids = rng.nextIntBetweenInclusive(1, 4);
                int outItems = rng.nextIntBetweenInclusive(1, 4), outFluids = rng.nextIntBetweenInclusive(1, 4);
                Recipe recipe = new Recipe("/random_" + i)
                        .ticks(rng.nextIntBetweenInclusive(1, 512));

                while (recipe.inItems.size() < inItems) {
                    BuiltInRegistries.ITEM.getRandom(rng).ifPresent(item -> {
                        ItemStack stack = item.value().getDefaultInstance();
                        stack.setCount(Math.clamp((int) (rng.nextGaussian() * stack.getMaxStackSize()), 0,
                                stack.getMaxStackSize()));
                        recipe.itemIn(stack);
                    });
                }
                while (recipe.outItems.size() < outItems) {
                    BuiltInRegistries.ITEM.getRandom(rng).ifPresent(item -> {
                        ItemStack stack = item.value().getDefaultInstance();
                        stack.setCount(Math.clamp((int) (rng.nextGaussian() * stack.getMaxStackSize()), 0,
                                stack.getMaxStackSize()));
                        recipe.itemOut(stack);
                    });
                }
                while (recipe.inFluids.size() < inFluids) {
                    BuiltInRegistries.FLUID.getRandom(rng).ifPresent(fluid -> {
                        int amount = Math.clamp((int) (rng.nextGaussian() * FLUID_SLOT_CAPACITY), 0,
                                FLUID_SLOT_CAPACITY);
                        if (amount == 0) return;

                        recipe.fluidIn(fluid.value(), amount);
                    });
                }
                while (recipe.outFluids.size() < outFluids) {
                    BuiltInRegistries.FLUID.getRandom(rng).ifPresent(fluid -> {
                        int amount = Math.clamp((int) (rng.nextGaussian() * FLUID_SLOT_CAPACITY), 0,
                                FLUID_SLOT_CAPACITY);
                        if (amount == 0) return;

                        recipe.fluidOut(fluid.value(), amount);
                    });
                }

                list.add(recipe);
            }
        });

        public static Recipe findRecipe(ResourceHandler<ItemResource> inputItems,
                                        ResourceHandler<FluidResource> inputFluids,
                                        @Nullable Recipe lastRecipe) {
            if (lastRecipe != null && lastRecipe.startRecipe(inputItems, inputFluids, true)) return lastRecipe;
            for (Recipe recipe : list) {
                if (recipe.startRecipe(inputItems, inputFluids, true)) {
                    return recipe;
                }
            }
            return null;
        }

        public static IWidget buildMachineUI(ModularPanel<?> panel, ItemStacksResourceHandler inItems,
                                             ItemStacksResourceHandler outItems,
                                             IMultiTankFluidHandler inFluids, IMultiTankFluidHandler outFluids,
                                             IDoubleValue<?> progress,
                                             final boolean isRecipeViewerUI) {
            var val = new StringValue("Option 1");
            IPanelHandler panelHandler = IPanelHandler.simple(panel, (parent, player) -> {
                return new ModularPanel<>("test_sub_panel").size(50).overlay(Text.str("Test"));
            }, true);
            return Flow.col()
                    .coverChildren()
                    .childPadding(2)
                    .child(new DropdownWidget<>("test_drop_down", String.class)
                            .width(70)
                            .height(14)
                            .value(val)
                            .option("Option 1")
                            .option("Option 2")
                            .option("Option 3")
                            .optionToWidget((s, b) -> Text.str(s).asWidget().center().color(Color.WHITE.main)
                                    .shadow(true).padding(2)))
                    .child(new ButtonWidget<>()
                            .size(70, 14)
                            .overlay(Text.str("Sub panel"))
                            .onMousePressed((ctx, button) -> {
                                panelHandler.openPanel();
                                return true;
                            }))
                    .child(Flow.row().name("slots")
                            .coverChildren()
                            .childPadding(8)
                            .child(Flow.col().name("input")
                                    .coverChildren()
                                    .child(SlotGroupWidget.rect(2, 2, i -> new ItemSlot()
                                            .slot(new ModularSlot(inItems, i))
                                            .recipeRole(RecipeSlotRole.INPUT)))
                                    .child(SlotGroupWidget.rect(2, 1, i -> new FluidSlot()
                                            .syncHandler(new FluidSlotSyncHandler(inFluids, i))
                                            .recipeRole(RecipeSlotRole.INPUT))))
                            .child(new ProgressWidget()
                                    .value(progress)
                                    .size(20)
                                    .texture(GuiTextures.PROGRESS_ARROW, ProgressDrawable.Direction.RIGHT)
                                    .configure(w -> {
                                        if (!isRecipeViewerUI) {
                                            w.listenGuiAction((IGuiAction.MouseReleased) (ctx, button) -> {
                                                if (!ctx.isMouseAbove(w)) return false;
                                                TestRecipeViewerGuis.openTestRecipeViewerCategory();
                                                return true;
                                            });
                                        }
                                    }))
                            .child(Flow.col().name("output")
                                    .coverChildren()
                                    .child(SlotGroupWidget.rect(2, 2, i -> new ItemSlot()
                                            .slot(new ModularSlot(outItems, i).canPut(false).canDragInto(false))
                                            .recipeRole(RecipeSlotRole.OUTPUT)))
                                    .child(SlotGroupWidget.rect(2, 1, i -> new FluidSlot()
                                            .syncHandler(new FluidSlotSyncHandler(outFluids, i).canFillSlot(false))
                                            .recipeRole(RecipeSlotRole.OUTPUT)))));
        }
    }
}
