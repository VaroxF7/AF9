package com.ashfall.core.check;

import com.ashfall.core.distillation.DistillationFacilityMachine;
import com.ashfall.core.distillation.DistillationModuleMachine;
import com.ashfall.core.elevator.SpaceElevatorMachine;
import com.ashfall.core.elevator.SpaceModuleMachine;
import com.ashfall.core.machine.ChipFoundryMachine;
import com.ashfall.core.litho.Coolant;
import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.LithoMachine;
import com.ashfall.core.machine.OrbitalLithographyMachine;
import com.ashfall.core.machine.ParticleAcceleratorMachine;
import com.ashfall.core.machine.PlasmaForgeMachine;
import com.ashfall.core.machine.PhotolithographyScannerMachine;
import com.ashfall.core.machine.SanguiniteHearthMachine;
import com.ashfall.core.machine.part.CoolantHatchPartMachine;
import com.ashfall.core.machine.part.AirConditioningHatchPartMachine;
import com.ashfall.core.pattern.AshfallPatterns;
import com.ashfall.core.registry.AshfallBlocks;
import com.ashfall.core.staged.StagedRecipeLogic;
import com.ashfall.core.staged.StagedRecipes;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableLaserContainer;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifierList;
import com.gregtechceu.gtceu.api.recipe.ingredient.GTIngredients;
import com.gregtechceu.gtceu.common.blockentity.OpticalPipeBlockEntity;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.MaintenanceHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.OpticalComputationHatchMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.RotorHolderPartMachine;
import com.gregtechceu.gtceu.common.machine.storage.CreativeComputationProviderMachine;
import com.gregtechceu.gtceu.common.item.behavior.TurbineRotorBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Machines at work: every multiblock runs its cheapest recipe, some have a scenario of their own. */
final class Scenarios {

    private final ServerLevel overworld;
    private final Deque<Scenario> todo = new ArrayDeque<>();
    private int place;
    /** For {@link Look}: the machine is kept running instead of being hurried to its end. */
    boolean hold;
    Scenario running;
    private ServerLevel last;

    Scenarios(ServerLevel level, List<MultiblockMachineDefinition> machines) {
        this(level, machines, 0);
    }

    Scenarios(ServerLevel level, List<MultiblockMachineDefinition> machines, int place) {
        this.place = place;
        this.overworld = level;
        for (MultiblockMachineDefinition definition : machines) {
            switch (definition.getId().getPath()) {
                case "distillation_module" -> {}
                case "distillation_facility" -> todo.add(new Facility(definition));
                case "space_elevator" -> todo.add(new Tower(definition));
                case "space_mining_module_mk1", "space_mining_module_mk2", "space_mining_module_mk3", "space_pumping_module" -> {}
                default -> todo.add(new Workout(definition));
            }
        }
    }

    /** True while there is more to do. */
    boolean tick() {
        if (running == null) {
            running = todo.poll();
            if (running == null) return false;
            guard(running, () -> {
                running.start();
                return false;
            });
        }
        if (running != null && running.machine != null && guard(running, running::tick)) running = null;
        if (running == null && last != null) ServerCheck.release(last, new BlockPos((place - 1) * 192, 100, 1024));
        else if (running != null && running.machine == null) running = null;
        return true;
    }

    private boolean guard(Scenario scenario, java.util.function.BooleanSupplier step) {
        try {
            return step.getAsBoolean();
        } catch (RuntimeException | Error e) {
            ServerCheck.LOGGER.error("", e);
            ServerCheck.check("runs " + scenario.name, false, e.toString());
            running = null;
            return true;
        }
    }

    abstract class Scenario {

        final MultiblockMachineDefinition definition;
        final String name;
        WorkableMultiblockMachine machine;
        int age;
        ServerLevel level = overworld;

        Scenario(MultiblockMachineDefinition definition) {
            this.definition = definition;
            this.name = definition.getId().getPath();
        }

        void start() {
            last = level;
            MultiblockControllerMachine controller = ServerCheck.build(level, definition, Direction.EAST,
                    new BlockPos(place++ * 192, 100, 1024));
            if (!(controller instanceof WorkableMultiblockMachine workable)) {
                ServerCheck.LOGGER.info("INFO {} runs no recipes", name);
                return;
            }
            machine = workable;
            for (MultiblockPartMachine part : List.copyOf(machine.getParts())) upgrade(part);
            reform();
        }

