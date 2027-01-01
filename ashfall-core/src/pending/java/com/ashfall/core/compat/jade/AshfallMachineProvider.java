package com.ashfall.core.compat.jade;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.datacenter.ServerRackMachine;
import com.ashfall.core.distillation.DistillationModuleMachine;
import com.ashfall.core.litho.LithoMode;
import com.ashfall.core.machine.LithoConsoleWidget;
import com.ashfall.core.machine.LithoMachine;
import com.ashfall.core.machine.OrbitalLithographyMachine;
import com.ashfall.core.machine.PlasmaForgeMachine;
import com.ashfall.core.machine.ProcessMachine;
import com.ashfall.core.machine.SanguiniteHearthMachine;
import com.ashfall.core.machine.console.ConsoleWidget;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.registries.BuiltInRegistries;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.TooltipPosition;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.IElementHelper;

import java.util.Locale;

/**
 * Jade tooltip of the Ashfall machines, right under the block name:
 * <ul>
 * <li>lithography machines: the vacuum cleanliness bar, what is printed (product, node, substrate), the run-time bar,
 * the break chance and the line version; GT's own run-time bar is left out for them;</li>
 * <li>process machines (cryostat, accelerator): status and mode, what is made, the run-time bar and the machine's own
 * readouts (the same lines as its console);</li>
 * <li>the Distillation Tower Module: the recipe it is locked to (its ID), or "Awaiting Recipe Lock";</li>
 * <li>the Sanguinite Hearth Furnace: hearth heat bar with its preheat state, then the run-time bar.</li>
 * </ul>
 */
public enum AshfallMachineProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {

    INSTANCE;

