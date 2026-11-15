package me.cortex.voxy.seedgen.terrain;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public enum TreeSpecies implements TreeShape {
   OAK(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 4, 2, 2.4F, 4, TreeSpecies.Profile.BLOB),
   BIRCH(Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 5, 2, 2.2F, 4, TreeSpecies.Profile.BLOB),
   SPRUCE(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 5, 3, 2.5F, 6, TreeSpecies.Profile.CONE),
   MEGA_SPRUCE(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 13, 8, 3.2F, 15, TreeSpecies.Profile.CONE),
   JUNGLE(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 4, 8, 2.2F, 3, TreeSpecies.Profile.BLOB),
   MEGA_JUNGLE(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 14, 12, 2.6F, 3, TreeSpecies.Profile.BLOB),
   ACACIA(Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, 6, 3, 4.0F, 1, TreeSpecies.Profile.PLATE),
   DARK_OAK(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, 6, 2, 3.4F, 4, TreeSpecies.Profile.BLOB),
   PALE_OAK(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, 6, 2, 3.4F, 4, TreeSpecies.Profile.BLOB),
   CHERRY(Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, 7, 1, 4.6F, 5, TreeSpecies.Profile.BLOB),
   MANGROVE(Blocks.MANGROVE_LOG, Blocks.MANGROVE_LEAVES, 3, 2, 4.2F, 2, TreeSpecies.Profile.PLATE),
   SWAMP_OAK(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 5, 3, 3.0F, 3, TreeSpecies.Profile.BLOB),
   CACTUS(Blocks.CACTUS, Blocks.CACTUS, 3, 1, 0.6F, 0, TreeSpecies.Profile.PLATE),
   BAMBOO(Blocks.BAMBOO_BLOCK, Blocks.BAMBOO_BLOCK, 12, 4, 0.7F, 0, TreeSpecies.Profile.PLATE),
   RED_MUSHROOM(Blocks.MUSHROOM_STEM, Blocks.RED_MUSHROOM_BLOCK, 5, 2, 2.6F, 1, TreeSpecies.Profile.PLATE),
   ISLAND_RED_MUSHROOM(Blocks.MUSHROOM_STEM, Blocks.RED_MUSHROOM_BLOCK, 6, 3, 3.0F, 2, TreeSpecies.Profile.PLATE),
   BROWN_MUSHROOM(Blocks.MUSHROOM_STEM, Blocks.BROWN_MUSHROOM_BLOCK, 4, 1, 3.2F, 1, TreeSpecies.Profile.PLATE),
   JUNGLE_BUSH(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 1, 0, 2.0F, 2, TreeSpecies.Profile.BLOB),
   ICE_SPIKE(Blocks.PACKED_ICE, Blocks.PACKED_ICE, 8, 16, 1.5F, 8, TreeSpecies.Profile.CONE),
   ICEBERG(Blocks.PACKED_ICE, Blocks.PACKED_ICE, 0, 0, 8.0F, 11, TreeSpecies.Profile.CONE),
   BLUE_ICEBERG(Blocks.BLUE_ICE, Blocks.PACKED_ICE, 0, 0, 10.0F, 14, TreeSpecies.Profile.CONE);

   private final BlockState log;
   private final BlockState leaves;
   private final int trunkHeight;
   private final int trunkVariation;
   private final float canopyRadius;
   private final int canopyHeight;
   private final TreeSpecies.Profile profile;

   public int sinkDepth() {
      return 0;
   }

   public boolean floats() {
      return this == ICEBERG || this == BLUE_ICEBERG;
   }

   private TreeSpecies(Block log, Block leaves, int trunkHeight, int trunkVariation, float canopyRadius, int canopyHeight, TreeSpecies.Profile profile) {
      this.log = log.defaultBlockState();
      this.leaves = leaves.defaultBlockState();
      this.trunkHeight = trunkHeight;
      this.trunkVariation = trunkVariation;
      this.canopyRadius = canopyRadius;
      this.canopyHeight = canopyHeight;
      this.profile = profile;
   }

   public BlockState log() {
      return this.log;
   }

   public BlockState leaves() {
      return this.leaves;
   }

   public float canopyRadius() {
      return this.canopyRadius;
   }

   public int trunkHeightFor(float variation) {
      return this.trunkHeight + (int)(variation * (float)(this.trunkVariation + 1));
   }

   public float canopyTopAt(float radius) {
      return canopyTop(this.profile, radius, this.canopyRadius, this.canopyHeight);
   }

   public float canopyBottomAt(float radius) {
      return canopyBottom(this.profile, radius, this.canopyRadius, this.canopyHeight);
   }

   public TreeTemplates.Set captures() {
      return TreeTemplates.of(this);
   }

   static float canopyTop(TreeSpecies.Profile profile, float radius, float canopyRadius, int canopyHeight) {
      if (radius > canopyRadius) {
         return -1.0F;
      } else {
         float t = radius / canopyRadius;
         float var10000;
         switch (profile.ordinal()) {
            case 0:
               var10000 = (float)canopyHeight * (float)Math.sqrt(Math.max(0.0D, 1.0D - (double)(t * t)));
               break;
            case 1:
               var10000 = (float)canopyHeight * (1.0F - t);
               break;
            case 2:
               var10000 = (float)Math.max(1, canopyHeight);
               break;
            default:
               throw new IncompatibleClassChangeError();
         }

         return var10000;
      }
   }

   static float canopyBottom(TreeSpecies.Profile profile, float radius, float canopyRadius, int canopyHeight) {
      if (profile != TreeSpecies.Profile.BLOB) {
         return 0.0F;
      } else {
         float t = radius / canopyRadius;
         return (float)(-canopyHeight) * 0.4F * (float)Math.sqrt(Math.max(0.0D, 1.0D - (double)(t * t)));
      }
   }

   public static enum Profile {
      BLOB,
      CONE,
      PLATE;
   }
}
