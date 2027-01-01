package com.ashfall.core.machine.part;

import com.gregtechceu.gtceu.common.machine.trait.ProgrammableCircuitSlotTrait;
import com.ashfall.core.machine.WidgetPage;
import com.ashfall.core.ui.GuiTextures;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.ashfall.core.ui.SlotWidget;
import com.ashfall.core.ui.TankWidget;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;

import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

/**
 * Precision Fabricator Input Port and Output Port: the only hatches of the High Temperature Precision Fabricator,
 * in place of its item buses and fluid hatches. One class, two faces.
 * <p>
 * The <b>input port</b> is an input hatch and an input bus in one block: nine fluid tanks (the 3 x 3 grid), three
 * item slots, one slot for the non-consumable the run keeps (the holder rod), and a ghost programmed circuit (the
 * circuit button of the screen, no item needed). The <b>output port</b> has the one item slot the boule comes out in.
 * The recipes work on them like on any hatch and bus.
 */
public class PrecisionPortPartMachine extends TieredPartMachine implements WidgetPage {

    /** Registered by the definitions (KubeJS), required by the fabricator's pattern. */
    public static final PartAbility INPUT = new PartAbility("ashfall_precision_input");
    public static final PartAbility OUTPUT = new PartAbility("ashfall_precision_output");

    public static final int FLUID_TANKS = 9, ITEM_SLOTS = 3;
    /** A tank holds this many millibuckets: the one (MV) port has to take the biggest boule's polysilicon, 73,728 mB. */
    public static final int TANK_CAPACITY = 80_000;

    public final IO io;
    @SaveField
    public final NotifiableItemStackHandler items, nonConsumable;
    @SaveField
    public final NotifiableFluidTank tanks;
    /** The ghost circuit: the button beside the screen, like the Void Miner's. */
    @SaveField
    public final ProgrammableCircuitSlotTrait circuit;

    public PrecisionPortPartMachine(BlockEntityCreationInfo holder, int tier, IO io) {
        super(holder, tier);
        this.io = io;
        boolean in = io == IO.IN;
        items = attachTrait(new NotifiableItemStackHandler(in ? ITEM_SLOTS : 1, io, io));
        // the output port has only its one slot: the rest are one-slot placeholders no recipe or pipe reaches (IO.NONE)
        nonConsumable = attachTrait(new NotifiableItemStackHandler(1, in ? IO.IN : IO.NONE, in ? IO.IN : IO.NONE));
        circuit = attachTrait(new ProgrammableCircuitSlotTrait());
        circuit.setEnabled(in);
        tanks = attachTrait(new NotifiableFluidTank(in ? FLUID_TANKS : 1, TANK_CAPACITY, in ? IO.IN : IO.NONE,
                in ? IO.IN : IO.NONE));
    }

    //////////////////////////////////////
    // *********** Screen ***********//
    //////////////////////////////////////

    @Override
    public Widget createUIWidget() {
        if (io != IO.IN) {
            WidgetGroup group = new WidgetGroup(0, 0, 34, 34);
            WidgetGroup container = new WidgetGroup(4, 4, 26, 26);
            container.addWidget(new SlotWidget(items.storage, 0, 4, 4, true, false)
                    .setBackgroundTexture(GuiTextures.SLOT));
            container.setBackground(GuiTextures.BACKGROUND_INVERSE);
            group.addWidget(container);
            return group;
        }
        // items on top (three inputs, then the non-consumable one), the fluids in a 3 x 3 grid under them
        WidgetGroup group = new WidgetGroup(0, 0, 18 * 4 + 16, 18 * 4 + 16 + 4);
        WidgetGroup container = new WidgetGroup(4, 4, 18 * 4 + 8, 18 * 4 + 8 + 4);
        for (int i = 0; i < ITEM_SLOTS; i++) {
            container.addWidget(new SlotWidget(items.storage, i, 4 + i * 18, 4, true, true)
                    .setBackgroundTexture(GuiTextures.SLOT));
        }
        container.addWidget(new SlotWidget(nonConsumable.storage, 0, 4 + 3 * 18 + 4, 4, true, true)
                .setBackgroundTexture(GuiTextures.SLOT));
        for (int i = 0; i < FLUID_TANKS; i++) {
            container.addWidget(new TankWidget(tanks.getStorages()[i], 4 + (i % 3) * 18, 4 + 22 + (i / 3) * 18,
                    true, true).setBackground(GuiTextures.FLUID_SLOT));
        }
        container.setBackground(GuiTextures.BACKGROUND_INVERSE);
        group.addWidget(container);
        return group;
    }
}