        /** Sets a field of a machine, its class's or an inherited one. */
        void set(Object target, String field, Object value) {
            for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
                try {
                    var found = type.getDeclaredField(field);
                    found.setAccessible(true);
                    found.set(target, value);
                    return;
                } catch (NoSuchFieldException next) {
                    // an inherited one
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
            throw new IllegalStateException("no field " + field + " in " + target.getClass());
        }

        /** A turbine rotor for every rotor holder; how many there are. */
        int rotors(MultiblockControllerMachine machine) {
            int holders = 0;
            for (MultiblockPartMachine part : machine.getParts()) {
                if (!(part instanceof RotorHolderPartMachine holder)) continue;
                holders++;
                ItemStack rotor = GTItems.TURBINE_ROTOR.asStack();
                TurbineRotorBehaviour.getBehaviour(rotor).setPartMaterial(rotor, GTMaterials.Titanium.get());
                holder.setRotorStack(rotor);
            }
            return holders;
        }

        /** An optical cable from every computation hatch to a creative computation provider. */
        boolean compute(MultiblockControllerMachine machine) {
            for (MultiblockPartMachine part : List.copyOf(machine.getParts())) {
                if (!(part instanceof OpticalComputationHatchMachine)) continue;
                // the first that fits is a wireless one
                BlockState hatch = part.getBlockState();
                if (!hatch.is(GTResearchMachines.COMPUTATION_HATCH_RECEIVER.get().defaultBlockState().getBlock()))
                    level.setBlock(part.getBlockPos(), GTResearchMachines.COMPUTATION_HATCH_RECEIVER.get().defaultBlockState(), Block.UPDATE_ALL);
                Direction out = Direction.Plane.HORIZONTAL.stream().filter(side -> level.getBlockState(part.getBlockPos().relative(side)).isAir())
                        .findFirst().orElse(Direction.UP);
                BlockPos cable = part.getBlockPos().relative(out), at = cable.relative(out);
                level.setBlock(cable, GTBlocks.OPTICAL_PIPES[0].getDefaultState(), Block.UPDATE_ALL);
                level.setBlock(at, GTMachines.CREATIVE_COMPUTATION_PROVIDER.get().defaultBlockState(), Block.UPDATE_ALL);
                set(MetaMachine.getMachine(level, at), "maxCWUt", 100_000);
                ((CreativeComputationProviderMachine) MetaMachine.getMachine(level, at)).setWorkingEnabled(true);
                OpticalPipeBlockEntity pipe = (OpticalPipeBlockEntity) level.getBlockEntity(cable);
                pipe.setConnection(out, true, false);
                pipe.setConnection(out.getOpposite(), true, false);
            }
            reform();
            return true;
        }

        void reform() {
            machine.checkAndFormStructure();
        }

        private void upgrade(MultiblockPartMachine part) {
            var hatch = part instanceof EnergyHatchPartMachine energy && energy.energyContainer.getHandlerIO() == IO.IN ?
                    GTMachines.ENERGY_INPUT_HATCH_16A :
                    part instanceof LaserHatchPartMachine ? GTMachines.LASER_INPUT_HATCH_256 :
                    part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == IO.IN ? GTMachines.ITEM_IMPORT_BUS :
                    part instanceof ItemBusPartMachine ? GTMachines.ITEM_EXPORT_BUS :
                    part instanceof FluidHatchPartMachine fluid && fluid.tank.handlerIO == IO.IN ? GTMachines.FLUID_IMPORT_HATCH_9X :
                    part instanceof FluidHatchPartMachine ? GTMachines.FLUID_EXPORT_HATCH_9X : null;
            if (hatch == null || !part.getClass().getName().startsWith("com.gregtechceu.")) return;
            level.setBlock(part.getBlockPos(), best(hatch).get().defaultBlockState(), Block.UPDATE_ALL);
        }

        <T> T best(T[] tiers) {
            for (int i = Math.min(tiers.length - 1, GTValues.UIV); ; i--) if (tiers[i] != null) return tiers[i];
        }

        void care() {
            for (MultiblockPartMachine part : machine.getParts()) {
                if (part instanceof EnergyHatchPartMachine energy && energy.energyContainer.getHandlerIO() == IO.IN)
                    energy.energyContainer.setEnergyStored(energy.energyContainer.getEnergyCapacity());
                if (part instanceof LaserHatchPartMachine laser)
                    for (var trait : laser.getAllTraits()) if (trait instanceof NotifiableLaserContainer store) store.setEnergyStored(store.getEnergyCapacity());
                if (part instanceof MaintenanceHatchPartMachine maintenance) maintenance.fixAllMaintenanceProblems();
                // the hatches stand with their fronts into the structure, where an output would push into its neighbour
                if (part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == IO.OUT) bus.setWorkingEnabled(false);
                if (part instanceof FluidHatchPartMachine hatch && hatch.tank.handlerIO == IO.OUT) hatch.setWorkingEnabled(false);
            }
        }

        /** True when done. */
        abstract boolean tick();

        /** The cheapest recipe whose inputs fit the hatches. */
        GTRecipe cheapest(WorkableMultiblockMachine machine) {
            return cheapest(machine, machine);
        }

        GTRecipe cheapest(WorkableMultiblockMachine machine, WorkableMultiblockMachine hatches) {
            List<GTRecipe> all = new ArrayList<>();
            for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
                if (holder.value() instanceof GTRecipe recipe && List.of(machine.getRecipeTypes()).contains(recipe.recipeType) &&
                        RecipeHelper.checkConditions(recipe, machine.recipeLogic).isSuccess() && suits(recipe) && fits(hatches, recipe)) all.add(recipe);
            }
            return all.stream().min(Comparator.comparingInt((GTRecipe recipe) -> RecipeHelper.getRecipeEUtTier(recipe))
                    .thenComparing(recipe -> RecipeHelper.getRealEUt(recipe).getTotalEU())
                    .thenComparing(recipe -> recipe.id.toString())).orElse(null);
        }

