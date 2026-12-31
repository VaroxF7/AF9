package com.gregtechceu.gtceu.common.machine.multiblock.part;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IAuxiliaryPowerPart;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredIOPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeHandlerList;
import com.gregtechceu.gtceu.api.sync_system.annotations.RerenderOnChanged;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.common.machine.trait.EnvironmentalExplosionTrait;
import com.gregtechceu.gtceu.utils.ExtendedUseOnContext;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;

import lombok.Getter;

import java.util.List;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class EnergyHatchPartMachine extends TieredIOPartMachine implements IAuxiliaryPowerPart {

    /** The colour of a hatch in Auxiliary mode, in place of its tier's. */
    private static final int AUXILIARY_COLOR = 0x2F7BFF;

    @SaveField
    public final NotifiableEnergyContainer energyContainer;
    @Getter
    protected int amperage;
    /**
     * Primary (false) feeds the recipes of the machine the hatch is in. Auxiliary feeds the machine's own needs and no
     * recipe draws on it. Switched with a screwdriver.
     */
    @Getter
    @SaveField
    @SyncToClient
    @RerenderOnChanged
    protected boolean auxiliary;

    public EnergyHatchPartMachine(BlockEntityCreationInfo info, int tier, IO io, int amperage) {
        super(info, tier, io);
        this.amperage = amperage;
        this.energyContainer = attachTrait(createEnergyContainer());
        attachTrait(new EnvironmentalExplosionTrait(tier, tier * 10, () -> energyContainer.getEnergyStored() > 0));
    }

    //////////////////////////////////////
    // ***** Initialization ******//
    //////////////////////////////////////

    protected NotifiableEnergyContainer createEnergyContainer() {
        NotifiableEnergyContainer container;
        if (io == IO.OUT) {
            container = NotifiableEnergyContainer.emitterContainer(GTValues.V[tier] * 64L * amperage,
                    GTValues.V[tier], amperage);
            container.setSideOutputCondition(s -> s == getFrontFacing() && isWorkingEnabled());
            container.setCapabilityValidator(s -> s == null || s == getFrontFacing());
        } else {
            container = NotifiableEnergyContainer.receiverContainer(GTValues.V[tier] * 16L * amperage,
                    GTValues.V[tier], amperage);
            container.setSideInputCondition(s -> s == getFrontFacing() && isWorkingEnabled());
            container.setCapabilityValidator(s -> s == null || s == getFrontFacing());
        }
        return container;
    }

    @Override
    public void onLoad() {
        super.onLoad();
    }

    //////////////////////////////////////
    // ******* Auxiliary ********//
    //////////////////////////////////////

    public void setAuxiliary(boolean auxiliary) {
        if (this.auxiliary == auxiliary) return;
        this.auxiliary = auxiliary;
        syncDataHolder.markClientSyncFieldDirty("auxiliary");
        if (isRemote()) return;
        for (var controller : List.copyOf(getControllers())) {
            if (controller instanceof WorkableMultiblockMachine workable) workable.rebuildRecipeHandlers();
        }
    }

    @Override
    public boolean isAuxiliaryInput() {
        return auxiliary && io == IO.IN;
    }

    @Override
    public NotifiableEnergyContainer getAuxiliaryContainer() {
        return energyContainer;
    }

    /** The recipes do not see an auxiliary hatch. */
    @Override
    public List<RecipeHandlerList> getRecipeHandlers() {
        return isAuxiliaryInput() ? List.of() : super.getRecipeHandlers();
    }

    @Override
    protected InteractionResult onScrewdriverClick(ExtendedUseOnContext context) {
        if (io != IO.IN || context.getPlayer().isShiftKeyDown()) return super.onScrewdriverClick(context);
        if (!isRemote()) {
            setAuxiliary(!auxiliary);
            context.getPlayer().sendOverlayMessage(Component.translatable(auxiliary ?
                    "gui.gtceu.power.hatch_auxiliary" : "gui.gtceu.power.hatch_primary"));
        }
        return InteractionResult.SUCCESS;
    }

    //////////////////////////////////////
    // ********** Misc **********//
    //////////////////////////////////////

    @Override
    public int tintColor(int index) {
        if (index == 2) {
            return isAuxiliaryInput() ? AUXILIARY_COLOR : GTValues.VC[getTier()];
        }
        return super.tintColor(index);
    }

    public static long getHatchEnergyCapacity(int tier, int amperage) {
        return GTValues.V[tier] * 64L * amperage;
    }
}
