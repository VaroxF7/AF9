package me.cortex.voxy.seedgen.terrain;

import net.minecraft.world.level.block.state.BlockState;

public interface TreeShape {
   BlockState log();

   BlockState leaves();

   float canopyRadius();

   int trunkHeightFor(float var1);

   float canopyTopAt(float var1);

   float canopyBottomAt(float var1);

   boolean floats();

   int sinkDepth();

   TreeTemplates.Set captures();
}
