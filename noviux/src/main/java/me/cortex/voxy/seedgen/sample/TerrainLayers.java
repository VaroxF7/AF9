package me.cortex.voxy.seedgen.sample;

public record TerrainLayers(int reachUp, int reachDown) {
   private static final int GRID = 16;
   private static final int SPACING = 181;
   private static final int GAP_SAMPLES = 2;
   private static final int CELLS_BELOW = 8;
   private static final int SAFETY_CELLS = 2;

   public static TerrainLayers probe(SeedHeightSampler heights) {
      int step = heights.cellHeight();
      int minY = heights.minY();
      int top = heights.maxY() - 1;
      int seaLevel = heights.seaLevel();
      int reachUp = 0;
      int reachDown = 0;

      for(int i = 0; i < 16; ++i) {
         for(int j = 0; j < 16; ++j) {
            int x = (i - 8) * 181;
            int z = (j - 8) * 181;
            int estimate = heights.preliminaryHeight(x, z);
            int bottom = Math.max(minY, Math.min(estimate, seaLevel) - 8 * step);
            boolean groundSeen = false;
            int airTop = Integer.MIN_VALUE;

            for(int y = top; y >= bottom; y -= step) {
               if (heights.solidAt(x, y, z)) {
                  if (!groundSeen) {
                     groundSeen = true;
                     reachUp = Math.max(reachUp, y - estimate);
                  } else if (airTop != Integer.MIN_VALUE && airTop - y >= 2 * step && airTop >= seaLevel) {
                     reachDown = Math.max(reachDown, estimate - airTop);
                  }

                  airTop = Integer.MIN_VALUE;
               } else if (groundSeen && airTop == Integer.MIN_VALUE) {
                  airTop = y;
               }
            }
         }
      }

      return new TerrainLayers(reachUp + 2 * step, reachDown + 2 * step);
   }

   public static String describe(TerrainLayers layers) {
      return layers == null ? "one surface per column" : "layered, islands up to " + layers.reachUp() + " blocks above the surface estimate and gaps down to " + layers.reachDown() + " below it";
   }
}
