package com.ashfall.core.fab;

import com.ashfall.core.startup.MachineModes;

import com.gregtechceu.gtceu.common.data.GTMachines;

/**
 * The Wiremill's Spooling mode: the {@code gtceu:spooling} recipe type
 * ({@link com.ashfall.core.startup.AshfallRecipeTypes}) is a second mode of every Wiremill, so GT's mode tab switches
 * between drawing wire and winding spools.
 */
public final class SpoolingMode {

    private SpoolingMode() {}

    public static void install() {
        MachineModes.add(GTMachines.WIREMILL, "spooling");
    }
}
