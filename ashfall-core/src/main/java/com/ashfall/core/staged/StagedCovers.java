package com.ashfall.core.staged;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.client.renderer.cover.SimpleCoverRenderer;

import net.minecraft.core.Holder;

/**
 * Ashfall's covers. The renderer reuses GT's activity detector texture, so the cover needs no art of its own.
 */
public final class StagedCovers {

    public static final Holder<CoverDefinition> STAGED_STEP_DETECTOR = AshfallCore.REGISTRATE.cover(
            "staged_step_detector", StagedStepDetectorCover::new,
            () -> () -> new SimpleCoverRenderer(GTCEu.id("block/cover/activity_detector")));

    private StagedCovers() {}

    /** Loads this class (and so registers the cover). */
    public static void init() {}
}
