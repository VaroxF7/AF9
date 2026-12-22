// Signatures only, written for compiling Novigen against the public API of Dynamic Trees (MIT licence, github.com/DynamicTreesTeam/DynamicTrees).
// Never packaged: at run time the classes of the installed Dynamic Trees mod are used, and only when it is installed.
package com.ferreusveritas.dynamictrees.systems.poissondisc;

import java.util.List;

public class PoissonDiscChunkSet {
    public PoissonDiscChunkSet(byte[] data) {}
    public List<PoissonDisc> getDiscs(List<PoissonDisc> discs, int chunkX, int chunkZ) { return discs; }
}
