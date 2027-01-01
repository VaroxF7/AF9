package com.ashfall.core.compat.jade;

import com.ashfall.core.machine.DtpfModuleMachine;
import com.ashfall.core.machine.PlasmaForgeMachine;
import com.ashfall.core.machine.console.ConsoleWidget;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import org.jetbrains.annotations.Nullable;
import snownee.jade.api.ITooltip;

import java.util.Locale;

/**
 * The Jade tooltip of the Dimensionally Transcendent Plasma Forge: under the status line (the provider writes it) the
 * field, the forge and its modules in sections, a value on each line.
 */
public final class DtpfJade {

    private static final int GOOD = 0xFF4ADE80, WARN = 0xFFFBBF24, BAD = 0xFFEF4444;

    private DtpfJade() {}

    /** What the client needs, from the machine (server). */
    public static void write(CompoundTag tag, PlasmaForgeMachine forge) {
        tag.putInt("fieldMb", forge.getFieldStrength());
        tag.putInt("fieldState", forge.getFieldState());
        tag.putBoolean("fed", forge.isPlasmaFed());
        tag.putInt("pull", forge.getPlasmaPull());
        tag.putBoolean("aux", forge.isAuxPaid());
        tag.putLong("auxEut", PlasmaForgeMachine.AUX_EUT);
        tag.putInt("eutPct", (int) Math.round(PlasmaForgeMachine.ENERGY_PERCENT * forge.getRamp()));
        tag.putInt("timePct", (int) Math.round(PlasmaForgeMachine.TIME_PERCENT * forge.getRamp()));
        tag.putInt("heat", forge.getFieldHeat());
        int[] mods = new int[DtpfModuleMachine.Kind.values().length];
        for (DtpfModuleMachine.Kind kind : DtpfModuleMachine.Kind.values()) {
            mods[kind.ordinal()] = forge.moduleCount(kind);
        }
        tag.putIntArray("mods", mods);
    }

    /** Below the status line (client). {@code run} adds the run-time bar, null while nothing runs. */
    public static void append(ITooltip tooltip, CompoundTag tag, @Nullable Runnable run) {
        int mb = tag.getIntOr("fieldMb", 0);
        double pct = 100.0 * mb / PlasmaForgeMachine.FIELD_MAX;
        boolean fed = tag.getBooleanOr("fed", false);
        boolean aux = tag.getBooleanOr("aux", false);
        readout(tooltip, tag, mb, pct, fed, aux, run);
    }

    private static void readout(ITooltip tooltip, CompoundTag tag, int mb, double pct, boolean fed, boolean aux,
                                @Nullable Runnable run) {
        tooltip.add(section("ashfall.jade.dtpf.s_field"));
        tooltip.add(row("ashfall.jade.dtpf.r_strength", Component.translatable("ashfall.jade.dtpf.r_strength_v", num(pct),
                ConsoleWidget.compact(mb)).withStyle(style -> style.withColor(fieldColor(pct, mb) & 0xFFFFFF))));
        tooltip.add(row("ashfall.jade.dtpf.r_plasma", Component.translatable(fed ? "ashfall.jade.dtpf.r_plasma_fed" :
                "ashfall.jade.dtpf.r_plasma_dry", tag.getIntOr("pull", 0)).withStyle(fed ? ChatFormatting.GREEN : ChatFormatting.RED)));
        tooltip.add(row("ashfall.jade.dtpf.r_power", Component.translatable(aux ? "ashfall.jade.dtpf.r_power_ok" :
                "ashfall.jade.dtpf.r_power_short", ConsoleWidget.compact(tag.getLongOr("auxEut", 0L)))
                .withStyle(aux ? ChatFormatting.GREEN : ChatFormatting.RED)));
        if (run != null) run.run();
        tooltip.add(section("ashfall.jade.dtpf.s_forge"));
        tooltip.add(row("ashfall.jade.dtpf.r_heat", Component.literal(String.format(Locale.ROOT, "%,d K", tag.getIntOr("heat", 0)))
                .withStyle(ChatFormatting.GOLD)));
        tooltip.add(row("ashfall.jade.dtpf.r_ramp", Component.translatable("ashfall.jade.dtpf.r_ramp_v", tag.getIntOr("eutPct", 0),
                tag.getIntOr("timePct", 0)).withStyle(ChatFormatting.AQUA)));
        int[] mods = tag.getIntArray("mods").orElse(new int[0]);
        int total = 0;
        for (int count : mods) total += count;
        if (total > 0) {
            tooltip.add(section("ashfall.jade.dtpf.s_modules"));
            for (DtpfModuleMachine.Kind kind : DtpfModuleMachine.Kind.values()) {
                if (kind.ordinal() < mods.length && mods[kind.ordinal()] > 0) {
                    tooltip.add(Component.literal("  " + mods[kind.ordinal()] + "x ").withStyle(ChatFormatting.WHITE)
                            .append(Component.translatable(moduleKey(kind)).withStyle(ChatFormatting.GRAY)));
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------- bits
    private static MutableComponent section(String key) {
        return Component.literal("▪ ").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.translatable(key).withStyle(ChatFormatting.AQUA));
    }

    private static MutableComponent row(String key, Component value) {
        return Component.literal("  ").append(Component.translatable(key).withStyle(ChatFormatting.GRAY))
                .append(Component.literal(" ")).append(value);
    }

    private static String moduleKey(DtpfModuleMachine.Kind kind) {
        return switch (kind) {
            case PARALLEL -> "ashfall.jade.dtpf.m_parallel";
            case SUPERHEATER -> "ashfall.jade.dtpf.m_superheater";
            case SEQUENCER -> "ashfall.jade.dtpf.m_sequencer";
            case FORGE -> "ashfall.jade.dtpf.m_forge";
        };
    }

    private static int fieldColor(double pct, int mb) {
        return mb >= PlasmaForgeMachine.FIELD_READY ? (pct >= 80 ? GOOD : WARN) :
                mb >= PlasmaForgeMachine.FIELD_HOLD ? WARN : BAD;
    }

    private static String num(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }
}
