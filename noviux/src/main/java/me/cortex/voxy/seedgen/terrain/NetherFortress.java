package me.cortex.voxy.seedgen.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class NetherFortress {
   private static final int LAYOUT_Y = 64;
   private static final int LOWEST_Y = 48;
   private static final int HIGHEST_Y = 70;
   private static final int MAX_SPREAD = 112;
   private static final int MAX_DEPTH = 30;
   private static final int DRAW_ATTEMPTS = 5;
   private static final int LOWEST_BOX_Y = 10;
   public static final int NORTH = 0;
   public static final int EAST = 1;
   public static final int SOUTH = 2;
   public static final int WEST = 3;

   private NetherFortress() {
   }

   private static List<NetherFortress.Weight> bridgeWeights() {
      List<NetherFortress.Weight> weights = new ArrayList(6);
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.BRIDGE_STRAIGHT, 30, 0, true));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.BRIDGE_CROSSING, 10, 4, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.ROOM_CROSSING, 10, 4, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.STAIRS_ROOM, 10, 3, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.MONSTER_THRONE, 5, 2, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.CASTLE_ENTRANCE, 5, 1, false));
      return weights;
   }

   private static List<NetherFortress.Weight> castleWeights() {
      List<NetherFortress.Weight> weights = new ArrayList(7);
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.SMALL_CORRIDOR, 25, 0, true));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.SMALL_CORRIDOR_CROSSING, 15, 5, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.SMALL_CORRIDOR_RIGHT, 5, 10, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.SMALL_CORRIDOR_LEFT, 5, 10, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.CORRIDOR_STAIRS, 10, 3, true));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.CORRIDOR_T_BALCONY, 7, 2, false));
      weights.add(new NetherFortress.Weight(NetherFortress.Piece.CASTLE_STALK_ROOM, 5, 2, false));
      return weights;
   }

   public static NetherFortress.Layout solve(long seed, int chunkX, int chunkZ) {
      Random random = largeFeatureRandom(seed, chunkX, chunkZ);
      NetherFortress.Build build = new NetherFortress.Build(random);
      int originX = chunkX << 4;
      int originZ = chunkZ << 4;
      int facing = randomHorizontal(random);
      NetherFortress.Placed start = new NetherFortress.Placed(NetherFortress.Piece.BRIDGE_CROSSING, originX, 64, originZ, originX + 18, 73, originZ + 18, facing, 0);
      build.startMinX = start.minX();
      build.startMinZ = start.minZ();
      build.placed.add(start);
      addChildren(build, start);

      while(!build.pending.isEmpty()) {
         addChildren(build, (NetherFortress.Placed)build.pending.remove(random.nextInt(build.pending.size())));
      }

      moveInsideHeights(build, random);
      return new NetherFortress.Layout(build.placed);
   }

   private static void addChildren(NetherFortress.Build build, NetherFortress.Placed piece) {
      int genDepth = piece.genDepth();
      switch (piece.type().ordinal()) {
         case 0:
            childForward(build, piece, genDepth, 1, 3, false);
            break;
         case 1:
            childForward(build, piece, genDepth, 8, 3, false);
            childLeft(build, piece, genDepth, 3, 8, false);
            childRight(build, piece, genDepth, 3, 8, false);
         case 2:
         case 7:
         default:
            break;
         case 3:
            childForward(build, piece, genDepth, 2, 0, false);
            childLeft(build, piece, genDepth, 0, 2, false);
            childRight(build, piece, genDepth, 0, 2, false);
            break;
         case 4:
            childRight(build, piece, genDepth, 6, 2, false);
            break;
         case 5:
            childForward(build, piece, genDepth, 5, 3, true);
            break;
         case 6:
            childForward(build, piece, genDepth, 5, 3, true);
            childForward(build, piece, genDepth, 5, 11, true);
            break;
         case 8:
         case 10:
            childForward(build, piece, genDepth, 1, 0, true);
            break;
         case 9:
            int offset = piece.facing() != 3 && piece.facing() != 0 ? 1 : 5;
            childLeft(build, piece, genDepth, 0, offset, build.random.nextInt(8) > 0);
            childRight(build, piece, genDepth, 0, offset, build.random.nextInt(8) > 0);
            break;
         case 11:
            childForward(build, piece, genDepth, 1, 0, true);
            childLeft(build, piece, genDepth, 0, 1, true);
            childRight(build, piece, genDepth, 0, 1, true);
            break;
         case 12:
            childLeft(build, piece, genDepth, 0, 1, true);
            break;
         case 13:
            childRight(build, piece, genDepth, 0, 1, true);
      }

   }

   private static void childForward(NetherFortress.Build build, NetherFortress.Placed piece, int genDepth, int offsetHorizontal, int offsetVertical, boolean castle) {
      switch (piece.facing()) {
         case 0:
            addPiece(build, piece.minX() + offsetHorizontal, piece.minY() + offsetVertical, piece.minZ() - 1, 0, genDepth, castle);
            break;
         case 1:
         default:
            addPiece(build, piece.maxX() + 1, piece.minY() + offsetVertical, piece.minZ() + offsetHorizontal, 1, genDepth, castle);
            break;
         case 2:
            addPiece(build, piece.minX() + offsetHorizontal, piece.minY() + offsetVertical, piece.maxZ() + 1, 2, genDepth, castle);
            break;
         case 3:
            addPiece(build, piece.minX() - 1, piece.minY() + offsetVertical, piece.minZ() + offsetHorizontal, 3, genDepth, castle);
      }

   }

   private static void childLeft(NetherFortress.Build build, NetherFortress.Placed piece, int genDepth, int offsetVertical, int offsetHorizontal, boolean castle) {
      switch (piece.facing()) {
         case 0:
         case 2:
            addPiece(build, piece.minX() - 1, piece.minY() + offsetVertical, piece.minZ() + offsetHorizontal, 3, genDepth, castle);
            break;
         default:
            addPiece(build, piece.minX() + offsetHorizontal, piece.minY() + offsetVertical, piece.minZ() - 1, 0, genDepth, castle);
      }

   }

   private static void childRight(NetherFortress.Build build, NetherFortress.Placed piece, int genDepth, int offsetVertical, int offsetHorizontal, boolean castle) {
      switch (piece.facing()) {
         case 0:
         case 2:
            addPiece(build, piece.maxX() + 1, piece.minY() + offsetVertical, piece.minZ() + offsetHorizontal, 1, genDepth, castle);
            break;
         default:
            addPiece(build, piece.minX() + offsetHorizontal, piece.minY() + offsetVertical, piece.maxZ() + 1, 2, genDepth, castle);
      }

   }

   private static void addPiece(NetherFortress.Build build, int x, int y, int z, int facing, int genDepth, boolean castle) {
      if (Math.abs(x - build.startMinX) <= 112 && Math.abs(z - build.startMinZ) <= 112) {
         List<NetherFortress.Weight> weights = castle ? build.castles : build.bridges;
         NetherFortress.Placed piece = generatePiece(build, weights, x, y, z, facing, genDepth + 1);
         if (piece != null) {
            build.pending.add(piece);
         }

      } else {
         place(build, NetherFortress.Piece.BRIDGE_END_FILLER, x, y, z, facing, genDepth);
      }
   }

   private static NetherFortress.Placed generatePiece(NetherFortress.Build build, List<NetherFortress.Weight> weights, int x, int y, int z, int facing, int genDepth) {
      int total = totalWeight(weights);
      if (total > 0 && genDepth <= 30) {
         for(int attempt = 0; attempt < 5; ++attempt) {
            int draw = build.random.nextInt(total);

            for(NetherFortress.Weight candidate : weights) {
               draw -= candidate.weight;
               if (draw < 0) {
                  if (!candidate.isValid() || candidate == build.previousPiece && !candidate.allowInRow) {
                     break;
                  }

                  NetherFortress.Placed piece = place(build, candidate.type, x, y, z, facing, genDepth);
                  if (piece != null) {
                     ++candidate.placeCount;
                     build.previousPiece = candidate;
                     if (!candidate.isValid()) {
                        weights.remove(candidate);
                     }

                     return piece;
                  }
                  break;
               }
            }
         }
      }

      return place(build, NetherFortress.Piece.BRIDGE_END_FILLER, x, y, z, facing, genDepth);
   }

   private static int totalWeight(List<NetherFortress.Weight> weights) {
      boolean anyRoomLeft = false;
      int total = 0;

      for(NetherFortress.Weight weight : weights) {
         if (weight.maxPlaceCount > 0 && weight.placeCount < weight.maxPlaceCount) {
            anyRoomLeft = true;
         }

         total += weight.weight;
      }

      return anyRoomLeft ? total : -1;
   }

   private static NetherFortress.Placed place(NetherFortress.Build build, NetherFortress.Piece type, int x, int y, int z, int facing, int genDepth) {
      NetherFortress.Placed piece = orientBox(type, x, y, z, facing, genDepth);
      if (piece.minY() <= 10) {
         return null;
      } else {
         for(NetherFortress.Placed other : build.placed) {
            if (intersects(piece, other)) {
               return null;
            }
         }

         build.placed.add(piece);
         return piece;
      }
   }

   private static boolean intersects(NetherFortress.Placed a, NetherFortress.Placed b) {
      return a.maxX() >= b.minX() && a.minX() <= b.maxX() && a.maxY() >= b.minY() && a.minY() <= b.maxY() && a.maxZ() >= b.minZ() && a.minZ() <= b.maxZ();
   }

   private static NetherFortress.Placed orientBox(NetherFortress.Piece type, int x, int y, int z, int facing, int genDepth) {
      int offX = type.offsetX;
      int offY = type.offsetY;
      int offZ = type.offsetZ;
      int width = type.width;
      int height = type.height;
      int depth = type.depth;
      NetherFortress.Placed var10000;
      switch (facing) {
         case 0:
            var10000 = new NetherFortress.Placed(type, x + offX, y + offY, z - depth + 1 + offZ, x + width - 1 + offX, y + height - 1 + offY, z + offZ, facing, genDepth);
            break;
         case 1:
            var10000 = new NetherFortress.Placed(type, x + offZ, y + offY, z + offX, x + depth - 1 + offZ, y + height - 1 + offY, z + width - 1 + offX, facing, genDepth);
            break;
         case 2:
         default:
            var10000 = new NetherFortress.Placed(type, x + offX, y + offY, z + offZ, x + width - 1 + offX, y + height - 1 + offY, z + depth - 1 + offZ, facing, genDepth);
            break;
         case 3:
            var10000 = new NetherFortress.Placed(type, x - depth + 1 + offZ, y + offY, z + offX, x + offZ, y + height - 1 + offY, z + width - 1 + offX, facing, genDepth);
      }

      return var10000;
   }

   private static void moveInsideHeights(NetherFortress.Build build, Random random) {
      int lowest = Integer.MAX_VALUE;
      int highest = Integer.MIN_VALUE;

      for(NetherFortress.Placed piece : build.placed) {
         lowest = Math.min(lowest, piece.minY());
         highest = Math.max(highest, piece.maxY());
      }

      int slack = 23 - (highest - lowest + 1);
      int target = slack > 1 ? 48 + random.nextInt(slack) : 48;
      int shift = target - lowest;
      if (shift != 0) {
         for(int i = 0; i < build.placed.size(); ++i) {
            NetherFortress.Placed piece = (NetherFortress.Placed)build.placed.get(i);
            build.placed.set(i, new NetherFortress.Placed(piece.type(), piece.minX(), piece.minY() + shift, piece.minZ(), piece.maxX(), piece.maxY() + shift, piece.maxZ(), piece.facing(), piece.genDepth()));
         }

      }
   }

   private static Random largeFeatureRandom(long seed, int chunkX, int chunkZ) {
      Random random = new Random(seed);
      long a = random.nextLong();
      long b = random.nextLong();
      random.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ seed);
      return random;
   }

   private static int randomHorizontal(Random random) {
      return random.nextInt(4);
   }

   private static final class Build {
      final Random random;
      final List<NetherFortress.Weight> bridges = NetherFortress.bridgeWeights();
      final List<NetherFortress.Weight> castles = NetherFortress.castleWeights();
      final List<NetherFortress.Placed> placed = new ArrayList();
      final List<NetherFortress.Placed> pending = new ArrayList();
      NetherFortress.Weight previousPiece;
      int startMinX;
      int startMinZ;

      Build(Random random) {
         this.random = random;
      }
   }

   public static final class Layout {
      private final NetherFortress.Placed[] pieces;
      private final int minX;
      private final int minZ;
      private final int maxX;
      private final int maxZ;

      Layout(List<NetherFortress.Placed> pieces) {
         this.pieces = (NetherFortress.Placed[])pieces.toArray(new NetherFortress.Placed[0]);
         int lowX = Integer.MAX_VALUE;
         int lowZ = Integer.MAX_VALUE;
         int highX = Integer.MIN_VALUE;
         int highZ = Integer.MIN_VALUE;

         for(NetherFortress.Placed piece : this.pieces) {
            lowX = Math.min(lowX, piece.minX());
            lowZ = Math.min(lowZ, piece.minZ());
            highX = Math.max(highX, piece.maxX());
            highZ = Math.max(highZ, piece.maxZ());
         }

         this.minX = lowX;
         this.minZ = lowZ;
         this.maxX = highX;
         this.maxZ = highZ;
      }

      public boolean mayCover(int blockX, int blockZ) {
         return blockX >= this.minX && blockX <= this.maxX && blockZ >= this.minZ && blockZ <= this.maxZ;
      }

      public NetherFortress.Placed pieceAt(int blockX, int blockZ) {
         if (!this.mayCover(blockX, blockZ)) {
            return null;
         } else {
            for(NetherFortress.Placed piece : this.pieces) {
               if (piece.covers(blockX, blockZ)) {
                  return piece;
               }
            }

            return null;
         }
      }

      public int size() {
         return this.pieces.length;
      }
   }

   public static enum Piece {
      BRIDGE_STRAIGHT(-1, -3, 0, 5, 10, 19),
      BRIDGE_CROSSING(-8, -3, 0, 19, 10, 19),
      BRIDGE_END_FILLER(-1, -3, 0, 5, 10, 8),
      ROOM_CROSSING(-2, 0, 0, 7, 9, 7),
      STAIRS_ROOM(-2, 0, 0, 7, 11, 7),
      CASTLE_ENTRANCE(-5, -3, 0, 13, 14, 13),
      CASTLE_STALK_ROOM(-5, -3, 0, 13, 14, 13),
      MONSTER_THRONE(-2, 0, 0, 7, 8, 9),
      CORRIDOR_STAIRS(-1, -7, 0, 5, 14, 10),
      CORRIDOR_T_BALCONY(-3, 0, 0, 9, 7, 9),
      SMALL_CORRIDOR(-1, 0, 0, 5, 7, 5),
      SMALL_CORRIDOR_CROSSING(-1, 0, 0, 5, 7, 5),
      SMALL_CORRIDOR_LEFT(-1, 0, 0, 5, 7, 5),
      SMALL_CORRIDOR_RIGHT(-1, 0, 0, 5, 7, 5);

      final int offsetX;
      final int offsetY;
      final int offsetZ;
      final int width;
      final int height;
      final int depth;

      private Piece(int offsetX, int offsetY, int offsetZ, int width, int height, int depth) {
         this.offsetX = offsetX;
         this.offsetY = offsetY;
         this.offsetZ = offsetZ;
         this.width = width;
         this.height = height;
         this.depth = depth;
      }
   }

   public static record Placed(NetherFortress.Piece type, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int facing, int genDepth) {
      boolean covers(int blockX, int blockZ) {
         return blockX >= this.minX && blockX <= this.maxX && blockZ >= this.minZ && blockZ <= this.maxZ;
      }
   }

   private static final class Weight {
      final NetherFortress.Piece type;
      final int weight;
      final int maxPlaceCount;
      final boolean allowInRow;
      int placeCount;

      Weight(NetherFortress.Piece type, int weight, int maxPlaceCount, boolean allowInRow) {
         this.type = type;
         this.weight = weight;
         this.maxPlaceCount = maxPlaceCount;
         this.allowInRow = allowInRow;
      }

      boolean isValid() {
         return this.maxPlaceCount == 0 || this.placeCount < this.maxPlaceCount;
      }
   }
}
