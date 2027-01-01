package com.ashfall.core.machine.part;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;

import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Coolant Hatch: a fluid input hatch that only takes the supercooled fluids (gtceu:supercooled_*, made in the
 * Supercooling Cryostat). The machines that need cooling (Particle Accelerator, Orbital Lithography Station)
 * take their fluids only through these ({@link #COOLANT_INPUT}); the Space Elevator has them for
 * its coolant; in other multiblocks it works as a filtered input hatch.
 */
public class CoolantHatchPartMachine extends FluidHatchPartMachine {

    /** Registered by the hatch definitions (KubeJS), required by the cooled multiblocks' patterns. */
    public static final PartAbility COOLANT_INPUT = new PartAbility("ashfall_coolant_input");
    /** Tank size at LuV; doubles per tier like GT's hatches (see {@link FluidHatchPartMachine#getTankCapacity}). */
    public static final int INITIAL_CAPACITY = 1000;

    public CoolantHatchPartMachine(BlockEntityCreationInfo holder, int tier) {
        super(holder, tier, IO.IN, INITIAL_CAPACITY, 1);
    }

    @Override
    protected NotifiableFluidTank createTank(int initialCapacity, int slots) {
        return super.createTank(initialCapacity, slots).setFilter(this::accepts);
    }

    /** A coolant hatch feeds recipes only: no Auxiliary mode. */
    @Override
    protected boolean supportsAuxiliary() {
        return false;
    }

    /** Supercooled fluids only. */
    private boolean accepts(FluidStack stack) {
        return isCoolant(stack);
    }

    /** gtceu:supercooled_&lt;anything&gt;. */
    public static boolean isCoolant(FluidStack stack) {
        if (stack.isEmpty()) return false;
        Identifier id = BuiltInRegistries.FLUID.getKey(stack.getFluid());
        return id != null && id.getNamespace().equals("gtceu") && id.getPath().startsWith("supercooled_");
    }
}
