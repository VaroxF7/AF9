package com.blakebr0.mysticalagriculture.check;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.compat.gtceu.AgriSimMachine;
import com.blakebr0.mysticalagriculture.compat.gtceu.GregTechCompat;
import com.blakebr0.mysticalagriculture.registry.CropRegistry;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.multiblock.util.AutobuildHelper;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.machines.GCYMMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine;
import com.gregtechceu.gtceu.common.mui.multipreview.MultiblockSchemaInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import com.gregtechceu.gtceu.api.transfer.handler.IFluidHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Checks the GregTech side on a running server, writes one line per check and stops the server. */
@Mod("mysticalagriculture_check")
public final class ServerCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger("MA-CHECK");
    private static final BlockPos BED = new BlockPos(8, 200, 8);

    private int tick;
    private int failed;
    AgriSimMachine bed;

    public ServerCheck() {
        if (FMLEnvironment.getDist().isDedicatedServer())
            NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void check(String name, boolean ok, Object detail) {
        if (!ok) failed++;
        LOGGER.info("{} {}: {}", ok ? "PASS" : "FAIL", name, detail);
    }

    private void onTick(ServerTickEvent.Post event) {
        var level = event.getServer().overworld();
        tick++;
        try {
            if (bed != null) power();
            if (tick == 1) {
                // without a player nothing ticks otherwise
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(x, z, true);
            }
            if (tick == 20) {
                recipes(level);
                drops(level);
                ores(level);
                items(level);
                altars(level);
                build(level, Direction.NORTH, "mysticalagriculture:tertium_farmland");
                check("bonus of rich soil", close(bed.getOutputMultiplier(), 1.25) && close(bed.getTimeMultiplier(), 0.9), bed.getOutputMultiplier() + " / " + bed.getTimeMultiplier());
                put("mysticalagriculture:titanium_seeds");
            }
            // titanium: 8 essence x 1.25 in 1080 ticks, HV
            if (tick == 100) {
                check("titanium runs", bed.recipeLogic.isWorking() && bed.recipeLogic.getDuration() == 1080, state());
                check("renderer gets the seed", bed.getGrowingSeed().equals("mysticalagriculture:titanium_seeds"), bed.getGrowingSeed());
                bed.recipeLogic.setProgress(1075);
            }
            if (tick == 120) {
                check("titanium output", count("mysticalagriculture:titanium_essence") == 10, output());
                check("water used per run", 1250, used());
                check("seed stays", bed.seedSlot.getStackInSlot(0).getCount() == 1, bed.seedSlot.getStackInSlot(0));
                build(level, Direction.EAST, "mysticalagriculture:awakened_supremium_farmland");
                put("mysticalagriculture:titanium_seeds");
                bed.setBatchEnabled(true);
            }
            if (tick == 200) {
                altarResults(level);
                check("batch of 8 on the best soil", bed.recipeLogic.isWorking() && bed.recipeLogic.getLastRecipe().batchParallels == 8 && bed.recipeLogic.getDuration() == 7200, state());
                bed.recipeLogic.setProgress(7195);
            }
            if (tick == 220) {
                check("batch output", count("mysticalagriculture:titanium_essence") == 96, output());
                // a seed the mode does not know
                build(level, Direction.SOUTH, "mysticalagriculture:inferium_farmland");
                put("minecraft:wheat_seeds");
            }
            if (tick == 300) {
                check("wrong mode stands still", !bed.recipeLogic.isWorking(), state());
                mode(GregTechCompat.CROPS.get());
            }
            if (tick == 420) {
                check("wheat runs on plain soil", bed.recipeLogic.isWorking() && bed.recipeLogic.getDuration() == 1200, state());
                bed.recipeLogic.setProgress(1195);
            }
            if (tick == 440) {
                check("wheat output", count("minecraft:wheat") == 12, output());
                build(level, Direction.WEST, "mysticalagriculture:inferium_farmland");
                addParallelHatch(level);
            }
            if (tick == 460) {
                bed.setBatchEnabled(true);
                check("parallel hatch turns batch off", bed.isFormed() && bed.getParallelHatch().isPresent() && !bed.isBatchEnabled(), bed.isFormed());
                put("mysticalagriculture:titanium_seeds");
            }
            if (tick == 560) {
                check("parallel hatch", bed.recipeLogic.isWorking() && bed.recipeLogic.getLastRecipe().parallels == 4, state());
                var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(BED).inflate(6)).size();
                level.destroyBlock(BED, true);
                var after = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(BED).inflate(6));
                check("broken controller drops the seed", after.stream().anyMatch(e -> BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getPath().equals("titanium_seeds")), drops + " -> " + after.stream().map(e -> e.getItem().toString()).toList());
                LOGGER.info("DONE, {} failed", failed);
                event.getServer().halt(false);
            }
        } catch (RuntimeException e) {
            LOGGER.error("FAIL tick {}", tick, e);
            event.getServer().halt(false);
        }
    }

    private void check(String name, int expected, int actual) {
        check(name, expected == actual, actual + " of " + expected);
    }

    private static boolean close(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private void recipes(ServerLevel level) {
        var manager = level.getServer().getRecipeManager();
        var beds = new TreeMap<String, Integer>();
        for (var holder : manager.getRecipes()) {
            if (holder.value() instanceof GTRecipe recipe && holder.id().identifier().getNamespace().equals(MysticalAgriculture.MOD_ID))
                beds.merge(recipe.recipeType.id.toString(), 1, Integer::sum);
        }
        LOGGER.info("INFO GregTech recipes of this mod: {}", beds);

        int enabled = 0;
        var unobtainable = new ArrayList<String>();
        var noUse = new ArrayList<String>();
        for (var crop : CropRegistry.getInstance().getCrops()) {
            if (!crop.isEnabled()) continue;
            enabled++;
            if (manager.byKey(key(MysticalAgriculture.resource(crop.getNameWithSuffix("seeds_infusion")))).isEmpty()) unobtainable.add(crop.getName());
            var essence = new ItemStack(crop.getEssenceItem());
            boolean used = manager.getRecipes().stream().anyMatch(r -> r.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe c
                    && !c.placementInfo().isImpossibleToPlace() && c.placementInfo().ingredients().stream().anyMatch(i -> i.test(essence)));
            if (!used) noUse.add(crop.getName());
        }
        LOGGER.info("INFO {} crops on, no seed recipe: {}, essence without a use in crafting: {}", enabled, unobtainable, noUse);

        for (var name : List.of("aluminum", "graphite", "cobalt", "uranium", "titanium", "tungsten", "chromium", "rubber", "silicon", "sulfur", "saltpeter", "tin", "bronze", "zinc", "brass", "silver", "lead", "steel", "nickel", "electrum", "invar", "platinum", "iridium", "apatite", "ruby", "sapphire", "constantan", "peridot")) {
            check("GregTech crop " + name, !unobtainable.contains(name) && !noUse.contains(name), "");
        }

        for (var name : List.of("aluminum", "graphite", "cobalt", "uranium", "titanium", "tungsten", "chromium", "rubber", "silicon", "constantan", "peridot")) {
            var recipe = manager.byKey(key(MysticalAgriculture.resource("shaped/essence/gtceu/" + name)));
            check("essence recipe " + name, recipe.isPresent(), recipe.map(r -> r.value().display().getFirst().result().toString()).orElse("none"));
        }
        for (var name : List.of("iron", "tin", "steel", "platinum", "apatite", "sulfur", "saltpeter", "ruby")) {
            LOGGER.info("INFO essence of {}: {}", name, manager.getRecipes().stream().filter(r -> r.id().identifier().getPath().matches("essence/(common|minecraft|gems)/" + name + ".*"))
                    .map(r -> r.id().identifier().getPath() + " -> " + r.value().display().stream().map(d -> d.result().toString()).toList()).toList());
        }
        check("controller recipe", manager.byKey(key(MysticalAgriculture.resource("shaped/agri_sim"))).isPresent(), "");
        check("bed has recipes in all 6 modes", beds.keySet().stream().filter(s -> s.contains("agri_sim")).count() == 6, beds.size());
    }

    private static ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> key(Identifier id) {
        return ResourceKey.create(Registries.RECIPE, id);
    }

    private void drops(ServerLevel level) {
        var empty = new ArrayList<String>();
        int count = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(MysticalAgriculture.MOD_ID)) continue;
            count++;
            var state = block.defaultBlockState();
            var age = state.getProperties().stream().filter(p -> p.getName().equals("age")).findFirst();
            if (age.isPresent()) state = state.setValue(BlockStateProperties.AGE_7, 7);
            var pos = new BlockPos(0, 250, 0);
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            var drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), null, new ItemStack(Items.NETHERITE_PICKAXE));
            // soul glass is like glass: only with silk touch
            if (drops.isEmpty() && !id.getPath().equals("soul_glass")) empty.add(id.getPath());
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        check("every block drops something", empty.isEmpty(), count + " blocks, nothing from " + empty);
        for (var ore : List.of("inferium_ore", "deepslate_prosperity_ore", "soulium_ore")) {
            var block = BuiltInRegistries.BLOCK.getValue(MysticalAgriculture.resource(ore));
            LOGGER.info("INFO {} drops {}", ore, Block.getDrops(block.defaultBlockState(), level, BlockPos.ZERO, null, null, new ItemStack(Items.NETHERITE_PICKAXE)));
        }
    }

    private void ores(ServerLevel level) {
        var found = new TreeMap<String, Integer>();
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            var chunk = level.getChunk(x, z);
            for (var section : chunk.getSections()) {
                if (section.hasOnlyAir()) continue;
                section.getStates().count((state, n) -> {
                    var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (id.getNamespace().equals(MysticalAgriculture.MOD_ID)) found.merge(id.getPath(), n, Integer::sum);
                });
            }
        }
        check("ores in the world", found.keySet().stream().anyMatch(s -> s.contains("inferium")) && found.keySet().stream().anyMatch(s -> s.contains("prosperity")), found + " in 49 chunks");

        var nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        var soul = new TreeMap<String, Integer>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            for (var section : nether.getChunk(x, z).getSections()) {
                section.getStates().count((state, n) -> {
                    var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (id.getNamespace().equals(MysticalAgriculture.MOD_ID)) soul.merge(id.getPath(), n, Integer::sum);
                });
            }
        }
        LOGGER.info("INFO nether: {} in 81 chunks", soul);
    }

    private static final BlockPos ALTAR = new BlockPos(24, 220, 24), AWAKENING = new BlockPos(-8, 220, -8);

    private void items(ServerLevel level) {
        var invalid = new ArrayList<String>();
        for (var item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (id.getNamespace().equals(MysticalAgriculture.MOD_ID) && ItemStack.validateStrict(new ItemStack(item)).isError()) invalid.add(id.getPath());
        }
        check("every item is a valid stack", invalid.isEmpty(), invalid);

        // all blocks side by side, so that their block entities tick until the end of the check
        int i = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(MysticalAgriculture.MOD_ID) || !(block instanceof net.minecraft.world.level.block.EntityBlock)) continue;
            level.setBlock(new BlockPos(-14 + 2 * (i % 12), 240, -14 + 2 * (i / 12)), block.defaultBlockState(), Block.UPDATE_ALL);
            i++;
        }
        LOGGER.info("INFO {} blocks with a block entity placed", i);
    }

    private static ItemStack first(net.minecraft.world.item.crafting.Ingredient ingredient) {
        return new ItemStack(ingredient.items().findFirst().orElseThrow());
    }

    static void place(ServerLevel level, BlockPos pos, String block) {
        level.setBlock(pos, BuiltInRegistries.BLOCK.getValue(MysticalAgriculture.resource(block)).defaultBlockState(), Block.UPDATE_ALL);
    }

    static void insert(ServerLevel level, BlockPos pos, ItemStack stack) {
        var tile = (com.blakebr0.cucumber.tileentity.BaseInventoryTileEntity) level.getBlockEntity(pos);
        tile.getInventory().set(0, net.neoforged.neoforge.transfer.item.ItemResource.of(stack), stack.getCount());
    }

    void altars(ServerLevel level) {
        var manager = level.getServer().getRecipeManager();
        place(level, ALTAR, "infusion_altar");
        var altar = (com.blakebr0.mysticalagriculture.tileentity.InfusionAltarTileEntity) level.getBlockEntity(ALTAR);
        var infusion = (com.blakebr0.mysticalagriculture.crafting.recipe.InfusionRecipe) manager.byKey(key(MysticalAgriculture.resource("titanium_seeds_infusion"))).orElseThrow().value();
        insert(level, ALTAR, first(infusion.getAltarIngredient()));
        for (int i = 0; i < 8; i++) {
            place(level, altar.getPedestalPositions().get(i), "infusion_pedestal");
            insert(level, altar.getPedestalPositions().get(i), first(infusion.getPedestalIngredients().get(i)));
        }
        altar.activate();

        place(level, AWAKENING, "awakening_altar");
        var awakening = (com.blakebr0.mysticalagriculture.tileentity.AwakeningAltarTileEntity) level.getBlockEntity(AWAKENING);
        var recipe = (com.blakebr0.mysticalagriculture.crafting.recipe.AwakeningRecipe) manager.byKey(key(MysticalAgriculture.resource("awakened_supremium_block_awakening"))).orElseThrow().value();
        insert(level, AWAKENING, first(recipe.getAltarIngredient()));
        int pedestals = 0, vessels = 0;
        for (var pos : awakening.getPedestalPositions()) {
            boolean vessel = (pos.getX() == AWAKENING.getX()) || (pos.getZ() == AWAKENING.getZ());
            place(level, pos, vessel ? "essence_vessel" : "awakening_pedestal");
            insert(level, pos, vessel ? first(recipe.getEssenceIngredients().get(vessels++).ingredient()).copyWithCount(40) : first(recipe.getPedestalIngredients().get(pedestals++)));
        }
        awakening.activate();
    }

    private void altarResults(ServerLevel level) {
        var infused = ((com.blakebr0.cucumber.tileentity.BaseInventoryTileEntity) level.getBlockEntity(ALTAR)).getInventory().getResource(1).toStack();
        check("infusion altar makes titanium seeds", infused.is(item("mysticalagriculture:titanium_seeds")), infused);
        var awakened = ((com.blakebr0.cucumber.tileentity.BaseInventoryTileEntity) level.getBlockEntity(AWAKENING)).getInventory().getResource(1).toStack();
        check("awakening altar makes awakened supremium", awakened.is(item("mysticalagriculture:awakened_supremium_block")), awakened);
    }

    void build(ServerLevel level, Direction facing, String soil) {
        for (var pos : BlockPos.betweenClosed(BED.offset(-12, -2, -12), BED.offset(12, 4, 12)))
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);

        var definition = GregTechCompat.AGRI_SIM.get();
        level.setBlock(BED, definition.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing), Block.UPDATE_ALL);
        bed = (AgriSimMachine) MetaMachine.getMachine(level, BED);
        var player = FakePlayerFactory.getMinecraft(level);
        player.setGameMode(GameType.CREATIVE);
        AutobuildHelper.tryBuildStructure(level, player, ItemStack.EMPTY, new MultiblockSchemaInfo(definition), bed, false);
        check("bed forms facing " + facing, bed.isFormed(), bed.getParts().stream().map(p -> p.getDefinition().getId().getPath()).toList());

        var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(soil));
        int soils = 0;
        for (var pos : bed.gardenSoil()) {
            if (AgriSimMachine.soilLevel(level.getBlockState(pos)) < 0) continue;
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
            soils++;
        }
        for (var part : List.copyOf(bed.getParts())) {
            if (part instanceof EnergyHatchPartMachine) replace(level, part, GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].get().defaultBlockState());
            if (part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == com.gregtechceu.gtceu.api.capability.recipe.IO.OUT)
                replace(level, part, GTMachines.ITEM_EXPORT_BUS[GTValues.HV].get().defaultBlockState());
            if (part instanceof FluidHatchPartMachine) replace(level, part, GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].get().defaultBlockState());
        }
        bed.checkAndFormStructure();
        check("bed forms with " + soils + " blocks of " + soil, bed.isFormed() && soils == 60, bed.isFormed());
        fill();
    }

    private static void replace(ServerLevel level, MetaMachine part, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlock(part.getBlockPos(), state, Block.UPDATE_ALL);
    }

    private void addParallelHatch(ServerLevel level) {
        // the casing under the block behind the controller
        var pos = BED.relative(bed.getFrontFacing().getOpposite());
        level.setBlock(pos, GCYMMachines.PARALLEL_HATCH[GTValues.IV].get().defaultBlockState(), Block.UPDATE_ALL);
        for (var part : List.copyOf(bed.getParts())) {
            if (part instanceof EnergyHatchPartMachine) replace(level, part, GTMachines.ENERGY_INPUT_HATCH[GTValues.IV].get().defaultBlockState());
        }
        bed.checkAndFormStructure();
        bed.getParallelHatch().ifPresent(hatch -> ((ParallelHatchPartMachine) hatch).setCurrentParallel(4));
        fill();
    }

    void power() {
        for (var part : bed.getParts()) {
            if (part instanceof EnergyHatchPartMachine energy) energy.energyContainer.setEnergyStored(energy.energyContainer.getEnergyCapacity());
        }
    }

    /** Like the mode button of the screen. */
    private void mode(com.gregtechceu.gtceu.api.recipe.GTRecipeType type) {
        for (int i = 0; i < 6 && bed.getRecipeType() != type; i++) bed.cycleActiveRecipeType();
    }

    private void fill() {
        for (var part : bed.getParts()) {
            if (part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.MaintenanceHatchPartMachine maintenance) maintenance.fixAllMaintenanceProblems();
            if (part instanceof FluidHatchPartMachine fluid) fluid.tank.fill(new FluidStack(Fluids.WATER, 64000), IFluidHandler.FluidAction.EXECUTE);
        }
    }

    void put(String seed) {
        bed.seedSlot.storage.setStackInSlot(0, new ItemStack(item(seed)));
        if (seed.startsWith("mystical")) mode(GregTechCompat.TIER_4.get());
        fill();
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
    }

    private int used() {
        int left = 0, size = 0;
        for (var part : bed.getParts()) {
            if (part instanceof FluidHatchPartMachine fluid) {
                left += fluid.tank.getFluidInTank(0).getAmount();
                size += fluid.tank.getTankCapacity(0);
            }
        }
        // the next run has started already
        return (size - left) / 2;
    }

    private int count(String id) {
        return output().stream().filter(s -> s.is(item(id))).mapToInt(ItemStack::getCount).sum();
    }

    private List<ItemStack> output() {
        var stacks = new ArrayList<ItemStack>();
        for (var part : bed.getParts()) {
            if (part instanceof ItemBusPartMachine bus) {
                for (int i = 0; i < bus.getInventory().getSlots(); i++) {
                    if (!bus.getInventory().getStackInSlot(i).isEmpty()) stacks.add(bus.getInventory().getStackInSlot(i));
                }
            }
        }
        return stacks;
    }

    private String state() {
        var logic = bed.recipeLogic;
        return logic.getStatus() + " " + logic.getProgress() + "/" + logic.getDuration() + ", type " + bed.getRecipeType().id + ", reason "
                + (logic.getBestFailureReason() == null ? "none" : logic.getBestFailureReason().getString());
    }
}
