package com.af9.core.devtest;

import com.af9.core.machine.NaquadahExtractorMachine;
import com.af9.core.machine.part.AirConditioningHatchPartMachine;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Dev runs only (not in the jar), when the environment variable {@code AF9_SELFTEST} is set: after the server has
 * started, places machines in the world and checks what the game would do with them: the Air Conditioning Hatch's
 * refrigerant tank and cooling units, and the Naquadah Extractor from its structure to a finished recipe. The results are
 * lines "AF9 SELFTEST ..." in the log: PASS or FAIL with what was found.
 */
@Mod.EventBusSubscriber(modid = "af9", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SelfTest {

    private static final Logger LOG = LogManager.getLogger("AF9/SelfTest");
    private static int failures;

    private SelfTest() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (System.getenv("AF9_SELFTEST") == null) return;
        ServerLevel level = event.getServer().overworld();
        try {
            hatch(level, new BlockPos(200, 100, 200));
        } catch (Throwable t) {
            fail("hatch test threw " + t);
            LOG.error("hatch", t);
        }
        try {
            extractor(level, new BlockPos(300, 100, 300));
        } catch (Throwable t) {
            fail("extractor test threw " + t);
            LOG.error("extractor", t);
        }
        try {
            recipes(event.getServer());
        } catch (Throwable t) {
            fail("recipe test threw " + t);
            LOG.error("recipes", t);
        }
        LOG.info("AF9 SELFTEST DONE failures={}", failures);
    }

    /** The plastic circuit board's lapis route (Patches.circuitLapis): annealed bronze foil and Lapis Butene-II-Sulfonate. */
    private static void recipes(net.minecraft.server.MinecraftServer server) {
        var manager = server.getRecipeManager();
        var lapis = manager.byKey(new ResourceLocation("af9", "chemical_reactor/plastic_circuit_board_lapis"));
        check(lapis.isPresent(), "the plastic circuit board has a lapis recipe");
        check(manager.byKey(new ResourceLocation("gtceu", "chemical_reactor/plastic_circuit_board_iron3")).isEmpty(),
                "GT's iron(III) chloride plastic board recipe is gone");
        if (lapis.isEmpty() || !(lapis.get() instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe recipe)) return;
        StringBuilder in = new StringBuilder();
        for (var content : recipe.inputs.getOrDefault(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP, java.util.List.of())) {
            if (content.content instanceof net.minecraft.world.item.crafting.Ingredient ing && ing.getItems().length > 0) {
                in.append(ForgeRegistries.ITEMS.getKey(ing.getItems()[0].getItem())).append('x').append(ing.getItems()[0].getCount()).append(' ');
            }
        }
        for (var content : recipe.inputs.getOrDefault(com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability.CAP, java.util.List.of())) {
            if (content.content instanceof com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient ing && ing.getStacks().length > 0) {
                in.append(ForgeRegistries.FLUIDS.getKey(ing.getStacks()[0].getFluid())).append('x').append(ing.getAmount()).append(' ');
            }
        }
        LOG.info("AF9 SELFTEST lapis board inputs: {}", in);
        check(in.toString().contains("gtceu:annealed_bronze_foil") && in.toString().contains("gtceu:lapis_butene_ii_sulfonate") &&
                !in.toString().contains("copper_foil") && !in.toString().contains("iron_iii_chloride"),
                "its inputs are annealed bronze foil and lapis sulfonate: " + in);
    }

    private static void check(boolean ok, String what) {
        if (ok) LOG.info("AF9 SELFTEST PASS {}", what);
        else fail(what);
    }

    private static void fail(String what) {
        failures++;
        LOG.error("AF9 SELFTEST FAIL {}", what);
    }

    private static FluidStack fluid(String id, int amount) {
        var fluid = ForgeRegistries.FLUIDS.getValue(new ResourceLocation(id));
        return new FluidStack(fluid, amount);
    }

    private static MetaMachine place(ServerLevel level, BlockPos pos, String machineId) {
        level.getChunkAt(pos);
        var definition = GTRegistries.MACHINES.get(new ResourceLocation("gtceu", machineId));
        level.setBlock(pos, definition.getBlock().defaultBlockState(), 3);
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof IMachineBlockEntity holder ? holder.getMetaMachine() : null;
    }

    //////////////////////////////////////
    // ********* The cooling loop ******//
    //////////////////////////////////////

    private static void hatch(ServerLevel level, BlockPos pos) {
        int[][] cases = { { GTValues.MV, 1 }, { GTValues.HV, 2 }, { GTValues.EV, 4 }, { GTValues.IV, 8 } };
        String[] names = { "mv", "hv", "ev", "iv" };
        String[] refrigerants = { "gtceu:ammonia", "gtceu:isobutane", "gtceu:chlorodifluoromethane",
                "gtceu:tetrafluoroethane" };
        // expected cooling units per hatch tier and refrigerant (the table of docs/refrigerants.md)
        int[][] expected = { { 1, 1, 2, 2 }, { 2, 3, 3, 4 }, { 4, 5, 6, 8 }, { 8, 10, 12, 16 } };
        for (int t = 0; t < 4; t++) {
            MetaMachine m = place(level, pos.offset(t * 2, 0, 0), names[t] + "_air_conditioning_hatch");
            check(m instanceof AirConditioningHatchPartMachine, names[t] + " hatch is an AirConditioningHatchPartMachine: " + m);
            if (!(m instanceof AirConditioningHatchPartMachine hatch)) continue;
            hatch.tank.drainInternal(1_000_000, IFluidHandler.FluidAction.EXECUTE);
            check(hatch.getCoolingUnits() == 0, names[t] + " empty hatch is worth 0 units");
            check(!hatch.drainRefrigerant(10), names[t] + " empty hatch cannot be drained");
            check(hatch.tank.fillInternal(fluid("minecraft:water", 1000), IFluidHandler.FluidAction.EXECUTE) == 0,
                    names[t] + " tank refuses water");
            for (int r = 0; r < 4; r++) {
                hatch.tank.drainInternal(1_000_000, IFluidHandler.FluidAction.EXECUTE);
                int filled = hatch.tank.fillInternal(fluid(refrigerants[r], 1000), IFluidHandler.FluidAction.EXECUTE);
                check(filled == 1000, names[t] + " tank takes " + refrigerants[r] + " (" + filled + ")");
                check(hatch.getCoolingUnits() == expected[t][r],
                        names[t] + " + " + refrigerants[r] + " = " + hatch.getCoolingUnits() + " units, expected " + expected[t][r]);
                int per = hatch.consumptionFor(10);
                check(hatch.drainRefrigerant(10) && hatch.getRefrigerantAmount() == 1000 - per,
                        names[t] + " + " + refrigerants[r] + " used " + per + " mB in 10 ticks, left " + hatch.getRefrigerantAmount());
            }
            // a pipe or a hopper fills it through the capability on the sides
            // nothing fills it from outside: a pipe or a hopper finds no way in
            var cap = hatch.getFluidHandlerCap(Direction.NORTH, false);
            check(cap == null || cap.fill(fluid("gtceu:ammonia", 1000), IFluidHandler.FluidAction.EXECUTE) == 0,
                    names[t] + " hatch refuses to be filled through its capability");
            check(!hatch.isAuxiliaryFluidInput(), names[t] + " hatch has no Auxiliary mode");
            // the machine fills it from a fluid input hatch in Auxiliary mode
            MetaMachine srcMachine = place(level, pos.offset(t * 2, 0, 2), "iv_input_hatch");
            check(srcMachine instanceof FluidHatchPartMachine, names[t] + " source is a fluid input hatch: " + srcMachine);
            if (srcMachine instanceof FluidHatchPartMachine src) {
                hatch.tank.drainInternal(1_000_000, IFluidHandler.FluidAction.EXECUTE);
                src.tank.drainInternal(1_000_000, IFluidHandler.FluidAction.EXECUTE);
                src.tank.fill(fluid(refrigerants[t], 1000), IFluidHandler.FluidAction.EXECUTE);
                src.setAuxiliary(false);
                check(hatch.refillFrom(src) == 0, names[t] + " a Primary fluid hatch feeds nothing");
                src.setAuxiliary(true);
                check(src.isAuxiliaryFluidInput() && src.getRecipeHandlers().isEmpty(), names[t] + " Auxiliary hatch is no recipe input");
                int moved = hatch.refillFrom(src);
                check(moved == 1000 && src.tank.getFluidInTank(0).isEmpty() && hatch.getRefrigerantAmount() == 1000,
                        names[t] + " Auxiliary hatch fed " + moved + " mB, hatch holds " + hatch.getRefrigerantAmount());
                check(hatch.getCoolingUnits() == expected[t][t], names[t] + " fed hatch is worth " + hatch.getCoolingUnits() + " units");
                src.setAuxiliary(false);
            }
            check(hatch.getRecipeHandlers().stream().noneMatch(h -> h.isValid(IO.IN)),
                    names[t] + " tank is no recipe input");
            check(!hatch.swapIO(), names[t] + " cannot be swapped to an export hatch");
            // runs dry: the interval is not covered, the tank is emptied, the cooling has lapsed
            hatch.tank.drainInternal(1_000_000, IFluidHandler.FluidAction.EXECUTE);
            hatch.tank.fillInternal(fluid("gtceu:ammonia", 1), IFluidHandler.FluidAction.EXECUTE);
            check(!hatch.drainRefrigerant(20), names[t] + " nearly empty hatch lapses");
        }
    }

    //////////////////////////////////////
    // ***** The Naquadah Extractor ****//
    //////////////////////////////////////

    private static void copyProperties(BlockState from, BlockState to, BlockState[] out) {
        BlockState state = to;
        for (Property<?> p : from.getProperties()) {
            if (state.hasProperty(p)) state = set(state, from, p);
        }
        out[0] = state;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static BlockState set(BlockState state, BlockState from, Property p) {
        return state.setValue(p, from.getValue(p));
    }

    private static void extractor(ServerLevel level, BlockPos origin) {
        var definition = (MultiblockMachineDefinition) GTRegistries.MACHINES.get(new ResourceLocation("gtceu", "naquadah_extractor"));
        MultiblockShapeInfo shape = definition.getMatchingShapes().get(0);
        var blocks = shape.getBlocks();
        BlockPos controllerPos = null;
        for (int x = 0; x < blocks.length; x++) {
            for (int y = 0; y < blocks[x].length; y++) {
                for (int z = 0; z < blocks[x][y].length; z++) {
                    var info = blocks[x][y][z];
                    if (info == null || info.getBlockState().isAir()) continue;
                    BlockPos pos = origin.offset(x, y, z);
                    level.getChunkAt(pos);
                    BlockState state = info.getBlockState();
                    Block block = state.getBlock();
                    if (block instanceof IMachineBlock mb) {
                        var def = mb.getDefinition();
                        String path = def.getId().getPath();
                        if (path.endsWith("_energy_input_hatch")) {
                            BlockState[] out = new BlockState[1];
                            copyProperties(state, GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].getBlock().defaultBlockState(), out);
                            state = out[0];
                        }
                        if (def == definition) controllerPos = pos;
                    }
                    level.setBlock(pos, state, 3);
                }
            }
        }
        check(controllerPos != null, "extractor controller found in its preview shape");
        if (controllerPos == null) return;
        BlockState controllerState = level.getBlockState(controllerPos);
        BlockState[][] extra = {
                { null }, { null }, { null }, { null } };
        net.minecraft.world.level.block.Block[] partBlocks = {
                GTMachines.ENERGY_INPUT_HATCH[GTValues.UV].getBlock(), GTMachines.ITEM_IMPORT_BUS[GTValues.IV].getBlock(),
                GTMachines.ITEM_EXPORT_BUS[GTValues.IV].getBlock(), GTMachines.FLUID_IMPORT_HATCH[GTValues.IV].getBlock() };
        BlockPos[] partPos = { origin, origin.offset(1, 0, 0), origin.offset(2, 0, 0), origin.offset(0, 1, 0) };
        for (int i = 0; i < 4; i++) {
            check(level.getBlockState(partPos[i]).getBlock() == com.gregtechceu.gtceu.common.data.GTBlocks.CASING_TITANIUM_STABLE.get(),
                    "position " + partPos[i] + " in the shape is a stable titanium casing (hatches go there)");
            copyProperties(controllerState, partBlocks[i].defaultBlockState(), extra[i]);
            level.setBlock(partPos[i], extra[i][0], 3);
        }
        MetaMachine machine = ((IMachineBlockEntity) level.getBlockEntity(controllerPos)).getMetaMachine();
        check(machine instanceof NaquadahExtractorMachine, "controller is a NaquadahExtractorMachine");
        if (!(machine instanceof NaquadahExtractorMachine extractor)) return;
        // the dev world keeps what an earlier run built: start from an unformed machine, so the parts are found again
        if (extractor.isFormed()) extractor.onStructureInvalid();
        boolean matches = extractor.checkPatternWithLock();
        check(matches, "the pattern matches the preview shape with hatches in four of its casings");
        // GT's structure checker forms the machine when the pattern matches: do the same
        if (matches) extractor.onStructureFormed();
        var state = extractor.getMultiblockState();
        LOG.info("AF9 SELFTEST pattern error: {} at {}", state.error == null ? null : state.error.getErrorInfo(),
                state.error == null ? null : state.error.getPos());
        check(extractor.isFormed(), "the structure forms from its own preview shape");
        if (!extractor.isFormed()) return;

        for (IMultiPart part : extractor.getParts()) LOG.info("AF9 SELFTEST part {} at {}", part.getClass().getSimpleName(), part.self().getPos());
        // the preview has a maintenance hatch, and a new one starts with problems: fix them like a player would
        for (IMultiPart part : extractor.getParts()) {
            if (part instanceof com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine maintenance) {
                maintenance.setMaintenanceProblems((byte) 63);
            }
        }
        LOG.info("AF9 SELFTEST maintenance problems={} enabled={} working={}", extractor.hasMaintenanceProblems(),
                extractor.getRecipeLogic().isWorkingEnabled(), extractor.getRecipeLogic().isWorking());
        check(extractor.getStatus() == com.af9.core.machine.console.ConsoleWidget.STATUS_NO_SHARDS,
                "console says NO SHARDS while empty (status " + extractor.getStatus() + ")");
        check(extractor.infoLines().size() == 4, "console has four readout lines");

        EnergyHatchPartMachine energy = null;
        ItemBusPartMachine in = null, out = null;
        FluidHatchPartMachine fluidIn = null;
        for (IMultiPart part : extractor.getParts()) {
            if (part instanceof EnergyHatchPartMachine e) energy = e;
            else if (part instanceof ItemBusPartMachine b) {
                if (b.getInventory().handlerIO == IO.IN) in = b;
                else out = b;
            }
        }
        for (IMultiPart part : extractor.getParts()) {
            if (part instanceof FluidHatchPartMachine f && f.tank.handlerIO == IO.IN) fluidIn = f;
        }
        LOG.info("AF9 SELFTEST parts energy={} itemIn={} itemOut={} fluidIn={}", energy, in, out, fluidIn);
        check(energy != null && in != null && out != null && fluidIn != null, "the preview has energy, item in/out and fluid in");
        if (energy == null || in == null || out == null || fluidIn == null) return;

        in.getInventory().insertItem(0, new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("af9", "nether_star_shard")), 2), false);
        check(extractor.getShards() == 2, "console counts 2 shards: " + extractor.getShards());
        check(extractor.getStatus() == com.af9.core.machine.console.ConsoleWidget.STATUS_NO_FUEL,
                "console says NO HYDROGEN with shards only (status " + extractor.getStatus() + ")");
        fluidIn.tank.fill(fluid("gtceu:hydrogen", 4000), IFluidHandler.FluidAction.EXECUTE);
        check(extractor.getHydrogen() == 4000, "console counts 4,000 mB hydrogen: " + extractor.getHydrogen());
        energy.energyContainer.addEnergy(7680L * 2000);
        extractor.getRecipeLogic().findAndHandleRecipe();
        check(extractor.getRecipeLogic().isWorking(), "the recipe starts (status " + extractor.getStatus() + ")");
        // a cable keeps the hatch's buffer full: the test tops it up every tick
        for (int i = 0; i < 700; i++) {
            energy.energyContainer.addEnergy(2_000_000L);
            extractor.getRecipeLogic().serverTick();
        }
        var logic = extractor.getRecipeLogic();
        LOG.info("AF9 SELFTEST after the run: working={} status={} progress={} duration={} energy={} lastRecipe={}", logic.isWorking(),
                logic.getStatus(), logic.getProgress(), logic.getDuration(), energy.energyContainer.getEnergyStored(),
                logic.getLastRecipe() == null ? null : logic.getLastRecipe().id);
        for (IMultiPart part : extractor.getParts()) {
            if (part instanceof ItemBusPartMachine bus) {
                for (int i = 0; i < bus.getInventory().getSlots(); i++) {
                    if (!bus.getInventory().getStackInSlot(i).isEmpty()) {
                        LOG.info("AF9 SELFTEST bus {} io={} slot {}: {}", bus.getPos(), bus.getInventory().handlerIO, i,
                                bus.getInventory().getStackInSlot(i));
                    }
                }
            }
        }
        long dust = 0;
        for (IMultiPart part : extractor.getParts()) {
            if (part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == IO.OUT) {
                for (int i = 0; i < bus.getInventory().getSlots(); i++) {
                    ItemStack stack = bus.getInventory().getStackInSlot(i);
                    if (!stack.isEmpty() && ForgeRegistries.ITEMS.getKey(stack.getItem()).toString().equals("gtceu:naquadah_dust")) {
                        dust += stack.getCount();
                    }
                }
            }
        }
        check(dust == 2, "the run ends with 2 naquadah dust in the output buses: " + dust);
        check(extractor.getShards() == 0 && extractor.getHydrogen() == 0, "the inputs are used up");
    }
}
