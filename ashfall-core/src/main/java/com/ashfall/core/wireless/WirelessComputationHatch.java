package com.ashfall.core.wireless;

import org.jspecify.annotations.Nullable;
import java.util.Set;
import com.ashfall.core.common.AutoSync;
import com.ashfall.core.machine.WidgetPage;
import com.gregtechceu.gtceu.api.capability.IOpticalComputationProvider;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableComputationContainer;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.machine.multiblock.part.OpticalComputationHatchMachine;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;

import com.ashfall.core.ui.ComponentPanelWidget;
import com.ashfall.core.ui.TextFieldWidget;
import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;
import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wireless Computation Transmitter / Receiver. The transmitter sits on a multiblock that is a computation source (an
 * HPCA) and sends its computation under the ID typed on the hatch's screen; every receiver with the same ID gives a
 * multiblock that computation, any distance, any dimension.
 * <p>
 * Nothing about the link is stored outside the two hatches: each keeps its ID in its own save data ({@link #linkId}),
 * and the transmitters announce themselves in a registry in memory when they load ({@link #onLoad}) and leave it when
 * they unload. So a restart or an unloaded chunk cannot break a link: a receiver whose transmitter is not loaded
 * simply has no computation for the moment, and finds it again by ID as soon as the transmitter loads.
 */
public class WirelessComputationHatch extends OpticalComputationHatchMachine implements WidgetPage {

    /** Loaded transmitters by ID (in memory only; rebuilt by the transmitters' own load). */
    private static final Map<String, WirelessComputationHatch> TRANSMITTERS = new ConcurrentHashMap<>();

    public static final int MAX_ID_LENGTH = 32;

    /** The link ID, as typed on the screen; "" none. */
    @SaveField
    @SyncToClient
    private String linkId = "";
    private String registeredId = "";

    public WirelessComputationHatch(BlockEntityCreationInfo holder, boolean transmitter) {
        super(holder, transmitter, transmitter ? new NotifiableComputationContainer(IO.IN, true) : new ReceiverContainer());
        AutoSync.attach(this);
    }

    public String getLinkId() {
        return linkId;
    }

    /** The screen's text field: the new ID. */
    public void setLinkId(String id) {
        String clean = id == null ? "" : id.trim();
        if (clean.length() > MAX_ID_LENGTH) clean = clean.substring(0, MAX_ID_LENGTH);
        if (clean.equals(linkId)) return;
        linkId = clean;
        setChanged();
        register();
    }

    ////////////////////////////////////////////////
    // ********* Registry (transmitters) *********//
    ////////////////////////////////////////////////

    @Override
    public void onLoad() {
        super.onLoad();
        register();
    }

    @Override
    public void onUnload() {
        super.onUnload();
        unregister();
    }

    private boolean onServer() {
        return getLevel() != null && !getLevel().isClientSide();
    }

    private void unregister() {
        if (!registeredId.isEmpty()) TRANSMITTERS.remove(registeredId, this);
        registeredId = "";
    }

    private void register() {
        if (!isTransmitter() || !onServer()) return;
        unregister();
        if (linkId.isEmpty()) return;
        // the first transmitter with an ID keeps it; a second one with the same ID shows a warning and sends nothing
        if (TRANSMITTERS.putIfAbsent(linkId, this) == null) registeredId = linkId;
    }

    /** Whether this transmitter is the one the receivers of its ID reach. */
    public boolean isLinkOwner() {
        return !linkId.isEmpty() && TRANSMITTERS.get(linkId) == this;
    }

    /** The computation source the receivers of an ID reach: the loaded transmitter's, or null. */
    private static IOpticalComputationProvider providerOf(String id) {
        if (id.isEmpty()) return null;
        WirelessComputationHatch transmitter = TRANSMITTERS.get(id);
        if (transmitter == null || transmitter.getLevel() == null) return null;
        return transmitter.computationContainer;
    }

    /** What a receiver of this ID can draw now, CWU/t (0: no transmitter loaded, or nothing behind it). */
    private static int availableFor(String id) {
        IOpticalComputationProvider provider = providerOf(id);
        return provider == null ? 0 : Math.max(0, provider.getMaxCWUt());
    }

    /** The receiver's container: forwards to the transmitter of its ID. */
    private static final class ReceiverContainer extends NotifiableComputationContainer {

        ReceiverContainer() {
            super(IO.IN, false);
        }

        private IOpticalComputationProvider source(Set<IOpticalComputationProvider> seen) {
            seen.add(this);
            IOpticalComputationProvider provider = providerOf(((WirelessComputationHatch) getMachine()).linkId);
            // a ring of links would ask itself for ever
            return provider == null || seen.contains(provider) ? null : provider;
        }

        @Override
        public int requestCWUt(int cwut, boolean simulate, Set<IOpticalComputationProvider> seen,
                               Map<IOpticalComputationProvider, Object> simulationState) {
            IOpticalComputationProvider provider = source(seen);
            return provider == null ? 0 : provider.requestCWUt(cwut, simulate, seen, simulationState);
        }

        @Override
        public int getMaxCWUt(Set<IOpticalComputationProvider> seen,
                               Map<IOpticalComputationProvider, Object> simulationState) {
            IOpticalComputationProvider provider = source(seen);
            return provider == null ? 0 : provider.getMaxCWUt(seen, simulationState);
        }

        @Override
        public boolean canBridge(Set<IOpticalComputationProvider> seen,
                               Map<IOpticalComputationProvider, Object> simulationState) {
            IOpticalComputationProvider provider = source(seen);
            return provider == null || provider.canBridge(seen, simulationState);
        }

        @Override
        public List<Integer> handleRecipeInner(IO io, @Nullable GTRecipe recipe, List<Integer> left, boolean simulate) {
            if (io != IO.IN) return left;
            int sum = left.stream().mapToInt(Integer::intValue).sum();
            if (requestCWUt(Integer.MAX_VALUE, true) >= sum) sum -= requestCWUt(sum, simulate);
            return sum <= 0 ? null : Collections.singletonList(sum);
        }
    }

    //////////////////////////////////////
    // ************ GUI *************//
    //////////////////////////////////////

    @Override
    public Widget createUIWidget() {
        var group = new WidgetGroup(0, 0, 182, 80);
        group.addWidget(new ComponentPanelWidget(4, 4, this::addDisplayText)
                .setMaxWidthLimit(174));
        group.addWidget(new TextFieldWidget(4, 58, 120, 16, () -> linkId, this::setLinkId)
                .setMaxStringLength(MAX_ID_LENGTH)
                .setHoverTooltips(Component.translatable("ashfall.wireless_cwu.id_hint")));
        return group;
    }

    private void addDisplayText(List<Component> text) {
        text.add(Component.translatable(isTransmitter() ? "ashfall.wireless_cwu.transmitter.title" :
                "ashfall.wireless_cwu.receiver.title").withStyle(ChatFormatting.AQUA));
        if (linkId.isEmpty()) {
            text.add(Component.translatable("ashfall.wireless_cwu.no_id").withStyle(ChatFormatting.YELLOW));
        } else if (isTransmitter()) {
            if (!isLinkOwner()) {
                text.add(Component.translatable("ashfall.wireless_cwu.id_taken").withStyle(ChatFormatting.RED));
            } else if (!isFormed()) {
                text.add(Component.translatable("ashfall.wireless_cwu.not_formed").withStyle(ChatFormatting.YELLOW));
            } else {
                text.add(Component.translatable("ashfall.wireless_cwu.sending",
                        FormattingUtil.formatNumbers(availableFor(linkId))));
            }
        } else if (providerOf(linkId) == null) {
            text.add(Component.translatable("ashfall.wireless_cwu.no_transmitter").withStyle(ChatFormatting.YELLOW));
        } else {
            text.add(Component.translatable("ashfall.wireless_cwu.receiving",
                    FormattingUtil.formatNumbers(availableFor(linkId))));
        }
        text.add(Component.translatable("ashfall.wireless_cwu.id_label").withStyle(ChatFormatting.GRAY));
    }
}
