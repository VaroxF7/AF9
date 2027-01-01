package com.ashfall.core.machine;

import com.tterrag.registrate.providers.json.BlockModelProvider;
import com.tterrag.registrate.providers.json.BlockModelBuilder;
import java.util.Set;
import com.ashfall.core.common.AutoSync;
import com.ashfall.core.machine.console.ScrollingText;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.IOpticalComputationProvider;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.TieredEnergyMachine;
import com.gregtechceu.gtceu.api.registry.registrate.builder.MachineBuilder;
import com.gregtechceu.gtceu.client.model.machine.MachineRenderState;
import com.gregtechceu.gtceu.common.blockentity.OpticalPipeBlockEntity;
import com.gregtechceu.gtceu.common.data.models.GTMachineModels;
import com.gregtechceu.gtceu.data.model.builder.MachineModelBuilder;

import com.ashfall.core.ui.ComponentPanelWidget;
import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CWU Server: a single-block machine that turns EU into computation, LV to IV ({@link #cwutFor}: LV 1, MV 2, HV 3, EV
 * 4, IV 5 CWU/t). It gives what is asked of it each tick up to that, and pays for it from its buffer: at full output
 * one amp of its tier ({@code VA[tier]} EU/t), less when less is drawn. It is a GT computation source
 * ({@link IOpticalComputationProvider}, on every side): GT's Optical Fiber Cable leads it to a
 * reception hatch. Power goes in on any side but the front, which is its lights. A
 * soft mallet (or the screen) switches it off.
 * <p>
 * Its front lights ({@link #LIGHTS}, {@link #lightsModel}): a red dot, steady, while it is offline (switched off, out
 * of energy, or no GT Optical Fiber Cable joined to it on any side); steady green while online and idle;
 * blinking while it gives computation. The blinking has two patterns of different lengths ({@link #ALT_LIGHTS}, chosen
 * by the position), so servers side by side do not blink in step.
 */
public class CWUServerMachine extends TieredEnergyMachine implements IOpticalComputationProvider, IControllable,
                              WidgetPage {

    @SaveField
    @SyncToClient
    private boolean workingEnabled = true;
    /** CWU/t given this tick, and last tick's. */
    private int given, lastGiven;
    private long givenTick = -1;
    /** Game time it last gave any computation. */
    private long lastUse = Long.MIN_VALUE / 2;
    private TickableSubscription lightsSubs;

    public CWUServerMachine(BlockEntityCreationInfo holder, int tier) {
        super(holder, tier, false);
        energyContainer.setSideInputCondition(side -> side != getFrontFacing());
        AutoSync.attach(this);
    }

    /** The CWU/t a server of a tier gives at most: 1 at LV, one more each tier (IV 5). */
    public static int cwutFor(int tier) {
        return 1 + Math.max(0, tier - GTValues.LV);
    }

    public int getMaxOutput() {
        return cwutFor(tier);
    }

    /** EU per CWU: at full output one amp of its tier. */
    public double euPerCwu() {
        return (double) GTValues.VA[tier] / getMaxOutput();
    }

    /** CWU/t it gave last tick. */
    public int getLastGiven() {
        roll();
        return lastGiven;
    }

    private void roll() {
        Level level = getLevel();
        long now = level == null ? 0 : level.getGameTime();
        if (now != givenTick) {
            lastGiven = givenTick == now - 1 ? given : 0;
            given = 0;
            givenTick = now;
        }
    }

    //////////////////////////////////////
    // ********** Computation **********//
    //////////////////////////////////////

    @Override
    public int requestCWUt(int cwut, boolean simulate, Set<IOpticalComputationProvider> seen,
                           Map<IOpticalComputationProvider, Object> simulationState) {
        seen.add(this);
        if (!workingEnabled || cwut <= 0 || getLevel() == null) return 0;
        roll();
        int room = getMaxOutput() - given;
        int affordable = (int) Math.floor(energyContainer.getEnergyStored() / euPerCwu());
        int give = Math.max(0, Math.min(cwut, Math.min(room, affordable)));
        if (!simulate && give > 0) {
            given += give;
            lastUse = getLevel().getGameTime();
            energyContainer.removeEnergy((long) Math.ceil(give * euPerCwu()));
        }
        return give;
    }

    @Override
    public int getMaxCWUt(Set<IOpticalComputationProvider> seen,
                           Map<IOpticalComputationProvider, Object> simulationState) {
        seen.add(this);
        return workingEnabled && energyContainer.getEnergyStored() >= euPerCwu() ? getMaxOutput() : 0;
    }

    @Override
    public boolean canBridge(Set<IOpticalComputationProvider> seen,
                           Map<IOpticalComputationProvider, Object> simulationState) {
        return true;
    }

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public void setWorkingEnabled(boolean enabled) {
        workingEnabled = enabled;
    }

    //////////////////////////////////////
    // ************ Lights *************//
    //////////////////////////////////////

    /** What the front shows. */
    public enum Lights implements StringRepresentable {

        /** A red dot, steady. */
        OFFLINE,
        /** Steady green. */
        IDLE,
        /** Blinking. */
        BUSY;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Lights> LIGHTS = EnumProperty.create("cwu_lights", Lights.class);
    /** The second blinking pattern. */
    public static final BooleanProperty ALT_LIGHTS = BooleanProperty.create("cwu_alt_lights");
    /** Ticks between two looks at the lights. */
    private static final int LIGHTS_INTERVAL = 10;
    /** Ticks it keeps blinking after it last gave computation. */
    private static final int BUSY_TICKS = 20;

    /**
     * The lights for a server's definition (KubeJS, instead of an overlay model): its model properties and a model
     * per state, the tier's hull under {@code ashfall:block/machine/cwu_server_<offline|idle|busy|busy_alt>}.
     */
    public static void lightsModel(MachineBuilder<?, ?, ?> builder) {
        builder.modelProperty(LIGHTS, Lights.IDLE);
        builder.modelProperty(ALT_LIGHTS, false);
        builder.model((ctx, prov, model) -> {
            Map<Lights, BlockModelBuilder> plain = new EnumMap<>(Lights.class);
            for (Lights lights : Lights.values()) {
                plain.put(lights, lightsOverlay(prov.models(), model, lights.getSerializedName()));
            }
            BlockModelBuilder busyAlt = lightsOverlay(prov.models(), model, "busy_alt");
            model.forAllStatesModels(state -> state.getValue(LIGHTS) == Lights.BUSY && state.getValue(ALT_LIGHTS) ?
                    busyAlt : plain.get(state.getValue(LIGHTS)));
            model.addReplaceableTextures("bottom", "top", "side");
        });
    }

    /** As GT's overlay tiered hull model: the overlay model with the tier's hull textures. */
    private static BlockModelBuilder lightsOverlay(BlockModelProvider models, MachineModelBuilder<BlockModelBuilder> model,
                                                   String lights) {
        BlockModelBuilder overlay = models.nested();
        overlay.parent(models.getExistingFile(Identifier.fromNamespaceAndPath("ashfall", "block/machine/cwu_server_" + lights)));
        return GTMachineModels.tieredHullTextures(overlay, model.getOwner().getTier());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // a tick later, as GT's own machines subscribe on load
        if (getLevel() instanceof ServerLevel) {
            scheduleForNextServerTick(() -> {
                if (!isRemoved() && lightsSubs == null) lightsSubs = subscribeServerTick(this::lightsTick);
            });
        }
    }

    @Override
    public void onUnload() {
        super.onUnload();
        if (lightsSubs != null) {
            lightsSubs.unsubscribe();
            lightsSubs = null;
        }
    }

    private void lightsTick() {
        if (getOffsetTimer() % LIGHTS_INTERVAL != 0) return;
        MachineRenderState state = getRenderState();
        if (!state.hasProperty(LIGHTS) || !state.hasProperty(ALT_LIGHTS)) return;
        MachineRenderState next = state.setValue(LIGHTS, lights()).setValue(ALT_LIGHTS, isAltPosition(getBlockPos()));
        if (next != state) setRenderState(next);
    }

    /** What the front should show now. */
    public Lights lights() {
        Level level = getLevel();
        if (level == null || !workingEnabled || energyContainer.getEnergyStored() < euPerCwu() || !isConnected()) {
            return Lights.OFFLINE;
        }
        return level.getGameTime() - lastUse <= BUSY_TICKS ? Lights.BUSY : Lights.IDLE;
    }

    /**
     * Whether something could draw its computation: GT Optical Fiber Cable joined to it on any side.
     */
    public boolean isConnected() {
        Level level = getLevel();
        if (level == null) return false;
        BlockPos pos = getBlockPos();
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            if (!level.isLoaded(next)) continue;
            BlockEntity entity = level.getBlockEntity(next);
            if (entity instanceof OpticalPipeBlockEntity pipe &&
                    PipeBlockEntity.isConnected(pipe.getConnections(), side.getOpposite())) {
                return true;
            }
        }
        return false;
    }

    /** The second blinking pattern, for about half the positions, scattered. */
    public static boolean isAltPosition(BlockPos pos) {
        return (Mth.getSeed(pos) >> 16 & 1) == 1;
    }

    //////////////////////////////////////
    // ************ Screen *************//
    //////////////////////////////////////

    @Override
    public Widget createUIWidget() {
        var group = new WidgetGroup(0, 0, 182, 96);
        group.addWidget(ScrollingText.box(0, 4, 182, 92, new ComponentPanelWidget(4, 1,
                this::addDisplayText)
                .setMaxWidthLimit(172)
                .clickHandler((id, click) -> {
                    if (!click.isRemote && id.equals("power")) setWorkingEnabled(!workingEnabled);
                })));
        return group;
    }

    private void addDisplayText(List<Component> text) {
        text.add(ComponentPanelWidget.withButton(Component.translatable(workingEnabled ? "ashfall.cwu_server.on" :
                "ashfall.cwu_server.off").withStyle(workingEnabled ? ChatFormatting.GREEN : ChatFormatting.RED), "power"));
        text.add(Component.translatable("ashfall.cwu_server.giving", getLastGiven(), getMaxOutput())
                .withStyle(ChatFormatting.AQUA));
        text.add(Component.translatable("ashfall.cwu_server.power", String.format(Locale.ROOT, "%.1f", euPerCwu()),
                GTValues.VA[tier]).withStyle(ChatFormatting.GRAY));
        text.add(Component.translatable("ashfall.cwu_server.stored", energyContainer.getEnergyStored(),
                energyContainer.getEnergyCapacity()).withStyle(ChatFormatting.GRAY));
        text.add(Component.translatable("ashfall.cwu_server.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
