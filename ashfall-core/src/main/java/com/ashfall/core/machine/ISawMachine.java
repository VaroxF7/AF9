package com.ashfall.core.machine;

import com.gregtechceu.gtceu.api.machine.feature.IMachineFeature;

/**
 * The Industrial Cutting Machine as its renderer sees it ({@link com.ashfall.core.client.render.SawBladeRender}): runs on
 * the client, from synced state.
 */
public interface ISawMachine extends IMachineFeature {

    /** Whether the structure is formed: the saw blade is drawn then. */
    boolean sawFormed();

    /** Whether the structure is formed and a recipe is running: the blade spins then. */
    boolean sawSpinning();

    /** Which of the four blade textures to draw (0 to 3, GTNH's sawblade tiers), from the energy hatch's tier. */
    int sawTier();
}
