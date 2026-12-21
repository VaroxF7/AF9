// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.event;

import com.ferreusveritas.dynamictrees.api.worldgen.PoissonDiscProvider;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.level.LevelEvent;

public class PoissonDiscProviderCreateEvent extends LevelEvent {
    public PoissonDiscProviderCreateEvent(LevelAccessor level, PoissonDiscProvider provider) { super(level); }
    public PoissonDiscProvider getPoissonDiscProvider() { return null; }
    public void setPoissonDiscProvider(PoissonDiscProvider provider) {}
}