    private static final Identifier UID = Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "machine_status");
    private static final String KEY = "ashfallMachine";
    /** Server data of GT's run-time bar; the lithography machines show their own (see {@link #appendTooltip}). */
    private static final String GT_WORKABLE_DATA = "gtceu:workable_provider";
    private static final int BORDER = 0xFF555555;

    @Override
    public Identifier getUid() {
        return UID;
    }

    @Override
    public int getDefaultPriority() {
        return TooltipPosition.HEAD + 50;
    }

    //////////////////////////////////////
    // ********** Server ***********//
    //////////////////////////////////////

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (!(accessor.getBlockEntity() instanceof MetaMachineBlockEntity blockEntity)) return;
        CompoundTag tag = new CompoundTag();
        var machine = blockEntity.getMetaMachine();
        if (machine instanceof LithoMachine litho) {
            LithoMode mode = litho.getActiveMode();
            var logic = litho.getRecipeLogic();
            Identifier product = litho.getCurrentProduct();
            tag.putString("kind", "litho");
            tag.putInt("status", LithoConsoleWidget.statusOf(litho));
            tag.putInt("mode", mode.ordinal());
            tag.putInt("version", litho.getVersion());
            // the orbital station has no vacuum: its start-up instead
            boolean startup = litho instanceof OrbitalLithographyMachine;
            tag.putBoolean("startup", startup);
            tag.putDouble("clean", startup ? ((OrbitalLithographyMachine) litho).getStartupPercent() :
                    litho.getCleanliness());
            tag.putDouble("break", litho.currentBreakChance(mode));
            boolean airCooled = litho.needsAirCooling(mode);
            tag.putInt("coolLoad", airCooled ? mode.heatLoad() : 0);
            tag.putInt("coolCap", airCooled ? litho.getCoolingCapacity() : 0);
            tag.putInt("coolSteps", litho.coolingSteps(mode));
            tag.putBoolean("coolLapsed", litho.hasCoolingLapsed() && logic.isWorking());
            tag.putDouble("opc", litho.getOpcRatio(mode, logic.isWorking()));
            tag.putBoolean("multi", litho.isMultiPatterned(mode));
            tag.putBoolean("multiOn", litho.isMultiPatterning());
            tag.putInt("vacuum", litho.getVacuumState());
            tag.putString("product", product == null ? "" : "item:" + product);
            tag.putInt("progress", logic.isWorking() ? logic.getProgress() : 0);
            tag.putInt("duration", logic.isWorking() ? logic.getDuration() : 0);
        } else if (machine instanceof SanguiniteHearthMachine hearth) {
            var logic = hearth.getRecipeLogic();
            tag.putString("kind", "hearth");
            tag.putInt("status", hearth.getRecipeLogic().isWorking() ? ConsoleWidget.STATUS_RUNNING :
                    ConsoleWidget.STATUS_IDLE);
            tag.putInt("heat", hearth.getHearthHeat());
            tag.putInt("maxHeat", Math.max(SanguiniteHearthMachine.HEARTH_TEMP, hearth.getMaxHeat()));
            tag.putBoolean("preheated", hearth.isPreheated());
            tag.putInt("progress", logic.isWorking() ? logic.getProgress() : 0);
            tag.putInt("duration", logic.isWorking() ? logic.getDuration() : 0);
        } else if (machine instanceof PlasmaForgeMachine forge) {
            var logic = forge.getRecipeLogic();
            tag.putString("kind", "dtpf");
            tag.putInt("status", forge.getStatus());
            tag.putString("modeKey", ProcessMachine.modeKey(forge.getRecipeType()));
            tag.putString("product", forge.getCurrentOutput());
            tag.putInt("progress", logic.isWorking() ? logic.getProgress() : 0);
            tag.putInt("duration", logic.isWorking() ? logic.getDuration() : 0);
            DtpfJade.write(tag, forge);
        } else if (machine instanceof ServerRackMachine rack) {
            tag.putString("kind", "rack");
            tag.putFloat("temp", rack.temperature());
            tag.putInt("cu", rack.cuTotal());
            tag.putInt("netTotal", rack.networkTotal());
            tag.putInt("netUsed", rack.networkUsed());
            tag.putBoolean("overheated", rack.isOverheated());
        } else if (machine instanceof DistillationModuleMachine tower) {
            tag.putString("kind", "tower");
            tag.putString("locked", tower.lockedName());
        } else if (machine instanceof ProcessMachine process) {
            var logic = process.getRecipeLogic();
            tag.putString("kind", "process");
            tag.putInt("status", process.getStatus());
            tag.putString("modeKey", ProcessMachine.modeKey(process.getRecipeType()));
            tag.putString("product", process.getCurrentOutput());
            tag.putInt("progress", logic.isWorking() ? logic.getProgress() : 0);
            tag.putInt("duration", logic.isWorking() ? logic.getDuration() : 0);
            ListTag lines = new ListTag();
            for (Component line : process.jadeLines()) lines.add(StringTag.valueOf(Component.Serializer.toJson(line)));
            tag.put("lines", lines);
        } else {
            return;
        }
        data.put(KEY, tag);
    }

    //////////////////////////////////////
    // ********** Client ***********//
    //////////////////////////////////////

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains(KEY)) return;
        CompoundTag tag = data.getCompoundOrEmpty(KEY);
        IElementHelper helper = tooltip.getElementHelper();
        int status = tag.getIntOr("status", 0);
        boolean running = status == ConsoleWidget.STATUS_RUNNING;
        int progress = tag.getIntOr("progress", 0);
        int duration = tag.getIntOr("duration", 0);

        if (tag.getStringOr("kind", "").equals("litho")) {
            // GT's run-time bar would repeat ours: this provider runs first (HEAD), so its data can go before GT reads it
            data.remove(GT_WORKABLE_DATA);
            LithoMode[] modes = LithoMode.values();
            LithoMode mode = modes[Math.max(0, Math.min(modes.length - 1, tag.getIntOr("mode", 0)))];
            double clean = tag.getDoubleOr("clean", 0);
            // vacuum (the station: its start-up) first, right under the name
            int vacuumState = status == ConsoleWidget.STATUS_OFFLINE ? LithoMachine.VACUUM_OFF : tag.getIntOr("vacuum", 0);
            Component vacuum = tag.getBooleanOr("startup", false) ?
                    Component.translatable("ashfall.jade.startup", String.format(Locale.ROOT, "%.0f", clean),
                            Component.translatable(startupKey(vacuumState))) :
                    Component.translatable("ashfall.jade.vacuum", String.format(Locale.ROOT, "%.1f", clean),
                            Component.translatable(vacuumKey(vacuumState)));
            tooltip.add(helper.progress((float) (clean / 100.0), vacuum,
                    helper.progressStyle().color(ConsoleWidget.levelColor(clean)).textColor(-1), box(), true));
            tooltip.add(statusLine(status, Component.translatable("ashfall.litho.mode." + mode.id)
                    .withStyle(mode.color)));
            if (running) {
                Component product = productName(tag.getStringOr("product", ""));
                if (product != null) {
                    tooltip.add(Component.translatable("ashfall.jade.printing", product,
                            Component.translatable("ashfall.litho.substrate." + mode.substrate))
                            .withStyle(ChatFormatting.GRAY));
                }
                tooltip.add(runtime(helper, progress, duration, mode.argb));
            }
            MutableComponent chance = Component.translatable("ashfall.jade.break",
                    LithoMode.formatPercent(tag.getDoubleOr("break", 0))).withStyle(ChatFormatting.GRAY);
            if (tag.getIntOr("version", 0) > 0) {
                chance.append(Component.translatable("ashfall.jade.version", tag.getIntOr("version", 0))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            tooltip.add(chance);
            // air conditioning against the print's heat, the OPC the computation gave
            int coolLoad = tag.getIntOr("coolLoad", 0);
            if (coolLoad > 0) {
                int coolCap = tag.getIntOr("coolCap", 0);
                int coolSteps = tag.getIntOr("coolSteps", 0);
                tooltip.add(tag.getBooleanOr("coolLapsed", false) ?
                        Component.translatable("ashfall.jade.cooling_lapsed").withStyle(ChatFormatting.RED) :
                        Component.translatable("ashfall.jade.cooling", coolCap, coolLoad,
                                coolSteps > 0 ? " +" + coolSteps : "")
                                .withStyle(coolCap < coolLoad ? ChatFormatting.RED : ChatFormatting.GRAY));
            }
            if (tag.getBooleanOr("multi", false)) {
                tooltip.add(Component.translatable("ashfall.jade.multipatterned").withStyle(ChatFormatting.LIGHT_PURPLE));
            } else if (tag.getBooleanOr("multiOn", false)) {
                tooltip.add(Component.translatable("ashfall.jade.multipatterning_on").withStyle(ChatFormatting.DARK_PURPLE));
            }
            double opc = tag.getDoubleOr("opc", 0);
            if (opc >= 0) {
                tooltip.add(Component.translatable("ashfall.jade.tuning", Math.round(opc * 100) + "%")
                        .withStyle(ChatFormatting.GRAY));
            }
        } else if (tag.getStringOr("kind", "").equals("hearth")) {
            tooltip.add(statusLine(status, Component.translatable("ashfall.jade.hearth_mode")
                    .withStyle(ChatFormatting.RED)));
            int heat = tag.getIntOr("heat", 0);
            int maxHeat = Math.max(1, tag.getIntOr("maxHeat", 0));
            double need = SanguiniteHearthMachine.HEARTH_TEMP;
            Component heatText = Component.translatable("ashfall.jade.hearth_heat",
                    String.format(Locale.ROOT, "%,d", heat), String.format(Locale.ROOT, "%,d", (int) need));
            tooltip.add(helper.progress((float) Math.max(0, Math.min(1, heat / (double) maxHeat)), heatText,
                    helper.progressStyle().color(tag.getBooleanOr("preheated", false) ? 0xFF4ADE80 : 0xFFFBBF24).textColor(-1),
                    box(), true));
            if (running) {
                tooltip.add(runtime(helper, progress, duration, 0xFFFF1A1A));
            } else if (!tag.getBooleanOr("preheated", false)) {
                tooltip.add(Component.translatable("ashfall.jade.preheating").withStyle(ChatFormatting.GRAY));
            }
        } else if (tag.getStringOr("kind", "").equals("rack")) {
            tooltip.add(Component.translatable("ashfall.datacenter.jade.heat", String.format(Locale.ROOT, "%.1f", tag.getFloatOr("temp", 0F)))
                    .withStyle(tag.getBooleanOr("overheated", false) ? ChatFormatting.RED : ChatFormatting.GRAY));
            tooltip.add(Component.translatable("ashfall.datacenter.jade.cu", tag.getIntOr("cu", 0)).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("ashfall.datacenter.jade.network", tag.getIntOr("netUsed", 0), tag.getIntOr("netTotal", 0))
                    .withStyle(ChatFormatting.GRAY));
        } else if (tag.getStringOr("kind", "").equals("tower")) {
            // under GT's own lines: which recipe the Distillation Tower Module is set to
            String locked = tag.getStringOr("locked", "");
            tooltip.add(locked.isEmpty() ?
                    Component.translatable("ashfall.distillation.module.awaiting").withStyle(ChatFormatting.YELLOW) :
                    Component.translatable("ashfall.jade.tower_locked", locked).withStyle(ChatFormatting.GREEN));
        } else if (tag.getStringOr("kind", "").equals("dtpf")) {
            tooltip.add(statusLine(status, Component.translatable(tag.getStringOr("modeKey", ""))
                    .withStyle(ChatFormatting.AQUA)));
            if (running) {
                Component product = productName(tag.getStringOr("product", ""));
                if (product != null) {
                    tooltip.add(Component.translatable("ashfall.jade.making", product).withStyle(ChatFormatting.GRAY));
                }
            }
            DtpfJade.append(tooltip, helper, tag, running ? runtime(helper, progress, duration, 0xFF4CBB17) : null,
                    DtpfJade.STYLE);
        } else {
            tooltip.add(statusLine(status, Component.translatable(tag.getStringOr("modeKey", ""))
                    .withStyle(ChatFormatting.AQUA)));
            if (running) {
                Component product = productName(tag.getStringOr("product", ""));
                if (product != null) {
                    tooltip.add(Component.translatable("ashfall.jade.making", product).withStyle(ChatFormatting.GRAY));
                }
                tooltip.add(runtime(helper, progress, duration, 0xFF4CBB17));
            }
            ListTag lines = tag.getListOrEmpty("lines");
            for (int i = 0; i < lines.size(); i++) {
                Component line = Component.Serializer.fromJson(lines.getString(i));
                if (line != null) tooltip.add(line.copy().withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private static String startupKey(int state) {
        return switch (state) {
            case LithoMachine.VACUUM_PUMPING -> "ashfall.jade.starting";
            case LithoMachine.VACUUM_SEALED -> "ashfall.jade.ready";
            default -> "ashfall.jade.shut_down";
        };
    }

    private static String vacuumKey(int state) {
        return switch (state) {
            case LithoMachine.VACUUM_PUMPING -> "ashfall.jade.pumping";
            case LithoMachine.VACUUM_SEALED -> "ashfall.jade.sealed";
            case LithoMachine.VACUUM_VENTING -> "ashfall.jade.venting";
            default -> "ashfall.jade.off";
        };
    }

    private static Component statusLine(int status, Component mode) {
        int color = ConsoleWidget.statusColor(status);
        return Component.translatable("ashfall.console.status." + status).withStyle(style -> style.withColor(color))
                .append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY))
                .append(mode);
    }

    private static snownee.jade.api.ui.IElement runtime(IElementHelper helper, int progress, int duration,
                                                         int color) {
        float fraction = duration <= 0 ? 0 : Math.min(1F, (float) progress / duration);
        Component text = Component.translatable("ashfall.jade.runtime", ConsoleWidget.seconds(progress),
                ConsoleWidget.seconds(duration));
        return helper.progress(fraction, text, helper.progressStyle().color(color).textColor(-1), box(), true);
    }

    private static BoxStyle box() {
        BoxStyle style = new BoxStyle();
        style.borderColor = BORDER;
        return style;
    }

    /** "item:&lt;id&gt;" / "fluid:&lt;id&gt;" to a display name, or null. */
    private static Component productName(String product) {
        int split = product.indexOf(':');
        if (split < 0) return null;
        Identifier id = Identifier.tryParse(product.substring(split + 1));
        if (id == null) return null;
        if (product.startsWith("item:")) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            return item == null || item == Items.AIR ? null : item.getDescription();
        }
        Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
        return fluid == null || fluid == Fluids.EMPTY ? null : fluid.getFluidType().getDescription();
    }
}
