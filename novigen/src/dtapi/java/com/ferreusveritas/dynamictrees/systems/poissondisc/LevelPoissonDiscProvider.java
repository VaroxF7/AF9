// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.systems.poissondisc;

import com.ferreusveritas.dynamictrees.api.worldgen.PoissonDiscProvider;
import com.ferreusveritas.dynamictrees.api.worldgen.RadiusCoordinator;
import java.util.List;

public class LevelPoissonDiscProvider implements PoissonDiscProvider {
    public LevelPoissonDiscProvider(RadiusCoordinator coordinator) {}
    public LevelPoissonDiscProvider setSeed(Long seed) { return this; }
    @Override public List<PoissonDisc> getPoissonDiscs(int chunkX, int chunkY, int chunkZ) { return null; }
    @Override public byte[] getChunkPoissonData(int chunkX, int chunkY, int chunkZ) { return null; }
    @Override public void setChunkPoissonData(int chunkX, int chunkY, int chunkZ, byte[] circleData) {}
    @Override public void unloadChunkPoissonData(int chunkX, int chunkY, int chunkZ) {}
}
