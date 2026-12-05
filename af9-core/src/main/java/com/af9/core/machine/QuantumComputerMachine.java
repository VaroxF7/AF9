package com.af9.core.machine;

import com.af9.core.dynamic.BlueprintData;
import com.af9.core.dynamic.DynMath;
import com.af9.core.dynamic.ModelData;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.IMachineLife;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.modifier.ModifierFunction;
import com.gregtechceu.gtceu.api.recipe.modifier.RecipeModifier;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;

import com.lowdragmc.lowdraglib.gui.widget.ImageWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Quantum Computer (docs/dynamic-recipes.md section 8): runs the model of the card in its slot and hands out tokens. Its token
 * throughput is {@link DynMath#tokensPerSecond} of the energy hatches' tier (ZPM 100 tokens/s, doubling each tier above). A formed
 * Quantum Computer within {@link #LINK_RANGE} blocks of an Assembly Line gives that line a time and fluid discount by the model's score
 * ({@link #DISCOUNT}); every running line reserves the tokens its recipe needs, and a line that gets fewer than it needs gets a
 * proportionally smaller discount (it is never failed for lack of tokens).
 * <p>
 * The link is by distance for now (a QC link hatch part is the doc's later refinement).
 */
public class QuantumComputerMachine extends WorkableElectricMultiblockMachine implements IMachineLife {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(QuantumComputerMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);

    /** How far (blocks) a host may be from the computer to use it. */
    public static final int LINK_RANGE = 24;
    /** Limits so a stack of discounts can never make a recipe free (docs section 7). */
    public static final double MIN_TIME_FACTOR = DynMath.MIN_TIME_FACTOR, MIN_FLUID_FACTOR = DynMath.MIN_FLUID_FACTOR;

    private static final List<QuantumComputerMachine> FORMED = new CopyOnWriteArrayList<>();

    /** Tokens per second reserved by the hosts that run: host position to the reservation. */
    private final Map<BlockPos, Reservation> reservations = new HashMap<>();

    @Persisted
    public final NotifiableItemStackHandler cardSlot;

    @Persisted
    public final NotifiableItemStackHandler blueprintSlot;

    public QuantumComputerMachine(IMachineBlockEntity holder) {
        super(holder);
        blueprintSlot = new NotifiableItemStackHandler(this, 1, IO.IN, IO.NONE).setFilter(s -> {
            var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem());
            return !s.isEmpty() && key != null && "af9".equals(key.getNamespace()) && key.getPath().startsWith("blueprint_") &&
                    !key.getPath().equals("blueprint_blank");
        });
        cardSlot = new NotifiableItemStackHandler(this, 1, IO.IN, IO.NONE).setFilter(s -> !s.isEmpty() &&
                net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(s.getItem()).toString().equals("af9:ai_model_card"));
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public void onMachineRemoved() {
        clearInventory(cardSlot.storage);
        clearInventory(blueprintSlot.storage);
    }

    /** The blueprint family a host runs ({@link BlueprintData#KINDS}), null for a machine no blueprint applies to. */
    public static String kindOf(WorkableMultiblockMachine host) {
        var def = host.getDefinition();
        if (def == GTMultiMachines.ASSEMBLY_LINE) return "assembly";
        if (def == GTMultiMachines.LARGE_CHEMICAL_REACTOR) return "chemical";
        if (def == GTMultiMachines.ELECTRIC_BLAST_FURNACE || def == GTMultiMachines.MULTI_SMELTER) return "smelting";
        if (def == GTMultiMachines.CRACKER || def == GTMultiMachines.VACUUM_FREEZER) return "fluid";
        return null;
    }

    /** The blueprint in the slot when it is of the host's family and the host's tier reaches the blueprint's; else null. */
    public CompoundTag blueprintFor(WorkableMultiblockMachine host) {
        CompoundTag t = BlueprintData.of(blueprintSlot.storage.getStackInSlot(0));
        String kind = kindOf(host);
        if (t == null || kind == null || !kind.equals(BlueprintData.kind(t))) return null;
        int hostTier = host instanceof WorkableElectricMultiblockMachine e ? e.getTier() : 0;
        return hostTier >= BlueprintData.tier(t) ? t : null;
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        if (!FORMED.contains(this)) FORMED.add(this);
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        FORMED.remove(this);
        reservations.clear();
    }

    @Override
    public void onUnload() {
        super.onUnload();
        FORMED.remove(this);
    }

    /** The GT tier of the energy hatches (casing tier), -1 without one. */
    public int tier() {
        return energyContainer == null ? -1 : DynMath.tierOfVoltage(energyContainer.getInputVoltage());
    }

    /** Max tokens per second now: 0 below ZPM. */
    public long tokensPerSecond() {
        return DynMath.tokensPerSecond(tier());
    }

    /** The score of the model in the card slot, 0 without a trained card. */
    public int score() {
        ItemStack card = cardSlot.storage.getStackInSlot(0);
        return card.isEmpty() ? 0 : ModelData.score(card);
    }

    private record Reservation(WeakReference<WorkableMultiblockMachine> host, double tokens) {}

    /** Tokens per second reserved by the hosts that are running now (and are not {@code except}). */
    public double usedTokens(WorkableMultiblockMachine except) {
        double used = 0;
        var it = reservations.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            WorkableMultiblockMachine host = e.getValue().host().get();
            if (host == null || !host.isFormed() || !host.getRecipeLogic().isWorking()) {
                it.remove();
                continue;
            }
            if (host != except) used += e.getValue().tokens();
        }
        return used;
    }

    public double freeTokens(WorkableMultiblockMachine host) {
        return Math.max(0, tokensPerSecond() - usedTokens(host));
    }

    public void reserve(WorkableMultiblockMachine host, double tokens) {
        reservations.put(host.getPos(), new Reservation(new WeakReference<>(host), tokens));
    }

    /** A formed, powered Quantum Computer with a trained model within range of the host; the one with the most free tokens. */
    public static QuantumComputerMachine find(WorkableMultiblockMachine host) {
        Level level = host.getLevel();
        if (level == null) return null;
        QuantumComputerMachine best = null;
        double bestFree = 0;
        for (QuantumComputerMachine qc : FORMED) {
            if (qc.getLevel() != level || !qc.isFormed() || qc.score() <= 0) continue;
            if (qc.getPos().distSqr(host.getPos()) > (double) LINK_RANGE * LINK_RANGE) continue;
            double free = qc.freeTokens(host);
            if (best == null || free > bestFree) {
                best = qc;
                bestFree = free;
            }
        }
        return best;
    }

    /** Token demand of a recipe, tokens per second: 5 * (tier - EV + 1) from EV up, 5 below (docs section 8). */
    public static double demand(GTRecipe recipe) {
        long eut = RecipeHelper.getRealEUt(recipe).getTotalEU();
        int tier = DynMath.tierOfVoltage(Math.max(1, eut));
        return 5.0 * Math.max(1, tier - DynMath.EV + 1);
    }

    /**
     * The Assembly Line's discount from a linked Quantum Computer: time by {@link DynMath#qcTimeFactor}, fluids by
     * {@link DynMath#qcFluidFactor}, both scaled by how much of the recipe's token demand the computer can give.
     */
    public static final RecipeModifier DISCOUNT = (machine, recipe) -> {
        if (!(machine instanceof WorkableMultiblockMachine host)) return ModifierFunction.IDENTITY;
        QuantumComputerMachine qc = find(host);
        if (qc == null) return ModifierFunction.IDENTITY;
        double need = demand(recipe), free = qc.freeTokens(host);
        if (free <= 0) return ModifierFunction.IDENTITY;
        double fill = Math.min(1.0, free / need);
        int score = qc.score();
        double time = DynMath.qcTimeFactor(score, fill);
        double fluid = DynMath.qcFluidFactor(score, fill);
        // the blueprint of the machine's family, improved in the AI Matrix, adds its own (docs section 7)
        CompoundTag bp = qc.blueprintFor(host);
        if (bp != null) {
            int hostTier = host instanceof WorkableElectricMultiblockMachine e ? e.getTier() : 0;
            int q = DynMath.effectiveQuality(BlueprintData.quality(bp), BlueprintData.tier(bp), hostTier);
            time *= DynMath.blueprintTimeFactor(q, BlueprintData.affinity(bp, 0));
            fluid *= DynMath.blueprintFluidFactor(q, BlueprintData.affinity(bp, 1));
        }
        double timeFactor = Math.max(MIN_TIME_FACTOR, time);
        double fluidFactor = Math.max(MIN_FLUID_FACTOR, fluid);
        qc.reserve(host, Math.min(need, free));
        // the builder's input modifier scales every input; only the fluids are discounted, so the recipe is copied by hand
        return modified -> {
            GTRecipe discounted = modified.copy();
            discounted.duration = Math.max(1, (int) Math.round(discounted.duration * timeFactor));
            List<Content> fluids = discounted.inputs.getOrDefault(FluidRecipeCapability.CAP, List.of());
            if (!fluids.isEmpty()) {
                List<Content> scaled = new ArrayList<>();
                for (Content content : fluids) {
                    scaled.add(content.copy(FluidRecipeCapability.CAP, ContentModifier.multiplier(fluidFactor)));
                }
                discounted.inputs.put(FluidRecipeCapability.CAP, scaled);
            }
            return discounted;
        };
    };

    //////////////////////////////////////
    // ********* The screen ********//
    //////////////////////////////////////

    @Override
    public Widget createUIWidget() {
        Widget screen = super.createUIWidget();
        if (screen instanceof WidgetGroup group) {
            int px = group.getSize().width + 4, py = group.getSize().height - 90;
            group.addWidget(new ImageWidget(px, py, 120, 88, GuiTextures.BACKGROUND));
            group.addWidget(new LabelWidget(px + 6, py + 5, "af9.quantum_computer.title"));
            group.addWidget(new LabelWidget(px + 6, py + 18, "af9.quantum_computer.model"));
            group.addWidget(new SlotWidget(cardSlot.storage, 0, px + 6, py + 28, true, true)
                    .setBackgroundTexture(GuiTextures.SLOT)
                    .setHoverTooltips(Component.translatable("af9.quantum_computer.card_tooltip")));
            group.addWidget(new LabelWidget(px + 6, py + 66, () -> {
                int s = score();
                return s <= 0 ? Component.translatable("af9.quantum_computer.no_model").getString() :
                        Component.translatable("af9.quantum_computer.score", s).getString();
            }));
            group.addWidget(new LabelWidget(px + 66, py + 18, "af9.quantum_computer.blueprint"));
            group.addWidget(new SlotWidget(blueprintSlot.storage, 0, px + 66, py + 28, true, true)
                    .setBackgroundTexture(GuiTextures.SLOT)
                    .setHoverTooltips(Component.translatable("af9.quantum_computer.blueprint_tooltip")));
            group.addWidget(new LabelWidget(px + 6, py + 52, () -> Component.translatable("af9.quantum_computer.tokens",
                    tokensPerSecond()).getString()));
        }
        return screen;
    }
}
