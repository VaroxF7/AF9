package com.ashfall.core.compat.powah.client;

import com.ashfall.core.AshfallCore;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import net.minecraft.resources.Identifier;

/**
 * Keeps the pack's orb recipes (the GT shaping, {@code ashfall:powah/*}) off the plain orb's page in EMI: Powah's EMI plugin lists
 * every recipe of its type under the plain Energizing Orb, but these run in the Mk2 only ({@code OrbTileMixin}). Powah's own
 * recipes stay, and so do the Mk2's own page entries (same ids, other recipe class). EMI loads this class only when it is installed.
 */
@EmiEntrypoint
public class OrbMk2EmiPlugin implements EmiPlugin {

    private static final String POWAH_ENERGIZING = "owmii.powah.compat.emi.EnergizingEmiRecipe";

    @Override
    public void register(EmiRegistry registry) {
        registry.removeRecipes(recipe -> {
            // only Powah's own EMI page: the Mk2's page (bridged from JEI) shares these recipe ids and must stay
            if (!POWAH_ENERGIZING.equals(recipe.getClass().getName())) return false;
            Identifier id = recipe.getId();
            return id != null && AshfallCore.MOD_ID.equals(id.getNamespace()) && id.getPath().startsWith("powah/");
        });
    }
}
