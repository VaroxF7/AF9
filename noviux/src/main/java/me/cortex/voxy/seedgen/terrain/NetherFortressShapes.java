package me.cortex.voxy.seedgen.terrain;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public final class NetherFortressShapes {
   private static final int RAIL_HEIGHT = 2;
   private static final int WALL_THICKNESS = 1;
   private static final int PIER_DEPTH = 3;

   private NetherFortressShapes() {
   }

   public static int walkwayOffset(NetherFortress.Piece type) {
      byte var10000;
      switch (type) {
         case BRIDGE_STRAIGHT:
         case BRIDGE_CROSSING:
         case BRIDGE_END_FILLER:
         case CASTLE_ENTRANCE:
         case CASTLE_STALK_ROOM:
            var10000 = 3;
            break;
         default:
            var10000 = 0;
      }

      return var10000;
   }

   public static boolean walled(NetherFortress.Piece type) {
      boolean var10000;
      switch (type) {
         case BRIDGE_STRAIGHT:
         case BRIDGE_CROSSING:
         case BRIDGE_END_FILLER:
            var10000 = false;
            break;
         default:
            var10000 = true;
      }

      return var10000;
   }

   public static boolean supportsAt(NetherFortress.Placed piece, int blockX, int blockZ) {
      boolean var10000;
      switch (piece.type()) {
         case BRIDGE_STRAIGHT:
            boolean alongZ = piece.maxZ() - piece.minZ() > piece.maxX() - piece.minX();
            int from = alongZ ? blockZ - piece.minZ() : blockX - piece.minX();
            int to = alongZ ? piece.maxZ() - blockZ : piece.maxX() - blockX;
            var10000 = from < 3 || to < 3;
            break;
         case BRIDGE_CROSSING:
            var10000 = blockX - piece.minX() < 3 || piece.maxX() - blockX < 3 || blockZ - piece.minZ() < 3 || piece.maxZ() - blockZ < 3;
            break;
         case BRIDGE_END_FILLER:
            var10000 = false;
            break;
         default:
            var10000 = true;
      }

      return var10000;
   }

   public static int bottomOf(NetherFortress.Placed piece) {
      return piece.minY() + walkwayOffset(piece.type());
   }

   public static int topOf(NetherFortress.Placed piece) {
      return walled(piece.type()) ? piece.maxY() + 1 : bottomOf(piece) + 1 + 2;
   }

   public static int emit(ColumnSpans column, NetherFortress.Placed piece, boolean supported, int blockX, int blockZ, int fromY, int toY, int minY, BlockState brick, BlockState air, Holder<Biome> biome, int blockLight, int skyLight) {
      int walkway = bottomOf(piece);
      boolean edge = blockX - piece.minX() < 1 || piece.maxX() - blockX < 1 || blockZ - piece.minZ() < 1 || piece.maxZ() - blockZ < 1;
      int uprightTop = walled(piece.type()) ? piece.maxY() + 1 : walkway + 1 + 2;
      int cursor = span(column, fromY, supported ? fromY : walkway, walkway + 1, toY, minY, brick, air, biome, blockLight, skyLight);
      if (edge) {
         cursor = span(column, cursor, walkway + 1, uprightTop, toY, minY, brick, air, biome, blockLight, skyLight);
      } else if (walled(piece.type())) {
         cursor = span(column, cursor, piece.maxY(), piece.maxY() + 1, toY, minY, brick, air, biome, blockLight, skyLight);
      }

      return cursor;
   }

   private static int span(ColumnSpans column, int cursor, int bandBottom, int bandTop, int limit, int minY, BlockState brick, BlockState air, Holder<Biome> biome, int blockLight, int skyLight) {
      int bottom = Math.max(cursor, bandBottom);
      int top = Math.min(limit, bandTop);
      if (top <= bottom) {
         return cursor;
      } else {
         if (bottom > cursor) {
            column.add(cursor - minY, bottom - minY, air, biome, blockLight, skyLight);
         }

         column.add(bottom - minY, top - minY, brick, biome, blockLight, skyLight);
         return top;
      }
   }
}
