// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.api.worldgen;

public interface RadiusCoordinator {
    int getRadiusAtCoords(int x, int z);
    boolean runPass(int chunkX, int chunkZ, int pass);
}
