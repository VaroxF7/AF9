package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class SurfaceBlocks {
   private static final BlockState GRASS = state(Blocks.GRASS_BLOCK);
   private static final BlockState DIRT = state(Blocks.DIRT);
   private static final BlockState SAND = state(Blocks.SAND);
   private static final BlockState SANDSTONE = state(Blocks.SANDSTONE);
   private static final BlockState TERRACOTTA = state(Blocks.TERRACOTTA);
   private static final BlockState SNOW = state(Blocks.SNOW_BLOCK);
   private static final BlockState STONE = state(Blocks.STONE);
   private static final BlockState GRAVEL = state(Blocks.GRAVEL);
   private static final BlockState MYCELIUM = state(Blocks.MYCELIUM);
   private static final BlockState PODZOL = state(Blocks.PODZOL);
   private static final BlockState MUD = state(Blocks.MUD);
   private static final BlockState PACKED_ICE = state(Blocks.PACKED_ICE);
   private static final BlockState RED_SAND = state(Blocks.RED_SAND);
   private static final BlockState RED_SANDSTONE = state(Blocks.RED_SANDSTONE);
   private static final BlockState COARSE_DIRT = state(Blocks.COARSE_DIRT);
   private static volatile boolean lithosphereShores;
   private static volatile int lithosphereShoreTop = 63;
   private static final int LITHOSPHERE_SHORE_FLOOR = 11;
   private static final int BADLANDS_RED_SAND_TOP = 75;
   private static final int WOODED_BADLANDS_GRASS_BASE = 105;
   private static final float SNOW_TEMPERATURE = 0.05F;
   private static final float SNOW_CAP_TEMPERATURE = 0.15F;
   private static final int SHALLOW_FEATURE_DEPTH = 3;
   private static final int DEEP_WATER_FEATURE_DEPTH = 64;
   private static final float FROZEN_ICE_COVER = 0.55F;
   private static final int WOODED_BADLANDS_TREE_LINE = 100;
   private static final int RIVER_BANK_BASE = 63;
   private static final TreeCover.Rule OAK_BIRCH_FOREST = TreeCover.Rule.of(8.0D, new TreeSpecies[]{TreeSpecies.OAK, TreeSpecies.BIRCH}, new double[]{3.0D, 1.0D});
   private static final TreeCover.Rule BIRCH_FOREST = TreeCover.Rule.single(10.0D, TreeSpecies.BIRCH);
   private static final TreeCover.Rule DARK_FOREST = TreeCover.Rule.of(16.0D, new TreeSpecies[]{TreeSpecies.DARK_OAK, TreeSpecies.OAK, TreeSpecies.RED_MUSHROOM, TreeSpecies.BROWN_MUSHROOM}, new double[]{10.0D, 5.0D, 1.0D, 1.0D});
   private static final TreeCover.Rule PLAINS = TreeCover.Rule.single(0.03D, TreeSpecies.OAK);
   private static final TreeCover.Rule TAIGA = TreeCover.Rule.single(10.0D, TreeSpecies.SPRUCE);
   private static final TreeCover.Rule OLD_GROWTH_TAIGA = TreeCover.Rule.of(13.0D, new TreeSpecies[]{TreeSpecies.SPRUCE, TreeSpecies.MEGA_SPRUCE}, new double[]{2.0D, 1.0D});
   private static final int KELP_MAX_HEIGHT = 22;
   private static final TreeCover.Rule SAVANNA = TreeCover.Rule.of(1.1D, new TreeSpecies[]{TreeSpecies.ACACIA, TreeSpecies.OAK}, new double[]{4.0D, 1.0D});
   private static final TreeCover.Rule JUNGLE = TreeCover.Rule.of(50.0D, new TreeSpecies[]{TreeSpecies.JUNGLE, TreeSpecies.MEGA_JUNGLE, TreeSpecies.JUNGLE_BUSH}, new double[]{8.0D, 1.0D, 4.0D});
   private static final TreeCover.Rule BAMBOO_JUNGLE = TreeCover.Rule.of(90.0D, new TreeSpecies[]{TreeSpecies.BAMBOO, TreeSpecies.JUNGLE, TreeSpecies.MEGA_JUNGLE}, new double[]{10.0D, 2.0D, 1.0D});
   private static final TreeCover.Rule SPARSE_JUNGLE = TreeCover.Rule.of(2.2D, new TreeSpecies[]{TreeSpecies.JUNGLE, TreeSpecies.JUNGLE_BUSH}, new double[]{2.0D, 1.0D});
   private static final TreeCover.Rule DESERT_CACTUS = TreeCover.Rule.single(0.5D, TreeSpecies.CACTUS);
   private static final TreeCover.Rule BADLANDS_CACTUS = TreeCover.Rule.single(0.22D, TreeSpecies.CACTUS);
   private static final TreeCover.Rule WOODED_BADLANDS = TreeCover.Rule.single(2.5D, TreeSpecies.OAK);
   private static final TreeCover.Rule CHERRY = TreeCover.Rule.single(3.5D, TreeSpecies.CHERRY);
   private static final TreeCover.Rule MANGROVE = TreeCover.Rule.single(25.0D, TreeSpecies.MANGROVE);
   private static final TreeCover.Rule SWAMP = TreeCover.Rule.single(2.2D, TreeSpecies.SWAMP_OAK);
   private static final TreeCover.Rule WINDSWEPT_FOREST = TreeCover.Rule.single(2.5D, TreeSpecies.SPRUCE);
   private static final TreeCover.Rule WINDSWEPT_HILLS = TreeCover.Rule.of(2.0D, new TreeSpecies[]{TreeSpecies.SPRUCE, TreeSpecies.OAK}, new double[]{3.0D, 1.0D});
   private static final TreeCover.Rule ICE_SPIKES = TreeCover.Rule.single(2.5D, TreeSpecies.ICE_SPIKE);
   private static final TreeCover.Rule ICEBERGS = TreeCover.Rule.single(0.35D, TreeSpecies.ICEBERG);
   private static final TreeCover.Rule DEEP_ICEBERGS = TreeCover.Rule.of(0.2D, new TreeSpecies[]{TreeSpecies.ICEBERG, TreeSpecies.BLUE_ICEBERG}, new double[]{3.0D, 1.0D});
   private static final TreeCover.Rule MUSHROOM_FIELDS = TreeCover.Rule.of(2.0D, new TreeSpecies[]{TreeSpecies.ISLAND_RED_MUSHROOM, TreeSpecies.BROWN_MUSHROOM}, new double[]{1.0D, 1.0D});
   private final Reference2ObjectMap<Holder<Biome>, SurfaceBlocks.Surface> cache = new Reference2ObjectOpenHashMap();

   public static void useLithosphereShores(boolean present, int seaLevel) {
      lithosphereShores = present;
      lithosphereShoreTop = seaLevel;
   }

   public SurfaceBlocks.Surface surfaceFor(Holder<Biome> biome) {
      SurfaceBlocks.Surface cached = (SurfaceBlocks.Surface)this.cache.get(biome);
      if (cached != null) {
         return cached;
      } else {
         SurfaceBlocks.Surface resolved = resolve(biome);
         this.cache.put(biome, resolved);
         return resolved;
      }
   }

   private static SurfaceBlocks.Surface resolve(Holder<Biome> biome) {
      SurfaceBlocks.Surface base = resolveBase(biome);
      if (BiomeTrees.covers(biome)) {
         TreeCover.Rule grown = BiomeTrees.ruleFor(biome);
         if (grown != null || !vanilla(biome)) {
            base = base.withTrees(grown);
         }
      }

      if (BiomeSurfaces.covers(biome)) {
         base = base.withRule(BiomeSurfaces.ruleFor(biome));
      }

      if (!vanilla(biome)) {
         base = withWater(base, biome, BiomeTrees.waterFor(biome));
      }

      return base.trees() != null && ((Biome)biome.value()).getBaseTemperature() < 0.15F ? base.withSnowCaps() : base;
   }

   private static boolean vanilla(Holder<Biome> biome) {
      return biome.unwrapKey().map((key) -> "minecraft".equals(key.location().getNamespace())).orElse(true);
   }

   private static SurfaceBlocks.Surface withWater(SurfaceBlocks.Surface base, Holder<Biome> biome, BiomeTrees.Water water) {
      if (!water.any()) {
         return base;
      } else {
         if (water.bergs()) {
            base = base.withFeaturesInWater(64);
         }

         if (water.frozenTop() && ((Biome)biome.value()).getBaseTemperature() < 0.15F) {
            base = base.withFrozenSurface(0.55F);
         }

         if (water.kelp() && base.kelpMaxHeight() == 0) {
            base = base.withKelp(22);
         }

         return base;
      }
   }

   static BlockState tableTop(Holder<Biome> biome) {
      return resolveBase(biome).surface();
   }

   private static SurfaceBlocks.Surface resolveBase(Holder<Biome> biome) {
      if (biome.is(Biomes.DESERT)) {
         return new SurfaceBlocks.Surface(SAND, SANDSTONE, DESERT_CACTUS);
      } else if (biome.is(Biomes.WOODED_BADLANDS)) {
         return (new SurfaceBlocks.Surface(TERRACOTTA, TERRACOTTA, WOODED_BADLANDS)).withBands().treesAbove(100).withElevationBands(new SurfaceBlocks.Surface.Band(Integer.MIN_VALUE, 75, RED_SAND, RED_SANDSTONE, false), new SurfaceBlocks.Surface.Band(105, Integer.MAX_VALUE, GRASS, COARSE_DIRT, false));
      } else if (!biome.is(Biomes.BADLANDS) && !biome.is(Biomes.ERODED_BADLANDS) && !biome.is(BiomeTags.IS_BADLANDS)) {
         if (biome.is(Biomes.JAGGED_PEAKS)) {
            return new SurfaceBlocks.Surface(SNOW, STONE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.STONY_SHORE)) {
            return lithosphereShores ? (new SurfaceBlocks.Surface(STONE, STONE, (TreeCover.Rule)null)).withElevationBands(new SurfaceBlocks.Surface.Band(11, lithosphereShoreTop, SAND, SANDSTONE, false)) : new SurfaceBlocks.Surface(STONE, STONE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.STONY_PEAKS)) {
            return new SurfaceBlocks.Surface(STONE, STONE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.ICE_SPIKES)) {
            return new SurfaceBlocks.Surface(SNOW, PACKED_ICE, ICE_SPIKES);
         } else if (biome.is(Biomes.SNOWY_SLOPES)) {
            return new SurfaceBlocks.Surface(SNOW, STONE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.FROZEN_PEAKS)) {
            return new SurfaceBlocks.Surface(SNOW, PACKED_ICE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.MUSHROOM_FIELDS)) {
            return new SurfaceBlocks.Surface(MYCELIUM, DIRT, MUSHROOM_FIELDS);
         } else if (biome.is(BiomeTags.IS_BEACH)) {
            return new SurfaceBlocks.Surface(SAND, SANDSTONE, (TreeCover.Rule)null);
         } else if (biome.is(Biomes.DEEP_FROZEN_OCEAN)) {
            return (new SurfaceBlocks.Surface(GRAVEL, STONE, DEEP_ICEBERGS)).withFeaturesInWater(64);
         } else if (biome.is(Biomes.FROZEN_OCEAN)) {
            return (new SurfaceBlocks.Surface(GRAVEL, STONE, ICEBERGS)).withFeaturesInWater(64).withFrozenSurface(0.55F);
         } else if (biome.is(Biomes.FROZEN_RIVER)) {
            return (new SurfaceBlocks.Surface(GRAVEL, STONE, (TreeCover.Rule)null)).withFrozenSurface(1.0F);
         } else if (biome.is(Biomes.WARM_OCEAN)) {
            return new SurfaceBlocks.Surface(SAND, SANDSTONE, (TreeCover.Rule)null);
         } else if (!biome.is(Biomes.LUKEWARM_OCEAN) && !biome.is(Biomes.DEEP_LUKEWARM_OCEAN)) {
            if (biome.is(BiomeTags.IS_RIVER)) {
               return (new SurfaceBlocks.Surface(GRAVEL, STONE, (TreeCover.Rule)null)).withElevationBands(new SurfaceBlocks.Surface.Band(63, Integer.MAX_VALUE, GRASS, DIRT, false));
            } else if (biome.is(BiomeTags.IS_OCEAN)) {
               return (new SurfaceBlocks.Surface(GRAVEL, STONE, (TreeCover.Rule)null)).withKelp(22);
            } else if (biome.is(Biomes.DARK_FOREST)) {
               return new SurfaceBlocks.Surface(GRASS, DIRT, DARK_FOREST);
            } else if (!biome.is(Biomes.BIRCH_FOREST) && !biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST)) {
               if (!biome.is(Biomes.OLD_GROWTH_PINE_TAIGA) && !biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA)) {
                  if (biome.is(Biomes.SNOWY_TAIGA)) {
                     return new SurfaceBlocks.Surface(SNOW, DIRT, TAIGA);
                  } else if (biome.is(Biomes.GROVE)) {
                     return new SurfaceBlocks.Surface(SNOW, DIRT, TAIGA);
                  } else if (biome.is(BiomeTags.IS_TAIGA)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, TAIGA);
                  } else if (biome.is(Biomes.BAMBOO_JUNGLE)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, BAMBOO_JUNGLE);
                  } else if (biome.is(Biomes.SPARSE_JUNGLE)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, SPARSE_JUNGLE);
                  } else if (biome.is(BiomeTags.IS_JUNGLE)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, JUNGLE);
                  } else if (biome.is(Biomes.CHERRY_GROVE)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, CHERRY);
                  } else if (biome.is(Biomes.MANGROVE_SWAMP)) {
                     return (new SurfaceBlocks.Surface(MUD, MUD, MANGROVE)).withFeaturesInWater(3);
                  } else if (biome.is(Biomes.SWAMP)) {
                     return (new SurfaceBlocks.Surface(GRASS, DIRT, SWAMP)).withFeaturesInWater(3);
                  } else if (biome.is(Biomes.WINDSWEPT_FOREST)) {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, WINDSWEPT_FOREST);
                  } else if (!biome.is(Biomes.WINDSWEPT_HILLS) && !biome.is(Biomes.WINDSWEPT_GRAVELLY_HILLS)) {
                     if (biome.is(BiomeTags.IS_SAVANNA)) {
                        return new SurfaceBlocks.Surface(GRASS, DIRT, SAVANNA);
                     } else if (biome.is(BiomeTags.IS_FOREST)) {
                        return new SurfaceBlocks.Surface(GRASS, DIRT, OAK_BIRCH_FOREST);
                     } else if (biome.is(Biomes.MEADOW)) {
                        return new SurfaceBlocks.Surface(GRASS, DIRT, (TreeCover.Rule)null);
                     } else {
                        Biome value = (Biome)biome.value();
                        return value.getBaseTemperature() < 0.05F ? new SurfaceBlocks.Surface(SNOW, DIRT, (TreeCover.Rule)null) : new SurfaceBlocks.Surface(GRASS, DIRT, PLAINS);
                     }
                  } else {
                     return new SurfaceBlocks.Surface(GRASS, DIRT, WINDSWEPT_HILLS);
                  }
               } else {
                  return new SurfaceBlocks.Surface(PODZOL, DIRT, OLD_GROWTH_TAIGA);
               }
            } else {
               return new SurfaceBlocks.Surface(GRASS, DIRT, BIRCH_FOREST);
            }
         } else {
            return (new SurfaceBlocks.Surface(SAND, SANDSTONE, (TreeCover.Rule)null)).withKelp(22);
         }
      } else {
         return (new SurfaceBlocks.Surface(TERRACOTTA, TERRACOTTA, BADLANDS_CACTUS)).withBands().withElevationBands(new SurfaceBlocks.Surface.Band(Integer.MIN_VALUE, 75, RED_SAND, RED_SANDSTONE, false));
      }
   }

   private static BlockState state(Block block) {
      return block.defaultBlockState();
   }

   public static record Surface(BlockState surface, BlockState filler, TreeCover.Rule trees, boolean snowCapped, boolean banded, int minTreeY, int maxFeatureWaterDepth, float frozenChance, SurfaceBlocks.Surface.Band[] elevationBands, int kelpMaxHeight, BiomeSurfaces.Rule rule) {
      public static final int ANY_HEIGHT = Integer.MIN_VALUE;
      private static final SurfaceBlocks.Surface.Band[] NO_BANDS = new SurfaceBlocks.Surface.Band[0];

      public Surface(BlockState surface, BlockState filler, TreeCover.Rule trees) {
         this(surface, filler, trees, false, false, Integer.MIN_VALUE, 0, 0.0F, NO_BANDS, 0, (BiomeSurfaces.Rule)null);
      }

      public SurfaceBlocks.Surface withSnowCaps() {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, true, this.banded, this.minTreeY, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withBands() {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, true, this.minTreeY, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface treesAbove(int minY) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, minY, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withFeaturesInWater(int maxDepth) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, this.minTreeY, maxDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withFrozenSurface(float chance) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, this.minTreeY, this.maxFeatureWaterDepth, chance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withKelp(int maxHeight) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, this.minTreeY, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, maxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withElevationBands(SurfaceBlocks.Surface.Band... bands) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, this.minTreeY, this.maxFeatureWaterDepth, this.frozenChance, bands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withTrees(TreeCover.Rule grown) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, grown, this.snowCapped, this.banded, Integer.MIN_VALUE, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, this.rule);
      }

      public SurfaceBlocks.Surface withRule(BiomeSurfaces.Rule read) {
         return new SurfaceBlocks.Surface(this.surface, this.filler, this.trees, this.snowCapped, this.banded, this.minTreeY, this.maxFeatureWaterDepth, this.frozenChance, this.elevationBands, this.kelpMaxHeight, read);
      }

      public BlockState surfaceAt(int y) {
         SurfaceBlocks.Surface.Band band = this.bandAt(y);
         return band != null ? band.surface() : this.surface;
      }

      public BlockState fillerAt(int y) {
         SurfaceBlocks.Surface.Band band = this.bandAt(y);
         return band != null ? band.filler() : this.filler;
      }

      public boolean bandedAt(int y) {
         SurfaceBlocks.Surface.Band band = this.bandAt(y);
         return band != null ? band.banded() : this.banded;
      }

      private SurfaceBlocks.Surface.Band bandAt(int y) {
         for(SurfaceBlocks.Surface.Band band : this.elevationBands) {
            if (band.covers(y)) {
               return band;
            }
         }

         return null;
      }

      public static record Band(int minY, int maxY, BlockState surface, BlockState filler, boolean banded) {
         boolean covers(int y) {
            return y >= this.minY && y <= this.maxY;
         }
      }
   }
}
