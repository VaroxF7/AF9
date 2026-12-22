// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.ThreadSafeLegacyRandomSource;

public class RandomXOR extends ThreadSafeLegacyRandomSource {
    public RandomXOR() { super(0L); }
    public void setXOR(BlockPos pos) {}
    public void setXOR(int xor) {}
}
