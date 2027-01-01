package com.ashfall.core.startup.machines;

import com.ashfall.core.machine.part.AirConditioningHatchPartMachine;
import com.ashfall.core.startup.AshfallMachines;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;

import net.minecraft.network.chat.Component;

/**
 * Air Conditioning Hatch: the cooling of the Photolithography Line and Scanner. Behaviour:
 * {@link AirConditioningHatchPartMachine} (LithoMachine: cooling units, gate and break factor). Recipes:
 * recipes/gen (litho_process). Spec: docs/semiconductor-factory.md §18
 *
 * <p>The two machines are built as clean rooms, so they cool with air. A print puts 1 (350 nm) to 16 (65 nm) cooling
 * units (CU) of heat into the chamber; the hatches of the structure have to carry it away. A hatch is worth 1 CU at MV
 * and doubles per tier (HV 2, EV 4, IV 8), two fit. Every doubling above the load makes prints 10% faster and breaks
 * 20% fewer wafers. The warm air leaves from the hatch's front (the hook for the Temperature Update).
 */
public final class AirConditioning {

    private AirConditioning() {}

    public static void register() {
        AshfallMachines.tiered("air_conditioning_hatch", new int[] { GTValues.MV, GTValues.HV, GTValues.EV, GTValues.IV },
                (holder, tier) -> new AirConditioningHatchPartMachine(holder, tier), (tier, builder) -> builder
                        .lang(GTValues.VN[tier] + " Air Conditioning Hatch")
                        .rotationState(RotationState.ALL)
                        .abilities(AirConditioningHatchPartMachine.AIR_CONDITIONING)
                        // GT's overlayTieredHullModel(String) sets this, the Identifier version we need does not:
                        // without it the hatch never knows it is formed and keeps its tier hull instead of taking the
                        // casing's texture
                        .modelProperty(GTMachineModelProperties.IS_FORMED, false)
                        .overlayTieredHullModel(AshfallMachines.rl("ashfall:block/machine/part/air_conditioning"))
                        .tooltips(Component.translatable("ashfall.air_conditioning_hatch.tooltip.0"),
                                Component.translatable("ashfall.air_conditioning_hatch.tooltip.1"),
                                Component.translatable("ashfall.air_conditioning_hatch.tooltip.2"),
                                Component.translatable("ashfall.air_conditioning_hatch.tooltip.3")));
    }
}
