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
    /** Houses AE2 storage cells (replaces the ME Drive): 10 cell slots. The network's CU are for its members, not for the modules. */
    STORAGE("storage_bay_module", 5, 2, 0, 0, 4, 0xFF26C6DA),
    /** Joins the rack to the AE2 network: one serves up to {@link #STORAGE_PER_NETWORK} Storage Bays. */
    NETWORK("network_module", 6, 1, 0, 0, 4, 0xFF66BB6A),
    /** Co-processors for the rack's AE2 crafting CPUs: more recipe steps at once (2 / 8 / 32 by tier), shared by the CPUs of its tall rack. */
    CO_PROCESSING("co_processing_module", 7, 5, 0, 10, 32, 0xFFFF7043),
    /** The IV Co-processing Module: 8 co-processors, 4 A of IV (32 768 EU/t). */
    CO_PROCESSING_IV("co_processing_module_iv", 8, 8, 0, 15, 32768, 0xFFFF8A65),
    /** The UV Co-processing Module: 4 A of UV (2 097 152 EU/t), 32 co-processors, so a late-game rack does not need a rack full of them. */
    CO_PROCESSING_UV("co_processing_module_uv", 9, 12, 0, 25, 2097152, 0xFFFFAB91);

    /** Most Storage Bays in one tall rack (two racks stacked), and how many one Network Module serves. */
    public static final int MAX_STORAGE_PER_TALL = 5, STORAGE_PER_NETWORK = 5;
    /** Cell slots of a Storage Bay (like a Drive). */
    public static final int CELL_SLOTS = 10;

    /** Co-processors (AE2: one more crafting step a tick each) one running module of this type gives: 2 (base), 8 (IV), 32 (UV). */
    public int coProcessors() {
        return switch (this) {
            case CO_PROCESSING -> 2;
            case CO_PROCESSING_IV -> 8;
            case CO_PROCESSING_UV -> 32;
            default -> 0;
        };
    }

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
