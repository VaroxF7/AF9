/**
 * Connects the handlers in {@link com.gregtechceu.gtceu.api.transfer.handler}, which act at once or simulate, with
 * NeoForge's transactional ones. Everything inside the mod uses the former, everything that other mods see is the latter.
 */
@NotNullByDefault
package com.gregtechceu.gtceu.api.transfer.bridge;

import org.jetbrains.annotations.NotNullByDefault;
