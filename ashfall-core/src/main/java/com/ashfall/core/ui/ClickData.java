package com.ashfall.core.ui;

import net.minecraft.network.RegistryFriendlyByteBuf;

/** A mouse click on a widget. It is handed out twice: on the client ({@link #isRemote}) and then on the server. */
public final class ClickData {

    private static final int SHIFT = 1, CTRL = 2;

    public final int button;
    public final boolean isShiftClick, isCtrlClick, isRemote;

    ClickData(int button, boolean shift, boolean ctrl, boolean remote) {
        this.button = button;
        this.isShiftClick = shift;
        this.isCtrlClick = ctrl;
        this.isRemote = remote;
    }

    void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(button);
        buffer.writeVarInt((isShiftClick ? SHIFT : 0) | (isCtrlClick ? CTRL : 0));
    }

    static ClickData read(RegistryFriendlyByteBuf buffer) {
        int button = buffer.readVarInt();
        int keys = buffer.readVarInt();
        return new ClickData(button, (keys & SHIFT) != 0, (keys & CTRL) != 0, false);
    }
}
