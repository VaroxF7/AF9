package com.ashfall.core.compat.jei;

import com.ashfall.core.compat.powah.OrbMk2;

import mezz.jei.api.registration.IRecipeCatalystRegistration;
import owmii.powah.compat.jei.JeiEnergizingCategory;

/** The Energizing Orb Mk2 on Powah's energizing page (its own class: only touched with Powah loaded). */
final class OrbJei {

    private OrbJei() {}

    static void station(IRecipeCatalystRegistration registration) {
        registration.addCraftingStation(JeiEnergizingCategory.TYPE.get(), OrbMk2.BLOCK.get());
    }
}
