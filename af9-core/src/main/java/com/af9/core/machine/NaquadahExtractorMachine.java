package com.af9.core.machine;

import com.af9.core.machine.console.ConsoleWidget;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;

import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Naquadah Extractor (structure in startup/machines/NaquadahExtractor, recipes in recipes/gen/GenNaquadahExtractor):
 * Nether Star Shards and hydrogen in, naquadah out. The console is the generic process console: status, power against
 * the running recipe, what is being made, and three readouts that name what the machine still lacks (shards and
 * hydrogen in the hatches against what one run takes). IV: 7,680 EU/t.
 */
public class NaquadahExtractorMachine extends ProcessMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            NaquadahExtractorMachine.class, ProcessMachine.MANAGED_FIELD_HOLDER);

    /** What one run takes: the recipe in GenNaquadahExtractor (2 Nether Star Shards, 4,000 mB hydrogen), 7,680 EU/t. */
    public static final int SHARDS_PER_RUN = 2;
    public static final int HYDROGEN_PER_RUN = 4000;
    public static final long MIN_EUT = GTValues.VA[GTValues.IV];
    public static final int STATUS_NO_SHARDS = ConsoleWidget.STATUS_NO_SHARDS;
    private static final ResourceLocation SHARD = new ResourceLocation("af9", "nether_star_shard");
    private static final ResourceLocation HYDROGEN = new ResourceLocation("gtceu", "hydrogen");
    private static final int COLOR = 0xFFB49AFF;

    public NaquadahExtractorMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public String titleKey() {
        return "af9.naquadah_extractor.console.title";
    }

    @Override
    public int modeColor(int index) {
        return COLOR;
    }

    @Override
    public long minimumEUt() {
        return MIN_EUT;
    }

    //////////////////////////////////////
    // ******** What is inside ********//
    //////////////////////////////////////

    /** Nether Star Shards in the item buses. */
    public long getShards() {
        if (!isFormed()) return 0;
        long count = 0;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.IN, ItemRecipeCapability.CAP)) {
            if (handler instanceof IItemHandler items) {
                for (int i = 0; i < items.getSlots(); i++) {
                    ItemStack stack = items.getStackInSlot(i);
                    if (!stack.isEmpty() && SHARD.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                        count += stack.getCount();
                    }
                }
            }
        }
        return count;
    }

    /** mB of hydrogen in the fluid hatches. */
    public long getHydrogen() {
        if (!isFormed()) return 0;
        long amount = 0;
        for (IRecipeHandler<?> handler : getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP)) {
            if (handler instanceof IFluidHandler fluids) {
                for (int i = 0; i < fluids.getTanks(); i++) {
                    FluidStack stack = fluids.getFluidInTank(i);
                    if (!stack.isEmpty() && HYDROGEN.equals(ForgeRegistries.FLUIDS.getKey(stack.getFluid()))) {
                        amount += stack.getAmount();
                    }
                }
            }
        }
        return amount;
    }

    /** The console's status: what the generic one says, and while idle the first input the machine lacks. */
    @Override
    public int getStatus() {
        int status = super.getStatus();
        if (status == ConsoleWidget.STATUS_IDLE || status == ConsoleWidget.STATUS_NO_POWER) {
            if (getShards() < SHARDS_PER_RUN) return STATUS_NO_SHARDS;
            if (getHydrogen() < HYDROGEN_PER_RUN) return ConsoleWidget.STATUS_NO_FUEL;
        }
        return status;
    }

    @Override
    public int consoleLines() {
        return 4;
    }

    @Override
    public List<Component> infoLines() {
        List<Component> lines = new ArrayList<>();
        long shards = getShards();
        long hydrogen = getHydrogen();
        lines.add(Component.translatable("af9.naquadah_extractor.console.shards", shards, SHARDS_PER_RUN));
        lines.add(Component.translatable("af9.naquadah_extractor.console.hydrogen", ConsoleWidget.compact(hydrogen),
                ConsoleWidget.compact(HYDROGEN_PER_RUN)));
        if (shards < SHARDS_PER_RUN) {
            lines.add(Component.translatable("af9.naquadah_extractor.console.need_shards", SHARDS_PER_RUN - shards));
        } else if (hydrogen < HYDROGEN_PER_RUN) {
            lines.add(Component.translatable("af9.naquadah_extractor.console.need_hydrogen",
                    ConsoleWidget.compact(HYDROGEN_PER_RUN - hydrogen)));
        } else {
            lines.add(Component.translatable("af9.naquadah_extractor.console.ready"));
        }
        lines.add(Component.translatable("af9.naquadah_extractor.console.gate", ConsoleWidget.compact(MIN_EUT)));
        return lines;
    }
}
