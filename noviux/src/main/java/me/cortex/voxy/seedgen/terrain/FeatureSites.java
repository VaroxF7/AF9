package me.cortex.voxy.seedgen.terrain;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockStateConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

public final class FeatureSites {
   private static final int REACH = 96;
   private static final int MAX_CHUNKS = 8192;
   private static final int GROWN_LIMIT = 4096;
   private static final int PLACEMENT_LIMIT = 262144;

   static int reach() {
      return 96;
   }

   private FeatureSites() {
   }

   private static Function<BlockPos, Holder<Biome>> biomesAsTheGameAsks(SeedColumnSampler sampler, long seed) {
      BiomeManager manager = new BiomeManager((quartX, quartY, quartZ) -> sampler.biome(quartX << 2, quartY << 2, quartZ << 2), BiomeManager.obfuscateSeed(seed));
      return manager::getBiome;
   }

   public static FeatureSites.World forLevel(ChunkGenerator generator, ServerLevel level, long seed, int minY, int height, int seaLevel) {
      return read(generator, generator.getBiomeSource().possibleBiomes(), seed, minY, seaLevel, new TreeGrower.World(generator, minY, height, level), level.dimension().location().toString());
   }

   public static FeatureSites.World read(ChunkGenerator generator, Iterable<Holder<Biome>> biomes, long seed, int minY, int seaLevel, TreeGrower.World world, String dimension) {
      List<Holder<Biome>> all = new ArrayList();

      for(Holder<Biome> biome : biomes) {
         all.add(biome);
      }

      List<FeatureSorter.StepFeatureData> perStep;
      try {
         Field field = null;

         for(Field candidate : ChunkGenerator.class.getDeclaredFields()) {
            if (Supplier.class.isAssignableFrom(candidate.getType()) && candidate.getName().contains("featuresPerStep")) {
               field = candidate;
               break;
            }
         }

         if (field == null) {
            return null;
         }

         field.setAccessible(true);
         Object read = ((Supplier)field.get(generator)).get();
         perStep = (List)read;
      } catch (RuntimeException | LinkageError | ReflectiveOperationException var20) {
         return null;
      }

      List<FeatureSites.Placed> placed = new ArrayList();
      Set<ResourceKey<Biome>> holders = new HashSet();

      for(Holder<Biome> biome : all) {
         List<HolderSet<PlacedFeature>> steps = ((Biome)biome.value()).getGenerationSettings().features();

         for(int step = 0; step < steps.size() && step < perStep.size(); ++step) {
            for(Holder<PlacedFeature> holder : (HolderSet<PlacedFeature>)steps.get(step)) {
               TreeShape species = stamped((PlacedFeature)holder.value());
               if (species != null) {
                  biome.unwrapKey().ifPresent(holders::add);
                  if (!known(placed, (PlacedFeature)holder.value())) {
                     int index = ((FeatureSorter.StepFeatureData)perStep.get(step)).indexMapping().applyAsInt((PlacedFeature)holder.value());
                     placed.add(new FeatureSites.Placed(species, (PlacedFeature)holder.value(), step, index));
                  }
               }
            }
         }
      }

      if (placed.isEmpty()) {
         return null;
      } else {
         VoxySeedGen.LOGGER.debug("Voxy SeedGen places {} of {}'s features where the world puts them rather than scattering them", placed.size(), dimension);
         return new FeatureSites.World(seed, minY, seaLevel, placed, world, holders);
      }
   }

   private static boolean known(List<FeatureSites.Placed> placed, PlacedFeature feature) {
      for(FeatureSites.Placed candidate : placed) {
         if (candidate.feature() == feature) {
            return true;
         }
      }

      return false;
   }

   private static TreeShape stamped(PlacedFeature placed) {
      ConfiguredFeature<?, ?> configured = (ConfiguredFeature)placed.feature().value();
      if (configured.feature() != Feature.ICEBERG) {
         return null;
      } else {
         FeatureConfiguration var3 = configured.config();
         if (var3 instanceof BlockStateConfiguration) {
            BlockStateConfiguration ice = (BlockStateConfiguration)var3;
            if (ice.state.is(Blocks.BLUE_ICE)) {
               return TreeSpecies.BLUE_ICEBERG;
            }
         }

         return TreeSpecies.ICEBERG;
      }
   }

   private static final class FrozenSurface implements TreeGrower.Terrain {
      private static final BlockState ICE = Blocks.ICE.defaultBlockState();
      private final TreeGrower.Terrain inner;
      private final SeedColumnSampler sampler;
      private final SurfaceBlocks palette;
      private final long seed;
      private final int seaLevel;

