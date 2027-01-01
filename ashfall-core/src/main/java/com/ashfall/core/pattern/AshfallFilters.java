package com.ashfall.core.pattern;

import com.ashfall.core.registry.AshfallBlocks;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.block.IFilterType;
import com.gregtechceu.gtceu.api.machine.multiblock.CleanroomType;

import net.minecraft.resources.Identifier;

/**
 * Cleanroom filters of the Ashfall machines.
 * <ul>
 * <li>The Plascrete Filter Casing ({@code ashfall:plascrete_filter_casing}, an MV block from
 * ashfall-core/src/main/java/com/ashfall/core/startup/machines/Photolithography.java) is a GT cleanroom filter like GT's Filter Casing (ISO 5): it
 * works in GT's Cleanroom and in every filter roof.</li>
 * </ul>
 */
public final class AshfallFilters {

    private AshfallFilters() {}

    public enum FilterType implements IFilterType {

        PLASCRETE("plascrete_filter_casing", CleanroomType.CLEANROOM);

        private final String name;
        private final CleanroomType cleanroomType;

        FilterType(String name, CleanroomType cleanroomType) {
            this.name = name;
            this.cleanroomType = cleanroomType;
        }

        @Override
        public CleanroomType getCleanroomType() {
            return cleanroomType;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** Common setup: the block is registered by then. */
    public static void register() {
        GTCEuAPI.CLEANROOM_FILTERS.put(FilterType.PLASCRETE, AshfallBlocks.PLASCRETE_FILTER_CASING);
    }
}
