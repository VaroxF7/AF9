package com.af9.core.compat.jade;

import com.af9.core.AF9Core;
import com.af9.core.datacenter.ServerRackMachine;
import com.af9.core.distillation.DistillationModuleMachine;
import com.af9.core.litho.LithoMode;
import com.af9.core.machine.LithoConsoleWidget;
import com.af9.core.machine.LithoMachine;
import com.af9.core.machine.OrbitalLithographyMachine;
import com.af9.core.machine.PlasmaForgeMachine;
import com.af9.core.machine.ProcessMachine;
import com.af9.core.machine.SanguiniteHearthMachine;
import com.af9.core.machine.console.ConsoleWidget;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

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
 * Jade tooltip of the AF9 machines, right under the block name:
 * <ul>
 * <li>lithography machines: the vacuum cleanliness bar, what is printed (product, node, substrate), the run-time bar,
 * the break chance and the line version; GT's own run-time bar is left out for them;</li>
 * <li>process machines (cryostat, accelerator): status and mode, what is made, the run-time bar and the machine's own
 * readouts (the same lines as its console);</li>
 * <li>the Distillation Tower Module: the recipe it is locked to (its ID), or "Awaiting Recipe Lock";</li>
 * <li>the Sanguinite Hearth Furnace: hearth heat bar with its preheat state, then the run-time bar.</li>
 * </ul>
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public enum AF9MachineProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {

    INSTANCE;

    private static final ResourceLocation UID = new ResourceLocation(AF9Core.MOD_ID, "machine_status");
    private static final String KEY = "af9Machine";
    /** Server data of GT's run-time bar; the lithography machines show their own (see {@link #appendTooltip}). */
    private static final String GT_WORKABLE_DATA = "gtceu:workable_provider";
    private static final int BORDER = 0xFF555555;

    @Override
    public ResourceLocation getUid() {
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
            ResourceLocation product = litho.getCurrentProduct();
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
        if (!data.contains(KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag tag = data.getCompound(KEY);
        IElementHelper helper = tooltip.getElementHelper();
        int status = tag.getInt("status");
        boolean running = status == ConsoleWidget.STATUS_RUNNING;
        int progress = tag.getInt("progress");
        int duration = tag.getInt("duration");

        if (tag.getString("kind").equals("litho")) {
            // GT's run-time bar would repeat ours: this provider runs first (HEAD), so its data can go before GT reads it
            data.remove(GT_WORKABLE_DATA);
            LithoMode[] modes = LithoMode.values();
            LithoMode mode = modes[Math.max(0, Math.min(modes.length - 1, tag.getInt("mode")))];
            double clean = tag.getDouble("clean");
            // vacuum (the station: its start-up) first, right under the name
            int vacuumState = status == ConsoleWidget.STATUS_OFFLINE ? LithoMachine.VACUUM_OFF : tag.getInt("vacuum");
            Component vacuum = tag.getBoolean("startup") ?
                    Component.translatable("af9.jade.startup", String.format(Locale.ROOT, "%.0f", clean),
                            Component.translatable(startupKey(vacuumState))) :
                    Component.translatable("af9.jade.vacuum", String.format(Locale.ROOT, "%.1f", clean),
                            Component.translatable(vacuumKey(vacuumState)));
            tooltip.add(helper.progress((float) (clean / 100.0), vacuum,
                    helper.progressStyle().color(ConsoleWidget.levelColor(clean)).textColor(-1), box(), true));
            tooltip.add(statusLine(status, Component.translatable("af9.litho.mode." + mode.id)
                    .withStyle(mode.color)));
            if (running) {
                Component product = productName(tag.getString("product"));
                if (product != null) {
                    tooltip.add(Component.translatable("af9.jade.printing", product,
                            Component.translatable("af9.litho.substrate." + mode.substrate))
                            .withStyle(ChatFormatting.GRAY));
                }
                tooltip.add(runtime(helper, progress, duration, mode.argb));
            }
            MutableComponent chance = Component.translatable("af9.jade.break",
                    LithoMode.formatPercent(tag.getDouble("break"))).withStyle(ChatFormatting.GRAY);
            if (tag.getInt("version") > 0) {
                chance.append(Component.translatable("af9.jade.version", tag.getInt("version"))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            tooltip.add(chance);
            // air conditioning against the print's heat, the OPC the computation gave
            int coolLoad = tag.getInt("coolLoad");
            if (coolLoad > 0) {
                int coolCap = tag.getInt("coolCap");
                int coolSteps = tag.getInt("coolSteps");
                tooltip.add(tag.getBoolean("coolLapsed") ?
                        Component.translatable("af9.jade.cooling_lapsed").withStyle(ChatFormatting.RED) :
                        Component.translatable("af9.jade.cooling", coolCap, coolLoad,
                                coolSteps > 0 ? " +" + coolSteps : "")
                                .withStyle(coolCap < coolLoad ? ChatFormatting.RED : ChatFormatting.GRAY));
            }
            if (tag.getBoolean("multi")) {
                tooltip.add(Component.translatable("af9.jade.multipatterned").withStyle(ChatFormatting.LIGHT_PURPLE));
            } else if (tag.getBoolean("multiOn")) {
                tooltip.add(Component.translatable("af9.jade.multipatterning_on").withStyle(ChatFormatting.DARK_PURPLE));
            }
            double opc = tag.getDouble("opc");
            if (opc >= 0) {
                tooltip.add(Component.translatable("af9.jade.tuning", Math.round(opc * 100) + "%")
                        .withStyle(ChatFormatting.GRAY));
            }
        } else if (tag.getString("kind").equals("hearth")) {
            tooltip.add(statusLine(status, Component.translatable("af9.jade.hearth_mode")
                    .withStyle(ChatFormatting.RED)));
            int heat = tag.getInt("heat");
            int maxHeat = Math.max(1, tag.getInt("maxHeat"));
            double need = SanguiniteHearthMachine.HEARTH_TEMP;
            Component heatText = Component.translatable("af9.jade.hearth_heat",
                    String.format(Locale.ROOT, "%,d", heat), String.format(Locale.ROOT, "%,d", (int) need));
            tooltip.add(helper.progress((float) Math.max(0, Math.min(1, heat / (double) maxHeat)), heatText,
                    helper.progressStyle().color(tag.getBoolean("preheated") ? 0xFF4ADE80 : 0xFFFBBF24).textColor(-1),
                    box(), true));
            if (running) {
                tooltip.add(runtime(helper, progress, duration, 0xFFFF1A1A));
            } else if (!tag.getBoolean("preheated")) {
                tooltip.add(Component.translatable("af9.jade.preheating").withStyle(ChatFormatting.GRAY));
            }
        } else if (tag.getString("kind").equals("rack")) {
            tooltip.add(Component.translatable("af9.datacenter.jade.heat", String.format(Locale.ROOT, "%.1f", tag.getFloat("temp")))
                    .withStyle(tag.getBoolean("overheated") ? ChatFormatting.RED : ChatFormatting.GRAY));
            tooltip.add(Component.translatable("af9.datacenter.jade.cu", tag.getInt("cu")).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("af9.datacenter.jade.network", tag.getInt("netUsed"), tag.getInt("netTotal"))
                    .withStyle(ChatFormatting.GRAY));
        } else if (tag.getString("kind").equals("tower")) {
            // under GT's own lines: which recipe the Distillation Tower Module is set to
            String locked = tag.getString("locked");
            tooltip.add(locked.isEmpty() ?
                    Component.translatable("af9.distillation.module.awaiting").withStyle(ChatFormatting.YELLOW) :
                    Component.translatable("af9.jade.tower_locked", locked).withStyle(ChatFormatting.GREEN));
        } else if (tag.getString("kind").equals("dtpf")) {
            tooltip.add(statusLine(status, Component.translatable(tag.getString("modeKey"))
                    .withStyle(ChatFormatting.AQUA)));
            if (running) {
                Component product = productName(tag.getString("product"));
                if (product != null) {
                    tooltip.add(Component.translatable("af9.jade.making", product).withStyle(ChatFormatting.GRAY));
                }
            }
            DtpfJade.append(tooltip, helper, tag, running ? runtime(helper, progress, duration, 0xFF4CBB17) : null,
                    DtpfJade.STYLE);
        } else {
            tooltip.add(statusLine(status, Component.translatable(tag.getString("modeKey"))
                    .withStyle(ChatFormatting.AQUA)));
            if (running) {
                Component product = productName(tag.getString("product"));
                if (product != null) {
                    tooltip.add(Component.translatable("af9.jade.making", product).withStyle(ChatFormatting.GRAY));
                }
                tooltip.add(runtime(helper, progress, duration, 0xFF4CBB17));
            }
            ListTag lines = tag.getList("lines", Tag.TAG_STRING);
            for (int i = 0; i < lines.size(); i++) {
                Component line = Component.Serializer.fromJson(lines.getString(i));
                if (line != null) tooltip.add(line.copy().withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private static String startupKey(int state) {
        return switch (state) {
            case LithoMachine.VACUUM_PUMPING -> "af9.jade.starting";
            case LithoMachine.VACUUM_SEALED -> "af9.jade.ready";
            default -> "af9.jade.shut_down";
        };
    }

    private static String vacuumKey(int state) {
        return switch (state) {
            case LithoMachine.VACUUM_PUMPING -> "af9.jade.pumping";
            case LithoMachine.VACUUM_SEALED -> "af9.jade.sealed";
            case LithoMachine.VACUUM_VENTING -> "af9.jade.venting";
            default -> "af9.jade.off";
        };
    }

    private static Component statusLine(int status, Component mode) {
        int color = ConsoleWidget.statusColor(status);
        return Component.translatable("af9.console.status." + status).withStyle(style -> style.withColor(color))
                .append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY))
                .append(mode);
    }

    private static snownee.jade.api.ui.IElement runtime(IElementHelper helper, int progress, int duration,
                                                         int color) {
        float fraction = duration <= 0 ? 0 : Math.min(1F, (float) progress / duration);
        Component text = Component.translatable("af9.jade.runtime", ConsoleWidget.seconds(progress),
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
        ResourceLocation id = ResourceLocation.tryParse(product.substring(split + 1));
        if (id == null) return null;
        if (product.startsWith("item:")) {
            Item item = ForgeRegistries.ITEMS.getValue(id);
            return item == null || item == Items.AIR ? null : item.getDescription();
        }
        Fluid fluid = ForgeRegistries.FLUIDS.getValue(id);
        return fluid == null || fluid == Fluids.EMPTY ? null : fluid.getFluidType().getDescription();
    }
}