      FrozenSurface(TreeGrower.Terrain inner, SeedColumnSampler sampler, SurfaceBlocks palette, long seed, int seaLevel) {
         this.inner = inner;
         this.sampler = sampler;
         this.palette = palette;
         this.seed = seed;
         this.seaLevel = seaLevel;
      }

      public BlockState at(int x, int y, int z) {
         return y == this.seaLevel && this.frozen(x, z) ? ICE : this.inner.at(x, y, z);
      }

      public int surface(Heightmap.Types type, int x, int z) {
         return this.inner.surface(type, x, z);
      }

      private boolean frozen(int x, int z) {
         return this.palette.surfaceFor(this.sampler.biome(x, this.seaLevel, z)).frozenChance() > 0.0F;
      }
   }

   private static record Placed(TreeShape species, PlacedFeature feature, int step, int index) {
   }

   public static record Site(int x, int z, TreeShape species, TreeTemplate built) {
   }

   public static final class Sites {
      static final FeatureSites.Sites NONE = new FeatureSites.Sites(List.of());
      private final int[] x;
      private final int[] z;
      private final TreeShape[] species;
      private final TreeTemplate[] built;

      Sites(List<FeatureSites.Site> sites) {
         this.x = new int[sites.size()];
         this.z = new int[sites.size()];
         this.species = new TreeShape[sites.size()];
         this.built = new TreeTemplate[sites.size()];

         for(int i = 0; i < sites.size(); ++i) {
            FeatureSites.Site site = (FeatureSites.Site)sites.get(i);
            this.x[i] = site.x();
            this.z[i] = site.z();
            this.species[i] = site.species();
            this.built[i] = site.built();
         }

      }

      public boolean isEmpty() {
         return this.x.length == 0;
      }

      public int count() {
         return this.x.length;
      }

      public int x(int index) {
         return this.x[index];
      }

      public int z(int index) {
         return this.z[index];
      }

      public TreeShape species(int index) {
         return this.species[index];
      }

      public TreeTemplate built(int index) {
         return this.built[index];
      }
   }

   public static final class World {
      private final long seed;
      private final int minY;
      private final int seaLevel;
      private final List<FeatureSites.Placed> placed;
      private final Set<ResourceKey<Biome>> holders;
      private final TreeGrower.World world;
      private final ConcurrentHashMap<Long, List<FeatureSites.Site>> grown = new ConcurrentHashMap();
      private final ConcurrentHashMap<Long, List<FeatureSites.Site>> placedIn = new ConcurrentHashMap();
      private final ThreadLocal<FeatureSites.World.Bound> bound = new ThreadLocal();
      private final Set<TreeShape> told = ConcurrentHashMap.newKeySet();

      private World(long seed, int minY, int seaLevel, List<FeatureSites.Placed> placed, TreeGrower.World world, Set<ResourceKey<Biome>> holders) {
         this.seed = seed;
         this.minY = minY;
         this.seaLevel = seaLevel;
         this.placed = placed;
         this.world = world;
         this.holders = holders;
      }

      public boolean mayHold(Holder<Biome> biome) {
         return biome.unwrapKey().map(this.holders::contains).orElse(false);
      }

      public boolean draws(TreeShape species) {
         for(FeatureSites.Placed candidate : this.placed) {
            if (candidate.species() == species) {
               return true;
            }
         }

         return false;
      }

