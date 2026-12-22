// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.api.worldgen;

import com.ferreusveritas.dynamictrees.systems.poissondisc.PoissonDisc;
import java.util.List;

public interface PoissonDiscProvider {
    List<PoissonDisc> getPoissonDiscs(int chunkX, int chunkY, int chunkZ);
    byte[] getChunkPoissonData(int chunkX, int chunkY, int chunkZ);
    void setChunkPoissonData(int chunkX, int chunkY, int chunkZ, byte[] circleData);
    void unloadChunkPoissonData(int chunkX, int chunkY, int chunkZ);
}
