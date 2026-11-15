package me.cortex.voxy.seedgen.terrain;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FungusBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.NetherSproutsBlock;
import net.minecraft.world.level.block.RootsBlock;
import net.minecraft.world.level.block.WaterlilyBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

public final class FoliageCover {
   private static final ThreadLocal<RandomSource> RANDOM = ThreadLocal.withInitial(() -> RandomSource.create(0L));
   private static final ThreadLocal<BlockPos.MutableBlockPos> AT = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

   private FoliageCover() {
   }

   public static BlockState[] at(long seed, int blockX, int y, int blockZ, BlockState below, FoliageCover.Cover cover) {
      if (cover == null) {
         return null;
      } else {
         for(int i = 0; i < cover.kinds().length; ++i) {
            FoliageCover.Kind kind = cover.kinds()[i];
            long hash = mix(seed ^ (long)i * 7146057691288625177L ^ (long)blockX * -7046029254386353131L ^ (long)blockZ * -4417276706812531889L);
            if (claims(kind, seed, i, blockX, blockZ, hash)) {
               RandomSource random = (RandomSource)RANDOM.get();
               random.setSeed(hash);
               BlockState state = kind.provider().getState(random, ((BlockPos.MutableBlockPos)AT.get()).set(blockX, y, blockZ));
               if (standsOnGround(state) && standsOn(state, below)) {
                  if (state.getBlock() instanceof DoublePlantBlock) {
                     return new BlockState[]{(BlockState)state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), (BlockState)state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)};
                  }

                  return new BlockState[]{state};
               }
            }
         }

         return null;
      }
   }

   private static boolean claims(FoliageCover.Kind kind, long seed, int index, int blockX, int blockZ, long hash) {
      double draw = (double)(hash >>> 11) * (double)1.110223E-16F;
      if (kind.patchSide() <= 0) {
         return draw < kind.perColumn();
      } else {
         int side = kind.patchSide();
         int reach = (side - 1) / 2;
         int cellX = Math.floorDiv(blockX, side);
         int cellZ = Math.floorDiv(blockZ, side);

         for(int dz = -1; dz <= 1; ++dz) {
            for(int dx = -1; dx <= 1; ++dx) {
               long cell = mix(seed ^ (long)index * 9217519529733652481L ^ (long)(cellX + dx) * -4658895280553007687L ^ (long)(cellZ + dz) * -7723592293110705685L);
               if (!((double)(cell >>> 11) * (double)1.110223E-16F >= kind.patchChance())) {
                  int middleX = (cellX + dx) * side + (int)(cell >>> 20 & 65535L) % side;
                  int middleZ = (cellZ + dz) * side + (int)(cell >>> 36 & 65535L) % side;
                  if (Math.abs(blockX - middleX) <= reach && Math.abs(blockZ - middleZ) <= reach) {
                     return draw < kind.withinPatch();
                  }
               }
            }
         }

         return false;
      }
   }

   static boolean standsOnGround(BlockState state) {
      return state.getBlock() instanceof BushBlock && !(state.getBlock() instanceof WaterlilyBlock);
   }

   static boolean standsOn(BlockState plant, BlockState below) {
      if (below == null) {
         return false;
      } else if (plant.getBlock() instanceof MushroomBlock) {
         return below.canOcclude();
      } else if (!(plant.getBlock() instanceof RootsBlock) && !(plant.getBlock() instanceof NetherSproutsBlock)) {
         if (!(plant.getBlock() instanceof FungusBlock)) {
            return onDirt(below);
         } else {
            return below.is(BlockTags.NYLIUM) || below.is(Blocks.MYCELIUM) || below.is(Blocks.SOUL_SOIL) || onDirt(below);
         }
      } else {
         return below.is(BlockTags.NYLIUM) || below.is(Blocks.SOUL_SOIL) || onDirt(below);
      }
   }

   private static boolean onDirt(BlockState below) {
      return below.is(BlockTags.DIRT) || below.is(Blocks.FARMLAND);
   }

   private static long mix(long value) {
      long mixed = value + -7046029254386353131L;
      mixed = (mixed ^ mixed >>> 30) * -4658895280553007687L;
      mixed = (mixed ^ mixed >>> 27) * -7723592293110705685L;
      return mixed ^ mixed >>> 31;
   }

   public static record Cover(FoliageCover.Kind[] kinds, double perColumn) {
      public static FoliageCover.Cover of(List<FoliageCover.Kind> kinds) {
         if (kinds.isEmpty()) {
            return null;
         } else {
            double covered = 0.0D;

            for(FoliageCover.Kind kind : kinds) {
               covered += kind.share() - covered * kind.share();
            }

            return covered <= 0.0D ? null : new FoliageCover.Cover((FoliageCover.Kind[])kinds.toArray(new FoliageCover.Kind[0]), covered);
         }
      }
   }

   public static record Kind(BlockStateProvider provider, double perColumn, int patchSide, double patchChance, double withinPatch, double share) {
      public static FoliageCover.Kind scattered(BlockStateProvider provider, double perColumn) {
         return new FoliageCover.Kind(provider, perColumn, 0, 0.0D, 0.0D, perColumn);
      }

      public static FoliageCover.Kind patched(BlockStateProvider provider, int side, double patchChance, double withinPatch) {
         return new FoliageCover.Kind(provider, 0.0D, side, patchChance, withinPatch, patchChance * withinPatch);
      }
   }
}
