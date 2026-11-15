package me.cortex.voxy.seedgen.terrain;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;

final class BambooStalks {
   private static final BlockState STEM = (BlockState)Blocks.BAMBOO.defaultBlockState().setValue(BambooStalkBlock.AGE, 1);
   private static final BlockState SMALL = (BlockState)STEM.setValue(BambooStalkBlock.LEAVES, BambooLeaves.SMALL);
   private static final BlockState LARGE = (BlockState)STEM.setValue(BambooStalkBlock.LEAVES, BambooLeaves.LARGE);
   private static final BlockState TIP = (BlockState)LARGE.setValue(BambooStalkBlock.STAGE, 1);

   private BambooStalks() {
   }

   static void add(ColumnSpans column, int bottom, int top, Holder<Biome> biome) {
      if (top > bottom) {
         if (top - bottom < 3) {
            column.add(bottom, top, STEM, biome);
         } else {
            column.add(bottom, top - 3, STEM, biome);
            column.add(top - 3, top - 2, SMALL, biome);
            column.add(top - 2, top - 1, LARGE, biome);
            column.add(top - 1, top, TIP, biome);
         }
      }
   }
}