        static boolean allChances(GTRecipe recipe) {
            return recipe.outputs.values().stream().flatMap(List::stream).allMatch(content -> content.chance() < content.maxChance());
        }

        boolean suits(GTRecipe recipe) {
            return true;
        }

        private boolean fits(WorkableMultiblockMachine machine, GTRecipe recipe) {
            int slots = 0, tanks = 0, itemsOut = 0, fluidsOut = 0;
            for (MultiblockPartMachine part : machine.getParts()) {
                if (part instanceof ItemBusPartMachine bus) {
                    if (bus.getInventory().handlerIO == IO.IN) slots += bus.getInventory().getSlots();
                    else itemsOut += bus.getInventory().getSlots();
                }
                if (part instanceof FluidHatchPartMachine hatch) {
                    if (hatch.tank.handlerIO == IO.IN) tanks += hatch.tank.getTanks();
                    else fluidsOut += hatch.tank.getTanks();
                }
            }
            return recipe.getInputContents(ItemRecipeCapability.CAP).stream().mapToInt(content -> {
                ItemStack[] stacks = GTIngredients.stacks(ItemRecipeCapability.CAP.of(content.content()));
                return stacks.length == 0 ? 1 : (stacks[0].getCount() - 1) / stacks[0].getMaxStackSize() + 1;
            }).sum() <= slots &&
                    recipe.getInputContents(FluidRecipeCapability.CAP).size() <= tanks &&
                    recipe.getOutputContents(ItemRecipeCapability.CAP).size() <= itemsOut &&
                    recipe.getOutputContents(FluidRecipeCapability.CAP).size() <= fluidsOut;
        }

