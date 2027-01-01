package com.ashfall.core.machine;

import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.console.ConsoleWidget;
import com.ashfall.core.registry.AshfallBlocks;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;

import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * The Photolithography Scanner (Mk2, 80 and 65 nm; structure and recipes in KubeJS): the versioned line machine with
 * {@link PhotolithographyLineMachine#MK2}, plus
 * <ul>
 * <li>its ArF excimer laser in a slot of its screen ({@link #laserSlot}, a recipe input like the orbital station's EUV
 * slot: the 80 and 65 nm prints keep an ArF Excimer Laser, not consumed; it may also sit in an input bus), no longer a
 * block of the structure;</li>
 * <li>its own screen: {@link com.ashfall.core.machine.console.ScannerConsoleWidget}, shared with the line (the laser slot is its own part of it).</li>
 * </ul>
 */
public class PhotolithographyScannerMachine extends PhotolithographyLineMachine {

    /** The ArF excimer laser the 80 and 65 nm prints keep (not consumed). */
    public static final Identifier ARF_LASER = AshfallBlocks.ARF_EXCIMER_LASER.getId();

    /**
     * The laser slot of the scanner's screen: a recipe input (GT reads the controller's own handlers). No pipe access
     * (capability IO NONE), which also makes the handler itself refuse inserts: the screen's slot works on its
     * {@code storage}.
     */
    @SaveField
    public final NotifiableItemStackHandler laserSlot;

    public PhotolithographyScannerMachine(BlockEntityCreationInfo holder) {
        super(holder, MK2);
        laserSlot = attachTrait(new NotifiableItemStackHandler(1, IO.IN, IO.NONE)
                .setFilter(PhotolithographyScannerMachine::isLaser));
    }

    public static boolean isLaser(ItemStack stack) {
        return !stack.isEmpty() && ARF_LASER.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /** Whether the laser is in its slot (the screen and the status; an input bus would do for the prints too). */
    public boolean hasLaser() {
        return !laserSlot.getStackInSlot(0).isEmpty();
    }

    /** No laser, no light: NO LASER before anything else the mode lacks. */
    @Override
    public int blockedStatus(LithoMode mode) {
        if (!hasLaser()) return ConsoleWidget.STATUS_NO_LIGHT;
        return super.blockedStatus(mode);
    }
}
