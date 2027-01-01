package com.ashfall.core.registry;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

/**
 * The registrate for everything of Ashfall's that lives under GregTech's namespace: the materials and their items, the
 * recipe types and the machines. Their ids are {@code gtceu:<name>} since they were KubeJS scripts, and recipes,
 * quests, textures and worlds name them that way. It listens on Ashfall Core's own event bus, so GregTech's registrate
 * stays GregTech's and the data generator writes Ashfall's files into Ashfall Core.
 */
public final class AshfallRegistrate extends GTRegistrate {

    /** Ids under {@code gtceu:}. */
    public static final AshfallRegistrate GT = new AshfallRegistrate(GTCEu.MOD_ID);

    private AshfallRegistrate(String namespace) {
        super(namespace);
    }
}