        void feed(WorkableMultiblockMachine hatches, GTRecipe recipe) {
            List<ItemStack> items = new ArrayList<>();
            for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
                ItemStack[] stacks = GTIngredients.stacks(ItemRecipeCapability.CAP.of(content.content()));
                if (stacks.length == 0) continue;
                for (int left = stacks[0].getCount(), max = stacks[0].getMaxStackSize(); left > 0; left -= max)
                    items.add(stacks[0].copyWithCount(Math.min(left, max)));
            }
            List<FluidStack> fluids = new ArrayList<>();
            for (Content content : recipe.getInputContents(FluidRecipeCapability.CAP)) {
                FluidStack[] stacks = GTIngredients.stacks(FluidRecipeCapability.CAP.of(content.content()));
                if (stacks.length > 0) fluids.add(stacks[0].copy());
            }
            for (MultiblockPartMachine part : hatches.getParts()) {
                if (part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == IO.IN) {
                    for (int i = 0; i < bus.getInventory().getSlots() && !items.isEmpty(); i++) {
                        if (bus.getInventory().getStackInSlot(i).isEmpty()) bus.getInventory().setStackInSlot(i, items.removeFirst());
                    }
                }
                if (part instanceof FluidHatchPartMachine hatch && hatch.tank.handlerIO == IO.IN && hatch.getClass() == FluidHatchPartMachine.class) {
                    for (int i = 0; i < hatch.tank.getTanks() && !fluids.isEmpty(); i++) {
                        if (hatch.tank.getFluidInTank(i).isEmpty()) hatch.tank.setFluidInTank(i, fluids.removeFirst());
                    }
                }
            }
            if (!items.isEmpty() || !fluids.isEmpty()) ServerCheck.LOGGER.info("INFO {} could not take {} {}", name, items, fluids);
        }

        List<String> output(WorkableMultiblockMachine hatches) {
            List<String> out = new ArrayList<>();
            for (MultiblockPartMachine part : hatches.getParts()) {
                if (part instanceof ItemBusPartMachine bus && bus.getInventory().handlerIO == IO.OUT) {
                    for (int i = 0; i < bus.getInventory().getSlots(); i++) {
                        if (!bus.getInventory().getStackInSlot(i).isEmpty()) out.add(bus.getInventory().getStackInSlot(i).toString());
                    }
                }
                if (part instanceof FluidHatchPartMachine hatch && hatch.tank.handlerIO == IO.OUT) {
                    for (int i = 0; i < hatch.tank.getTanks(); i++) {
                        if (!hatch.tank.getFluidInTank(i).isEmpty()) out.add(hatch.tank.getFluidInTank(i).toString());
                    }
                }
            }
            return out;
        }

        /** Why the machine does not take the recipe. */
        String refusal(WorkableMultiblockMachine machine, GTRecipe recipe) {
            StringBuilder parts = new StringBuilder();
            for (MultiblockPartMachine part : machine.getParts()) parts.append(part.getDefinition().getId().getPath())
                    .append(part instanceof EnergyHatchPartMachine energy && energy.isAuxiliary() ? "(aux) " : " ");
            ServerCheck.LOGGER.info("INFO {} parts {} EU {} status {}", name, parts,
                    machine instanceof WorkableElectricMultiblockMachine electric ? RecipeHelper.getRealEUt(recipe) + " of " +
                            electric.getMaxVoltage() : "", machine instanceof LithoMachine litho ? litho.blockedStatus(LithoMode.of(recipe.recipeType)) : "");
            var modifier = machine.getDefinition().getRecipeModifier();
            GTRecipe running = recipe;
            for (var part : modifier instanceof RecipeModifierList list ? list.getModifiers() : new RecipeModifier[] { modifier }) {
                var function = part.getModifier(machine, running);
                running = function.apply(running);
                if (running == null) return "modifier " + part + ": " + function.getFailReason().getString();
            }
            for (Content content : running.getInputContents(FluidRecipeCapability.CAP))
                ServerCheck.LOGGER.info("INFO {} needs {}", name, List.of(GTIngredients.stacks(FluidRecipeCapability.CAP.of(content.content()))));
            for (MultiblockPartMachine part : this.machine.getParts()) {
                if (part instanceof FluidHatchPartMachine hatch) for (int i = 0; i < hatch.tank.getTanks(); i++)
                    if (!hatch.tank.getFluidInTank(i).isEmpty()) ServerCheck.LOGGER.info("INFO {} has {} in {}", name, hatch.tank.getFluidInTank(i), part.getDefinition());
            }
            var match = RecipeHelper.matchRecipe(machine, running);
            var tick = RecipeHelper.matchTickRecipe(machine, running);
            return "match " + match + " tick " + tick + " conditions " + RecipeHelper.checkConditions(running, machine.recipeLogic) +
                    " available " + machine.isRecipeLogicAvailable() + " before " + machine.beforeWorking(running);
        }

