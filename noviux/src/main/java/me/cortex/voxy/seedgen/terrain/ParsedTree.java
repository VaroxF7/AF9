package me.cortex.voxy.seedgen.terrain;

import net.minecraft.world.level.block.state.BlockState;

public record ParsedTree(String name, BlockState log, BlockState leaves, int trunkHeight, int trunkVariation, float canopyRadius, int canopyHeight, TreeSpecies.Profile profile, TreeTemplates.Set captures) implements TreeShape {
   ParsedTree grownInto(TreeTemplates.Set grown) {
      return new ParsedTree(this.name, this.log, this.leaves, this.trunkHeight, this.trunkVariation, (float)((double)grown.maxRadius() * Math.sqrt(2.0D)), this.canopyHeight, this.profile, grown);
   }

   public int trunkHeightFor(float variation) {
      return this.trunkHeight + (int)(variation * (float)(this.trunkVariation + 1));
   }

   public float canopyTopAt(float radius) {
      return TreeSpecies.canopyTop(this.profile, radius, this.canopyRadius, this.canopyHeight);
   }

   public float canopyBottomAt(float radius) {
      return TreeSpecies.canopyBottom(this.profile, radius, this.canopyRadius, this.canopyHeight);
   }

   public boolean floats() {
      return false;
   }

   public int sinkDepth() {
      return 0;
   }
}
