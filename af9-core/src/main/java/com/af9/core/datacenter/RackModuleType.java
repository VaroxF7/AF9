package com.af9.core.datacenter;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

/**
 * The modules a server rack takes (docs/datacenter.md). Each is an item ({@code af9:<id>}, see {@link Datacenter}) that
 * slides into a free bay of a rack and has a screen of its own. A module is <b>offline</b> after it is installed: the player
 * switches it on in the rack's screen, and it runs while the rack has power ({@link ServerRackMachine#POWER_TIER}). Each has
 * a power draw, a heat load, and either provides or uses computing units (CU). Computing, Badge and Hosting functions are
 * placeholders; the Storage Bay and the Network Module are the rack's part in AE2 ({@code ServerRackAe2Machine}).
 */
public enum RackModuleType {

    /** Provides the rack's computing units (the more of them, the hotter the rack). */
    COMPUTING("computing_module", 1, 6, 150, 0, 32, 0xFF7C4DFF),
    /** Access control: who may use the rack's network. Placeholder. */
    BADGE("badge_module", 2, 1, 0, 0, 2, 0xFFFFC107),
    /** Hosts services on the rack's network, which use computing units. Placeholder. */
    HOSTING("hosting_module", 3, 3, 0, 20, 8, 0xFF29B6F6),
    // code 4 was the Interface Module (removed): a rack that still holds one shows the bay as empty
    /** Houses AE2 storage cells (replaces the ME Drive): 10 cell slots; each running bay uses 1 CU, its port in the network. */
    STORAGE("storage_bay_module", 5, 2, 0, 1, 4, 0xFF26C6DA),
    /** Joins the rack to the AE2 network: one serves up to {@link #STORAGE_PER_NETWORK} Storage Bays; uses 1 CU. */
    NETWORK("network_module", 6, 1, 0, 1, 4, 0xFF66BB6A);

    /** Most Storage Bays in one tall rack (two racks stacked), and how many one Network Module serves. */
    public static final int MAX_STORAGE_PER_TALL = 5, STORAGE_PER_NETWORK = 5;
    /** Cell slots of a Storage Bay (like a Drive). */
    public static final int CELL_SLOTS = 10;

    /** Item id (namespace af9). */
    public final String id;
    private final int code;
    /** Heat the module gives off, in heat units per second, doubled when overclocked. */
    public final int heat;
    /** Computing units it provides (doubled when overclocked) / uses of the network's. */
    public final int provides, uses;
    /** Power it draws while it runs, GTCEu EU/t (doubled when overclocked). */
    public final int eut;
    /** The module's colour on its screen and on the rack's front (ARGB). */
    public final int color;

    RackModuleType(String id, int code, int heat, int provides, int uses, int eut, int color) {
        this.id = id;
        this.code = code;
        this.heat = heat;
        this.provides = provides;
        this.uses = uses;
        this.eut = eut;
        this.color = color;
    }

    public Component displayName() {
        return Component.translatable("item." + "af9." + id);
    }

    /** Value as stored in a rack: 0 is an empty bay. */
    public int code() {
        return code;
    }

    public static @Nullable RackModuleType ofCode(int code) {
        for (RackModuleType type : values()) if (type.code == code) return type;
        return null;
    }
}