      public FeatureSites.Sites in(SeedColumnSampler sampler, int originX, int originZ, int widthInBlocks) {
         int fromChunkX = originX - 96 >> 4;
         int fromChunkZ = originZ - 96 >> 4;
         int toChunkX = originX + widthInBlocks + 96 >> 4;
         int toChunkZ = originZ + widthInBlocks + 96 >> 4;
         long chunks = (long)(toChunkX - fromChunkX + 1) * (long)(toChunkZ - fromChunkZ + 1);
         if (chunks > 8192L) {
            return null;
         } else {
            List<FeatureSites.Site> found = new ArrayList();
            FeatureSites.World.Bound state = (FeatureSites.World.Bound)this.bound.get();
            if (state == null || state.sampler() != sampler) {
               state = new FeatureSites.World.Bound(sampler, new FeatureSites.FrozenSurface(PaintedChunks.terrain(sampler, this.seaLevel), sampler, new SurfaceBlocks(), this.seed, this.seaLevel), FeatureSites.biomesAsTheGameAsks(sampler, this.seed));
               this.bound.set(state);
            }

            WorldgenRandom random = null;
            PlacementContext[] contexts = null;

            for(int chunkX = fromChunkX; chunkX <= toChunkX; ++chunkX) {
               for(int chunkZ = fromChunkZ; chunkZ <= toChunkZ; ++chunkZ) {
                  long decorated = Long.MIN_VALUE;

                  for(int i = 0; i < this.placed.size(); ++i) {
                     FeatureSites.Placed candidate = (FeatureSites.Placed)this.placed.get(i);
                     long key = key(chunkX, chunkZ, candidate.index());
                     List<FeatureSites.Site> known = (List)this.placedIn.get(key);
                     if (known == null) {
                        if (contexts == null) {
                           random = new WorldgenRandom(new XoroshiroRandomSource(this.seed));
                           WorldGenLevel level = this.level(sampler, random);
                           contexts = new PlacementContext[this.placed.size()];

                           for(int c = 0; c < contexts.length; ++c) {
                              contexts[c] = new PlacementContext(level, this.world.generator(), Optional.of(((FeatureSites.Placed)this.placed.get(c)).feature()));
                           }
                        }

                        if (decorated == Long.MIN_VALUE) {
                           decorated = random.setDecorationSeed(this.seed, chunkX << 4, chunkZ << 4);
                        }

                        random.setFeatureSeed(decorated, candidate.index(), candidate.step());
                        List<FeatureSites.Site> here = new ArrayList();
                        this.place(contexts[i], random, candidate, chunkX, chunkZ, here);
                        known = here.isEmpty() ? List.of() : here;
                        remember(this.placedIn, key, known, 262144);
                     }

                     found.addAll(known);
                  }
               }
            }

            return found.isEmpty() ? FeatureSites.Sites.NONE : new FeatureSites.Sites(found);
         }
      }

      private void place(PlacementContext context, WorldgenRandom random, FeatureSites.Placed candidate, int chunkX, int chunkZ, List<FeatureSites.Site> into) {
         try {
            Stream<BlockPos> positions = Stream.of(new BlockPos(chunkX << 4, this.minY, chunkZ << 4));

            for(PlacementModifier modifier : candidate.feature().placement()) {
               positions = positions.flatMap((pos) -> modifier.getPositions(context, random, pos));
            }

            List<BlockPos> hits = positions.toList();
            if (hits.isEmpty()) {
               return;
            }

            for(FeatureSites.Site site : this.built(candidate, chunkX, chunkZ, hits)) {
               into.add(site);
            }
         } catch (StackOverflowError | LinkageError | RuntimeException var11) {
            if (this.told.add(candidate.species())) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen could not ask where {} goes, so those are scattered as before ({})", candidate.species(), var11.toString());
            }
         }

      }

      private static long key(int chunkX, int chunkZ, int index) {
         return ((long)chunkX << 32 | (long)chunkZ & 4294967295L) * 31L + (long)index;
      }

      private static void remember(ConcurrentHashMap<Long, List<FeatureSites.Site>> memo, long key, List<FeatureSites.Site> sites, int limit) {
         if (memo.size() >= limit) {
            memo.clear();
         }

         memo.put(key, sites);
      }

      private List<FeatureSites.Site> built(FeatureSites.Placed candidate, int chunkX, int chunkZ, List<BlockPos> hits) {
         long key = key(chunkX, chunkZ, candidate.index());
         List<FeatureSites.Site> known = (List)this.grown.get(key);
         if (known != null) {
            return known;
         } else {
            FeatureSites.World.Bound state = (FeatureSites.World.Bound)this.bound.get();
            TreeGrower.Grown blocks = TreeGrower.growPlaced(candidate.feature(), candidate.index(), candidate.step(), state.terrain(), this.world, state.biomes(), this.seed, chunkX, chunkZ);
            List<FeatureSites.Site> sites = new ArrayList(hits.size());
            if (!blocks.positions().isEmpty()) {
               BlockPos anchor = (BlockPos)hits.get(0);
               List<BlockPos> relative = new ArrayList(blocks.positions().size());

               for(BlockPos pos : blocks.positions()) {
                  relative.add(new BlockPos(pos.getX() - anchor.getX(), pos.getY() - this.minY, pos.getZ() - anchor.getZ()));
               }

               sites.add(new FeatureSites.Site(anchor.getX(), anchor.getZ(), candidate.species(), TreeTemplate.placed("iceberg", relative, blocks.states())));
            }

            remember(this.grown, key, sites, 4096);
            return sites;
         }
      }

      private WorldGenLevel level(SeedColumnSampler sampler, WorldgenRandom random) {
         return TreeGrower.placementLevel(PaintedChunks.terrain(sampler, this.seaLevel), this.world, random, (pos) -> sampler.biome(pos.getX(), pos.getY(), pos.getZ()), this.seed);
      }

      private static record Bound(SeedColumnSampler sampler, TreeGrower.Terrain terrain, Function<BlockPos, Holder<Biome>> biomes) {
      }
   }
}