        String state(WorkableMultiblockMachine machine) {
            var logic = machine.recipeLogic;
            var reason = logic.getBestFailureReason();
            return logic.getStatus() + " " + logic.getProgress() + "/" + logic.getMaxProgress() + " formed " + machine.isFormed() +
                    (reason == null ? "" : " because " + reason.getString());
        }
    }

    /** Runs the cheapest recipe once. */
    class Workout extends Scenario {

        private GTRecipe recipe;
        private boolean started;

        Workout(MultiblockMachineDefinition definition) {
            super(definition);
            if (name.equals("orbital_lithography_station")) level = overworld.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                    Identifier.parse("ashfall:zephyr_orbit")));
        }

        /** The designs of the Quantum Computer need it (they have {@code ashfall_chip_tier}). */
        @Override
        boolean suits(GTRecipe recipe) {
            // and the forge's hottest recipes the Superheating Element
            return !recipe.data.contains(ChipFoundryMachine.DATA_KEY) &&
                    recipe.data.getIntOr(PlasmaForgeMachine.FORGE_HEAT_KEY, 0) <= PlasmaForgeMachine.BASE_HEAT;
        }

        /** What a player has to see to before the machine runs: blocks of a tier, rotors, computation. */
        private void prepare() {
            switch (name) {
                case "bio_vat" -> {
                    AshfallPatterns.forEach(machine, (pos, info) -> {
                        if (info.getBlockState().is(GTBlocks.CASING_TEMPERED_GLASS.get()))
                            level.setBlock(pos, GTBlocks.FUSION_GLASS.getDefaultState(), Block.UPDATE_ALL);
                    });
                    reform();
                }
                case "evaporation_tower" -> {
                    rotors(machine);
                    auxiliary();
                }
                case "ai_trainer", "advanced_circuit_manufacturer" -> compute(machine);
                default -> {}
            }
        }

        /** One energy hatch pays the machine itself (the screwdriver's switch). */
        private void auxiliary() {
            for (MultiblockPartMachine part : machine.getParts()) {
                if (!(part instanceof EnergyHatchPartMachine energy) || energy.energyContainer.getHandlerIO() != IO.IN) continue;
                energy.setAuxiliary(true);
                break;
            }
            // and another one the recipe, in the place of a casing
            List<BlockPos> places = new ArrayList<>();
            AshfallPatterns.forEach(machine, (pos, info) -> places.add(pos));
            for (BlockPos pos : places) {
                BlockState old = level.getBlockState(pos);
                if (old.isAir() || old.hasBlockEntity()) continue;
                level.setBlock(pos, GTMachines.ENERGY_INPUT_HATCH[GTValues.UIV].get().defaultBlockState(), Block.UPDATE_ALL);
                reform();
                if (machine.isFormed()) return;
                level.setBlock(pos, old, Block.UPDATE_ALL);
            }
            reform();
        }

        /** What takes a machine minutes of warming up, pumping down or filling. */
        private void ready() {
            switch (name) {
                case "dtpf" -> set(machine, "fieldStrength", PlasmaForgeMachine.FIELD_MAX);
                case "sanguinite_hearth_furnace" -> set(machine, "hearthHeat", SanguiniteHearthMachine.HEARTH_TEMP);
                case "particle_accelerator" -> {
                    set(machine, "ringFill", ParticleAcceleratorMachine.RING_FILL_CAPACITY);
                    set(machine, "fieldStrength", ((ParticleAcceleratorMachine) machine).getFieldCapacity());
                }
                case "photolithography_line", "photolithography_scanner" -> {
                    set(machine, "vacuumState", LithoMachine.VACUUM_SEALED);
                    set(machine, "cleanliness", 100.0);
                    if (machine instanceof PhotolithographyScannerMachine scanner)
                        scanner.laserSlot.setStackInSlot(0, new ItemStack(AshfallBlocks.ARF_EXCIMER_LASER.get()));
                    for (MultiblockPartMachine part : machine.getParts()) {
                        if (part instanceof AirConditioningHatchPartMachine air && air.getTier() < GTValues.IV) {
                            level.setBlock(part.getBlockPos(), BuiltInRegistries.BLOCK.getValue(
                                    Identifier.parse("gtceu:iv_air_conditioning_hatch")).defaultBlockState(), Block.UPDATE_ALL);
                            reform();
                            break;
                        } else if (part instanceof AirConditioningHatchPartMachine air)
                            air.tank.setFluidInTank(0, new FluidStack(BuiltInRegistries.FLUID.getValue(Identifier.parse("gtceu:tetrafluoroethane")), 400));
                    }
                }
                case "orbital_lithography_station" -> {
                    set(machine, "startupTicks", OrbitalLithographyMachine.STARTUP_TICKS);
                    Item reticle = recipe == null ? null : OrbitalLithographyMachine.reticleOf(recipe);
                    compute = compute || compute(machine);
                    for (MultiblockPartMachine part : machine.getParts()) {
                        if (part instanceof CoolantHatchPartMachine hatch && hatch.getTier() < GTValues.UV) {
                            level.setBlock(part.getBlockPos(), BuiltInRegistries.BLOCK.getValue(
                                    Identifier.parse("gtceu:uv_coolant_hatch")).defaultBlockState(), Block.UPDATE_ALL);
                            reform();
                            break;
                        } else if (part instanceof CoolantHatchPartMachine hatch) hatch.tank.setFluidInTank(0,
                                new FluidStack(Coolant.values()[Coolant.values().length - 1].fluid(), hatch.tank.getTankCapacity(0)));
                    }
                    if (reticle != null) ((OrbitalLithographyMachine) machine).reticleSlot.setStackInSlot(0, new ItemStack(reticle));
                }
                case "staged_assembly" -> {
                    StagedRecipeLogic logic = (StagedRecipeLogic) machine.recipeLogic;
                    GTRecipe next = logic.hasStagedCraft() ? logic.getStagedSteps().get(logic.getStageIndex()) : StagedRecipes.getSteps(recipe).getFirst();
                    if (!logic.isWorking() && next != null && fed != next) feed(machine, next);
                    fed = logic.isWorking() ? null : next;
                }
                default -> {}
            }
        }

        /** What the machine went through, for a run that fails. */
        private final StringBuilder history = new StringBuilder();
        private String said;
        private GTRecipe fed;
        private boolean compute;

        @Override
        boolean tick() {
            care();
            age++;
            if (age == 1) prepare();
            if (age > 2) ready();
            if (age == 2) {
                recipe = cheapest(machine);
                if (recipe == null) {
                    ServerCheck.LOGGER.info("INFO {} has no recipe whose conditions are met here: {}", name, level.getServer().getRecipeManager().getRecipes().stream()
                            .filter(holder -> holder.value() instanceof GTRecipe other && List.of(machine.getRecipeTypes()).contains(other.recipeType))
                            .flatMap(holder -> ((GTRecipe) holder.value()).conditions.stream()).map(condition -> condition.getClass().getSimpleName())
                            .collect(java.util.stream.Collectors.groupingBy(type -> type, java.util.stream.Collectors.counting())));
                    return true;
                }
                for (int i = 0; i < machine.getRecipeTypes().length && machine.getRecipeType() != recipe.recipeType; i++) machine.cycleActiveRecipeType();
                if (!name.equals("staged_assembly")) feed(machine, recipe);
            }
            if (age < 4) return false;
            if (hold) return false;
            if (machine.recipeLogic.isWorking()) {
                started = true;
                machine.recipeLogic.setProgress(Math.max(machine.recipeLogic.getProgress(), machine.recipeLogic.getMaxProgress() - 2));
            }
            List<String> made = output(machine);
            String now = machine.isFormed() + " " + state(machine);
            if (!now.equals(said)) history.append(age).append(": ").append(now).append("; ");
            said = now;
            if (made.isEmpty() && age < 120) {
                // a run of chances alone may bring nothing: again
                if (age % 10 == 0 && machine.recipeLogic.isIdle() && allChances(recipe)) feed(machine, recipe);
                return false;
            }
            boolean ok = !made.isEmpty() || recipe.outputs.isEmpty() && (started || !RecipeHelper.matchRecipe(machine, recipe).isSuccess());
            ServerCheck.check("runs " + name, ok, recipe.id + " -> " + made + " " + (started ? "" : "(not seen working) ") + state(machine) + (ok ? "" : " " + history + refusal(machine, recipe)));
            return true;
        }
    }

    /** The Space Elevator: a Mining Module in one of its slots flies an expedition with what lies in the tower's hatches. */
    class Tower extends Scenario {

        private SpaceModuleMachine module;
        private List<String> brings;
        private GTRecipe recipe;

        Tower(MultiblockMachineDefinition definition) {
            super(definition);
        }

        @Override
        boolean tick() {
            care();
            age++;
            SpaceElevatorMachine tower = (SpaceElevatorMachine) machine;
            if (age == 2) {
                compute(tower);
                AshfallPatterns.forEach(tower, (pos, info) -> {
                    if (module == null && MetaMachine.getMachine(level, pos) instanceof SpaceModuleMachine found) module = found;
                });
                ServerCheck.check("tower has modules", module != null, tower.getModules() + " modules, motors " + tower.getMotorTier());
                if (module == null) return true;
                module.checkAndFormStructure();
                reform();
                recipe = cheapest(module, tower);
                ServerCheck.check("module has a recipe", recipe != null, module.getDefinition());
                if (recipe == null) return true;
                feed(tower, recipe);
            }
            if (age < 2) return false;
            // the other modules are after the same hydrogen: the one that flies
            AshfallPatterns.forEach(tower, (pos, info) -> {
                if (MetaMachine.getMachine(level, pos) instanceof SpaceModuleMachine found && found.recipeLogic.isWorking()) module = found;
            });
            if (module.recipeLogic.isWorking())
                module.recipeLogic.setProgress(Math.max(module.recipeLogic.getProgress(), module.recipeLogic.getMaxProgress() - 2));
            if (module.recipeLogic.getLastRecipe() != null && !module.recipeLogic.getLastRecipe().outputs.isEmpty())
                brings = module.recipeLogic.getLastRecipe().getOutputContents(ItemRecipeCapability.CAP).stream()
                        .map(content -> GTIngredients.stacks(ItemRecipeCapability.CAP.of(content.content()))[0].toString()).toList();
            List<String> made = output(tower);
            made.addAll(output(module));
            if (made.isEmpty() && age < 300) return false;
            if (made.isEmpty()) ServerCheck.LOGGER.info("INFO {}", refusal(module, recipe));
            ServerCheck.check("runs space_mining_module", !made.isEmpty(), recipe.id + " -> " + made + " " + state(module) + " voiding " + module.getVoidingMode() + " tower parts " + tower.getParts().stream().map(part -> part.getDefinition().getId().getPath()).toList() + " sky " +
                    tower.isSkyClear() + " expeditions " + module.getExpeditions() + " EU " + module.getAvailableEUt() + " status " + module.getStatus() + " brings " + brings);
            return true;
        }
    }

    /** The Distillation Facility: three towers with rotors, one of them makes oxygen and nitrogen of liquid air. */
    class Facility extends Scenario {

        Facility(MultiblockMachineDefinition definition) {
            super(definition);
        }

        @Override
        boolean tick() {
            care();
            age++;
            DistillationFacilityMachine facility = (DistillationFacilityMachine) machine;
            if (age == 2) {
                for (DistillationModuleMachine tower : facility.modules(false)) tower.checkAndFormStructure();
                ServerCheck.check("facility has three formed towers", facility.modules(true).size() == 3, facility.modules(false).size());
                int holders = rotors(facility);
                ServerCheck.check("facility has three rotor holders", holders == 3, holders);
            }
            if (age == 30) {
                GTRecipe recipe = null;
                for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
                    if (holder.id().identifier().toString().equals("gtceu:distillation_tower/distill_liquid_air")) recipe = (GTRecipe) holder.value();
                }
                ServerCheck.check("liquid air recipe", recipe != null, "");
                if (recipe == null) return true;
                feed(facility, recipe);
                DistillationModuleMachine tower = facility.modules(true).getFirst();
                tower.setVoidingMode(com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode.VOID_ITEMS);
                ServerCheck.check("tower takes the recipe lock", tower.pinTo(recipe), tower.lockedName() == null ? "none" : tower.lockedName().getString());
            }
            if (age < 32) return false;
            for (DistillationModuleMachine tower : facility.modules(true)) {
                if (tower.recipeLogic.isWorking()) tower.recipeLogic.setProgress(Math.max(tower.recipeLogic.getProgress(), tower.recipeLogic.getMaxProgress() - 2));
            }
            List<String> made = output(facility);
            if (made.isEmpty() && age < 200) return false;
            StringBuilder towers = new StringBuilder();
            for (DistillationModuleMachine tower : facility.modules(true)) towers.append(state(tower)).append("; ");
            ServerCheck.check("facility distils liquid air", made.size() >= 2, made + " " + towers);
            return true;
        }
    }
}
