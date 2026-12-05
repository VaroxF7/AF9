package com.af9.core.datacenter;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

/**
 * The four modules a server rack takes (docs/datacenter.md). Each is an item ({@code af9:<id>}, see {@link Datacenter}) that
 * slides into a free bay of a rack and has a screen of its own. Their functions are placeholders for now: a module only has a
 * heat load, and either provides or uses computing units (CU); the screens say so.
 */
public enum RackModuleType {

    /** Provides the rack's computing units (the more of them, the hotter the rack). */
    COMPUTING("computing_module", 6, 150, 0, 0xFF7C4DFF),
    /** Access control: who may use the rack's network. Placeholder. */
    BADGE("badge_module", 1, 0, 0, 0xFFFFC107),
    /** Hosts services on the rack's network, which use computing units. Placeholder. */
    HOSTING("hosting_module", 3, 0, 20, 0xFF29B6F6),
    /** The rack's connection to the outside (ports). Placeholder. */
    INTERFACE("interface_module", 2, 0, 10, 0xFF66BB6A);

    /** Item id (namespace af9). */
    public final String id;
    /** Heat the module gives off, in heat units per second, doubled when overclocked. */
    public final int heat;
    /** Computing units it provides (doubled when overclocked) / uses of the network's. */
    public final int provides, uses;
    /** The module's colour on its screen and on the rack's front (ARGB). */
    public final int color;

    RackModuleType(String id, int heat, int provides, int uses, int color) {
        this.id = id;
        this.heat = heat;
        this.provides = provides;
        this.uses = uses;
        this.color = color;
    }

    public Component displayName() {
        return Component.translatable("item.af9." + id);
    }

    /** Value as stored in a rack: 0 is an empty bay. */
    public int code() {
        return ordinal() + 1;
    }

    public static @Nullable RackModuleType ofCode(int code) {
        RackModuleType[] all = values();
        return code >= 1 && code <= all.length ? all[code - 1] : null;
    }
}
