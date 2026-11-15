package me.cortex.voxy.seedgen.sample;

import net.minecraft.world.level.levelgen.DensityFunction;

public final class MutableFunctionContext implements DensityFunction.FunctionContext {
   private int x;
   private int y;
   private int z;

   public void set(int x, int y, int z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public void setY(int y) {
      this.y = y;
   }

   public int blockX() {
      return this.x;
   }

   public int blockY() {
      return this.y;
   }

   public int blockZ() {
      return this.z;
   }
}
