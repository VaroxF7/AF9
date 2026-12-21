package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectBidirectionalIterator;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.rootplacers.RootPlacer;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.TickPriority;

final class TreeGrower {
   private static final BlockState[] GROUNDS = new BlockState[]{Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.SAND.defaultBlockState(), Blocks.MUD.defaultBlockState(), Blocks.MOSS_BLOCK.defaultBlockState(), Blocks.NETHERRACK.defaultBlockState(), Blocks.CRIMSON_NYLIUM.defaultBlockState(), Blocks.WARPED_NYLIUM.defaultBlockState(), Blocks.SOUL_SOIL.defaultBlockState(), Blocks.END_STONE.defaultBlockState(), Blocks.SNOW_BLOCK.defaultBlockState()};
   private static final Set<String> FAILURES_LOGGED = ConcurrentHashMap.newKeySet();
   private static final int FAILURES_TOLD = 5;

   private static TreeGrower.Terrain floor(final BlockState ground) {
      return new TreeGrower.Terrain() {
         public BlockState at(int x, int y, int z) {
            return y < 0 ? ground : Blocks.AIR.defaultBlockState();
         }

         public int surface(Heightmap.Types type, int x, int z) {
            return 0;
         }
      };
   }

   private TreeGrower() {
   }

   static TreeGrower.Grown grow(ConfiguredFeature<?, ?> feature, Holder<Biome> biome, long seed, BlockState ground, TreeGrower.World world) {
      return grow(feature, biome, seed, ground, world, BlockPos.ZERO);
   }

   static TreeGrower.Grown grow(ConfiguredFeature<?, ?> feature, Holder<Biome> biome, long seed, BlockState ground, TreeGrower.World world, BlockPos origin) {
      if (feature.feature() == Feature.TREE) {
         FeatureConfiguration unsupported = feature.config();
         if (unsupported instanceof TreeConfiguration) {
            TreeConfiguration config = (TreeConfiguration)unsupported;

            try {
               return growTree(config, RandomSource.create(seed));
            } catch (StackOverflowError | LinkageError | RuntimeException var12) {
               return null;
            }
         }
      }

      if (ground != null && !ground.isAir()) {
         TreeGrower.Grown grown = growFeature(feature, biome, ground, RandomSource.create(seed), world, origin);
         if (grown != null && !grown.isEmpty()) {
            return grown;
         }
      }

      for(BlockState other : GROUNDS) {
         if (other != ground) {
            TreeGrower.Grown grown = growFeature(feature, biome, other, RandomSource.create(seed), world, origin);
            if (grown != null && !grown.isEmpty()) {
               return grown;
            }
         }
      }

      return null;
   }

   private static TreeGrower.Grown growTree(TreeConfiguration config, RandomSource random) {
      final TreeGrower.Space space = new TreeGrower.Space(floor(Blocks.GRASS_BLOCK.defaultBlockState()));
      LevelSimulatedReader reader = space.reader();
      int height = config.trunkPlacer.getTreeHeight(random);
      int foliageHeight = config.foliagePlacer.foliageHeight(random, height, config);
      int foliageRadius = config.foliagePlacer.foliageRadius(random, height - foliageHeight);
      BlockPos origin = BlockPos.ZERO;
      BlockPos trunkOrigin = (BlockPos)config.rootPlacer.map((placer) -> placer.getTrunkOrigin(origin, random)).orElse(origin);
      Set<BlockPos> roots = new HashSet();
      Set<BlockPos> logs = new HashSet();
      final Set<BlockPos> leaves = new HashSet();
      BiConsumer<BlockPos, BlockState> rootSetter = (pos, state) -> {
         roots.add(pos.immutable());
         space.set(pos, state);
      };
      BiConsumer<BlockPos, BlockState> logSetter = (pos, state) -> {
         logs.add(pos.immutable());
         space.set(pos, state);
      };
      FoliagePlacer.FoliageSetter leafSetter = new FoliagePlacer.FoliageSetter() {
         public void set(BlockPos pos, BlockState state) {
            leaves.add(pos.immutable());
            space.set(pos, state);
         }

         public boolean isSet(BlockPos pos) {
            return leaves.contains(pos);
         }
      };
      if (config.rootPlacer.isPresent()) {
         try {
            ((RootPlacer)config.rootPlacer.get()).placeRoots(reader, rootSetter, random, origin, trunkOrigin, config);
         } catch (RuntimeException var20) {
            roots.clear();
         }
      }

      for(FoliagePlacer.FoliageAttachment attachment : config.trunkPlacer.placeTrunk(reader, logSetter, random, height, trunkOrigin, config)) {
         config.foliagePlacer.createFoliage(reader, leafSetter, random, config, height, attachment, foliageHeight, foliageRadius);
      }

      if (logs.isEmpty() && leaves.isEmpty()) {
         return null;
      } else {
         if (!config.decorators.isEmpty()) {
            TreeDecorator.Context context = new TreeDecorator.Context(reader, space::set, random, logs, leaves, roots);

            for(TreeDecorator decorator : config.decorators) {
               try {
                  decorator.place(context);
               } catch (RuntimeException var19) {
               }
            }
         }

         return space.grown();
      }
   }

   static WorldGenLevel placementLevel(TreeGrower.Terrain terrain, TreeGrower.World world, RandomSource random, Function<BlockPos, Holder<Biome>> biomes, long seed) {
      return TreeGrower.StandIn.level(new TreeGrower.Space(terrain), random, biomes, world, seed);
   }

   static TreeGrower.Grown growPlaced(PlacedFeature feature, int index, int step, TreeGrower.Terrain terrain, TreeGrower.World world, Function<BlockPos, Holder<Biome>> biomes, long seed, int chunkX, int chunkZ) {
      TreeGrower.Space space = new TreeGrower.Space(terrain);
      WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(seed));
      BlockPos origin = new BlockPos(chunkX << 4, world.minY(), chunkZ << 4);
      long decorated = random.setDecorationSeed(seed, origin.getX(), origin.getZ());
      random.setFeatureSeed(decorated, index, step);
      WorldGenLevel level = TreeGrower.StandIn.level(space, random, biomes, world, seed);

      try {
         feature.placeWithBiomeCheck(level, world.generator(), random, origin);
      } catch (StackOverflowError | LinkageError | RuntimeException var17) {
         return new TreeGrower.Grown(List.of(), List.of());
      }

      return space.painted();
   }

   static TreeGrower.Grown paint(List<Holder<PlacedFeature>> features, TreeGrower.Terrain terrain, TreeGrower.World world, Function<BlockPos, Holder<Biome>> biomes, long seed, int chunkX, int chunkZ) {
      TreeGrower.Space space = new TreeGrower.Space(terrain);
      WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(seed));
      BlockPos origin = new BlockPos(chunkX << 4, 0, chunkZ << 4);
      long decorated = random.setDecorationSeed(seed, origin.getX(), origin.getZ());
      WorldGenLevel level = TreeGrower.StandIn.level(space, random, biomes, world, seed);
      int index = 0;

      for(Holder<PlacedFeature> feature : features) {
         random.setFeatureSeed(decorated, index++, 0);

         try {
            ((PlacedFeature)feature.value()).placeWithBiomeCheck(level, world.generator(), random, origin);
         } catch (StackOverflowError | LinkageError | RuntimeException var19) {
            String id = (String)feature.unwrapKey().map((key) -> key.location().toString()).orElse("a feature");
            if (FAILURES_LOGGED.size() < 5 && FAILURES_LOGGED.add(id)) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen could not paint {} into a chunk in memory ({}); it is left out", id, var19);
            }
         }
      }

      return space.painted();
   }

   static TreeGrower.Grown build(Consumer<WorldGenLevel> builder, TreeGrower.Terrain terrain, TreeGrower.World world, Function<BlockPos, Holder<Biome>> biomes, long seed, RandomSource random, String what) {
      TreeGrower.Space space = new TreeGrower.Space(terrain);

      try {
         builder.accept(TreeGrower.StandIn.level(space, random, biomes, world, seed));
      } catch (StackOverflowError | LinkageError | RuntimeException var10) {
         if (FAILURES_LOGGED.size() < 5 && FAILURES_LOGGED.add(what)) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen could not build {} in memory ({}); it is left out", what, var10);
         }

         return new TreeGrower.Grown(List.of(), List.of());
      }

      return space.painted();
   }

   private static TreeGrower.Grown growFeature(ConfiguredFeature<?, ?> feature, Holder<Biome> biome, BlockState ground, RandomSource random, TreeGrower.World world, BlockPos origin) {
      TreeGrower.Space space = new TreeGrower.Space(floor(ground));

      try {
         WorldGenLevel level = TreeGrower.StandIn.level(space, random, biome, world);
         if (!feature.place(level, world.generator(), random, origin)) {
            return null;
         }
      } catch (StackOverflowError | LinkageError | RuntimeException var10) {
         String id = String.valueOf(BuiltInRegistries.FEATURE.getKey(feature.feature()));
         if (FAILURES_LOGGED.size() < 5 && FAILURES_LOGGED.add(id)) {
            StackTraceElement at = var10.getStackTrace().length > 0 ? var10.getStackTrace()[0] : null;
            VoxySeedGen.LOGGER.info("Voxy SeedGen could not grow a {} in memory ({}{}); it is drawn from its definition instead", new Object[]{id, var10, at == null ? "" : " at " + String.valueOf(at)});
         }

         return null;
      }

      return space.grown();
   }

   static record Grown(List<BlockPos> positions, List<BlockState> states) {
      boolean isEmpty() {
         return this.positions.isEmpty();
      }
   }

   private static class Space {
      private final TreeGrower.Terrain terrain;
      private final Long2ObjectLinkedOpenHashMap<BlockState> placed = new Long2ObjectLinkedOpenHashMap();
      private final Long2IntOpenHashMap tops = new Long2IntOpenHashMap();

      Space(TreeGrower.Terrain terrain) {
         this.terrain = terrain;
         this.tops.defaultReturnValue(Integer.MIN_VALUE);
      }

      BlockState at(BlockPos pos) {
         BlockState state = (BlockState)this.placed.get(pos.asLong());
         return state != null ? state : this.terrain.at(pos.getX(), pos.getY(), pos.getZ());
      }

      void set(BlockPos pos, BlockState state) {
         long key = pos.asLong();
         this.placed.put(key, state);
         if (!state.isAir()) {
            long column = BlockPos.asLong(pos.getX(), 0, pos.getZ());
            this.tops.put(column, Math.max(this.tops.get(column), pos.getY()));
         }

      }

      int surface(Heightmap.Types type, int x, int z) {
         int top = this.tops.get(BlockPos.asLong(x, 0, z));
         return Math.max(this.terrain.surface(type, x, z), top == Integer.MIN_VALUE ? Integer.MIN_VALUE : top + 1);
      }

      LevelSimulatedReader reader() {
         return new LevelSimulatedReader() {
            public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) {
               return test.test(Space.this.at(pos));
            }

            public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) {
               return test.test(Space.this.at(pos).getFluidState());
            }

            public <T extends BlockEntity> Optional<T> getBlockEntity(BlockPos pos, BlockEntityType<T> type) {
               return Optional.empty();
            }

            public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
               return new BlockPos(pos.getX(), Space.this.surface(type, pos.getX(), pos.getZ()), pos.getZ());
            }
         };
      }

      TreeGrower.Grown painted() {
         List<BlockPos> positions = new ArrayList();
         List<BlockState> states = new ArrayList();
         ObjectBidirectionalIterator var3 = this.placed.long2ObjectEntrySet().iterator();

         while(var3.hasNext()) {
            Long2ObjectMap.Entry<BlockState> entry = (Long2ObjectMap.Entry)var3.next();
            if (!((BlockState)entry.getValue()).isAir()) {
               positions.add(BlockPos.of(entry.getLongKey()));
               states.add((BlockState)entry.getValue());
            }
         }

         return new TreeGrower.Grown(positions, states);
      }

      TreeGrower.Grown grown() {
         List<BlockPos> positions = new ArrayList();
         List<BlockState> states = new ArrayList();
         ObjectBidirectionalIterator var3 = this.placed.long2ObjectEntrySet().iterator();

         while(var3.hasNext()) {
            Long2ObjectMap.Entry<BlockState> entry = (Long2ObjectMap.Entry)var3.next();
            BlockPos pos = BlockPos.of(entry.getLongKey());
            if (pos.getY() >= 0 && !((BlockState)entry.getValue()).isAir()) {
               positions.add(pos);
               states.add((BlockState)entry.getValue());
            }
         }

         return new TreeGrower.Grown(positions, states);
      }
   }

   private static final class StandIn implements InvocationHandler {
      private static volatile Map<Method, TreeGrower.StandIn.Call> calls;
      /** the proxy hands over the same Method objects every time: a lookup by identity costs nothing, the equals based map above is only the first answer */
      private static volatile Map<Method, TreeGrower.StandIn.Call> fastCalls = new java.util.IdentityHashMap<>();
      private final TreeGrower.Space space;
      private final RandomSource random;
      private final Function<BlockPos, Holder<Biome>> biomes;
      private final TreeGrower.World world;
      private final long seed;
      private ChunkWorld chunkWorld;
      private TreeGrower.StandIn.Call learning;
      private final Map<Method, TreeGrower.StandIn.Call> learned = new HashMap();
      private static final Set<String> UNANSWERED = ConcurrentHashMap.newKeySet();
      /** a light engine that lights nothing: chunks being decorated are not lit yet, every light value is 0 */
      private static final net.minecraft.world.level.lighting.LevelLightEngine NO_LIGHT = new net.minecraft.world.level.lighting.LevelLightEngine(new net.minecraft.world.level.chunk.LightChunkGetter() {
         public net.minecraft.world.level.chunk.LightChunk getChunkForLighting(int x, int z) {
            return null;
         }

         public net.minecraft.world.level.BlockGetter getLevel() {
            return null;
         }
      }, false, false);

      private StandIn(TreeGrower.Space space, RandomSource random, Function<BlockPos, Holder<Biome>> biomes, TreeGrower.World world, long seed) {
         this.space = space;
         this.random = random;
         this.biomes = biomes;
         this.world = world;
         this.seed = seed;
      }

      static WorldGenLevel level(TreeGrower.Space space, RandomSource random, Holder<Biome> biome, TreeGrower.World world) {
         return level(space, random, (pos) -> biome, world, 0L);
      }

      static WorldGenLevel level(TreeGrower.Space space, RandomSource random, Function<BlockPos, Holder<Biome>> biomes, TreeGrower.World world, long seed) {
         TreeGrower.StandIn handler = new TreeGrower.StandIn(space, random, biomes, world, seed);
         WorldGenLevel level = TreeGrower.StandIn.proxy(handler);
         if (calls == null) {
            synchronized(TreeGrower.StandIn.class) {
               if (calls == null) {
                  calls = handler.recognise(level);
               }
            }
         }

         return level;
      }

      /** the same interfaces for every stand-in, so the proxy class and its Method objects are shared; Source lets the decoration sweeps skip chunk sections that hold none of what they look for */
      private static WorldGenLevel proxy(TreeGrower.StandIn handler) {
         return (WorldGenLevel)Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class[]{WorldGenLevel.class, novigen.worldgen.NovigenSections.Source.class}, handler);
      }

      private Map<Method, TreeGrower.StandIn.Call> recognise(WorldGenLevel level) {
         BlockPos pos = BlockPos.ZERO;
         BlockState air = Blocks.AIR.defaultBlockState();
         this.learn(TreeGrower.StandIn.Call.GET_STATE, () -> level.getBlockState(pos));
         this.learn(TreeGrower.StandIn.Call.GET_FLUID, () -> level.getFluidState(pos));
         this.learn(TreeGrower.StandIn.Call.SET_STATE, () -> level.setBlock(pos, air, 3));
         this.learn(TreeGrower.StandIn.Call.SET_STATE_WITH_LIMIT, () -> level.setBlock(pos, air, 3, 512));
         this.learn(TreeGrower.StandIn.Call.REMOVE, () -> level.removeBlock(pos, false));
         this.learn(TreeGrower.StandIn.Call.DESTROY, () -> level.destroyBlock(pos, false, (Entity)null, 512));
         this.learn(TreeGrower.StandIn.Call.STATE_AT, () -> level.isStateAtPosition(pos, (state) -> true));
         this.learn(TreeGrower.StandIn.Call.FLUID_AT, () -> level.isFluidAtPosition(pos, (state) -> true));
         this.learn(TreeGrower.StandIn.Call.EMPTY, () -> level.isEmptyBlock(pos));
         this.learn(TreeGrower.StandIn.Call.RANDOM, level::getRandom);
         this.learn(TreeGrower.StandIn.Call.MIN_Y, level::getMinBuildHeight);
         this.learn(TreeGrower.StandIn.Call.HEIGHT, level::getHeight);
         this.learn(TreeGrower.StandIn.Call.MAX_Y, level::getMaxBuildHeight);
         this.learn(TreeGrower.StandIn.Call.HEIGHTMAP_POS, () -> level.getHeightmapPos(Types.WORLD_SURFACE_WG, pos));
         this.learn(TreeGrower.StandIn.Call.HEIGHTMAP_Y, () -> level.getHeight(Types.WORLD_SURFACE_WG, 0, 0));
         this.learn(TreeGrower.StandIn.Call.BLOCK_ENTITY, () -> level.getBlockEntity(pos));
         this.learn(TreeGrower.StandIn.Call.TYPED_BLOCK_ENTITY, () -> level.getBlockEntity(pos, BlockEntityType.BEEHIVE));
         this.learn(TreeGrower.StandIn.Call.CAN_WRITE, () -> level.ensureCanWrite(pos));
         this.learn(TreeGrower.StandIn.Call.CLIENT_SIDE, level::isClientSide);
         this.learn(TreeGrower.StandIn.Call.SEED, level::getSeed);
         this.learn(TreeGrower.StandIn.Call.BLOCK_TICKS, level::getBlockTicks);
         this.learn(TreeGrower.StandIn.Call.FLUID_TICKS, level::getFluidTicks);
         this.learn(TreeGrower.StandIn.Call.BIOME, () -> level.getBiome(pos));
         this.learn(TreeGrower.StandIn.Call.CHUNK, () -> level.getChunk(0, 0, ChunkStatus.EMPTY, true));
         this.learn(TreeGrower.StandIn.Call.REGISTRIES, level::registryAccess);
         this.learn(TreeGrower.StandIn.Call.SERVER_LEVEL, level::getLevel);
         this.learn(TreeGrower.StandIn.Call.DIFFICULTY, () -> level.getCurrentDifficultyAt(pos));
         this.learn(TreeGrower.StandIn.Call.SERVER, level::getServer);
         this.learn(TreeGrower.StandIn.Call.LIGHT_ENGINE, level::getLightEngine);
         this.learn(TreeGrower.StandIn.Call.FEATURE_FLAGS, level::enabledFeatures);
         this.learn(TreeGrower.StandIn.Call.DIMENSION, level::dimensionType);
         this.learn(TreeGrower.StandIn.Call.BIOME_MANAGER, level::getBiomeManager);
         this.learn(TreeGrower.StandIn.Call.NOISE_BIOME, () -> level.getUncachedNoiseBiome(0, 0, 0));
         this.learn(TreeGrower.StandIn.Call.TICK, () -> level.scheduleTick(pos, Blocks.AIR, 1));
         this.learn(TreeGrower.StandIn.Call.TICK, () -> level.scheduleTick(pos, Blocks.AIR, 1, TickPriority.NORMAL));
         this.learn(TreeGrower.StandIn.Call.TICK, () -> level.scheduleTick(pos, Fluids.WATER, 1));
         this.learn(TreeGrower.StandIn.Call.TICK, () -> level.scheduleTick(pos, Fluids.WATER, 1, TickPriority.NORMAL));
         this.learning = null;
         Map<Method, TreeGrower.StandIn.Call> identity = new java.util.IdentityHashMap<>(this.learned);
         fastCalls = identity; // read only from here on (the map is replaced, never changed)
         return Map.copyOf(this.learned);
      }

      private void learn(TreeGrower.StandIn.Call call, Runnable invoke) {
         this.learning = call;

         try {
            invoke.run();
         } catch (RuntimeException var4) {
         }

      }

      public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
         if (this.learning != null) {
            this.learned.putIfAbsent(method, this.learning);
            return nothing(method.getReturnType());
         } else {
            TreeGrower.StandIn.Call call = fastCalls.get(method);
            if (call == null) {
               if (method.getDeclaringClass() == novigen.worldgen.NovigenSections.Source.class) {
                  return this.chunkWorld == null ? null : this.chunkWorld.chunk((Integer)args[0], (Integer)args[1]);
               }
               call = (TreeGrower.StandIn.Call)calls.get(method);
            }
            if (call != null) {
               return this.answer(call, args);
            } else {
               switch (method.getName()) {
                  case "hashCode":
                     return System.identityHashCode(proxy);
                  case "equals":
                     return proxy == args[0];
                  case "toString":
                     return "SeedGen's stand-in world";
                  default:
                     if (method.isDefault()) {
                        return InvocationHandler.invokeDefault(proxy, method, args);
                     } else {
                        if (UNANSWERED.add(method.getName())) {
                           VoxySeedGen.LOGGER.info("Voxy SeedGen's stand-in world has no answer for {}, so a feature asking for it grows from its parameters instead", method.getName());
                        }

                        return nothing(method.getReturnType());
                     }
               }
            }
         }
      }

      private Object answer(TreeGrower.StandIn.Call call, Object[] args) {
         Object var10000;
         switch (call.ordinal()) {
            case 0:
               var10000 = this.space.at((BlockPos)args[0]);
               break;
            case 1:
               var10000 = this.space.at((BlockPos)args[0]).getFluidState();
               break;
            case 2:
            case 3:
               this.space.set((BlockPos)args[0], (BlockState)args[1]);
               var10000 = true;
               break;
            case 4:
            case 5:
               this.space.set((BlockPos)args[0], Blocks.AIR.defaultBlockState());
               var10000 = true;
               break;
            case 6:
               var10000 = ((Predicate)args[1]).test(this.space.at((BlockPos)args[0]));
               break;
            case 7:
               var10000 = ((Predicate)args[1]).test(this.space.at((BlockPos)args[0]).getFluidState());
               break;
            case 8:
               var10000 = this.space.at((BlockPos)args[0]).isAir();
               break;
            case 9:
               var10000 = this.random;
               break;
            case 10:
               var10000 = this.world.minY();
               break;
            case 11:
               var10000 = this.world.height();
               break;
            case 12:
               var10000 = this.world.minY() + this.world.height() - 1;
               break;
            case 13:
               BlockPos pos = (BlockPos)args[1];
               var10000 = new BlockPos(pos.getX(), this.space.surface((Heightmap.Types)args[0], pos.getX(), pos.getZ()), pos.getZ());
               break;
            case 14:
               var10000 = this.space.surface((Heightmap.Types)args[0], (Integer)args[1], (Integer)args[2]);
               break;
            case 15:
               var10000 = null;
               break;
            case 16:
               var10000 = Optional.empty();
               break;
            case 17:
               var10000 = true;
               break;
            case 18:
               var10000 = false;
               break;
            case 19:
               var10000 = this.seed;
               break;
            case 20:
            case 21:
               var10000 = BlackholeTickAccess.emptyLevelList();
               break;
            case 22:
               var10000 = (Holder)this.biomes.apply((BlockPos)args[0]);
               break;
            case 23:
               var10000 = null;
               break;
            case 24:
               if (this.chunkWorld != null) {
                  var10000 = this.chunkWorld.chunk((Integer)args[0], (Integer)args[1]);
                  break;
               }
               var10000 = this.world.level() == null ? (this.world.access() == null ? null : new net.minecraft.world.level.chunk.ProtoChunk(new ChunkPos((Integer)args[0], (Integer)args[1]), net.minecraft.world.level.chunk.UpgradeData.EMPTY, net.minecraft.world.level.LevelHeightAccessor.create(this.world.minY(), this.world.height()), this.world.access().registryOrThrow(net.minecraft.core.registries.Registries.BIOME), null)) : new TreeGrower.StandIn.StandInChunk(this.world.level(), new ChunkPos((Integer)args[0], (Integer)args[1]), (Holder)this.biomes.apply(new BlockPos((Integer)args[0] << 4, 0, (Integer)args[1] << 4)));
               break;
            case 25:
               if (this.chunkWorld != null) {
                  var10000 = this.chunkWorld.biomeManager();
                  break;
               }
               var10000 = new BiomeManager((quartX, quartY, quartZ) -> (Holder)this.biomes.apply(new BlockPos(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ))), this.seed);
               break;
            case 26:
               if (this.chunkWorld != null) {
                  var10000 = this.chunkWorld.noiseBiome((Integer)args[0], (Integer)args[1], (Integer)args[2]);
                  break;
               }
               var10000 = (Holder)this.biomes.apply(new BlockPos(QuartPos.toBlock((Integer)args[0]), QuartPos.toBlock((Integer)args[1]), QuartPos.toBlock((Integer)args[2])));
               break;
            case 27:
               var10000 = this.world.level() == null ? this.world.access() : this.world.level().registryAccess();
               break;
            case 28:
               var10000 = this.world.level() == null ? FeatureFlags.DEFAULT_FLAGS : this.world.level().enabledFeatures();
               break;
            case 29:
               var10000 = this.world.level() == null ? null : this.world.level().dimensionType();
               break;
            case 30:
               var10000 = this.world.level();
               break;
            case 31:
               var10000 = new DifficultyInstance(Difficulty.NORMAL, 0L, 0L, 0.0F);
               break;
            case 32:
               var10000 = this.world.level() == null ? null : this.world.level().getServer();
               break;
            case 33:
               var10000 = NO_LIGHT;
               break;
            default:
               throw new IncompatibleClassChangeError();
         }

         return var10000;
      }

      private static Object nothing(Class<?> type) {
         if (type.isPrimitive() && type != Void.TYPE) {
            if (type == Boolean.TYPE) {
               return false;
            } else if (type == Long.TYPE) {
               return 0L;
            } else if (type == Float.TYPE) {
               return 0.0F;
            } else if (type == Double.TYPE) {
               return 0.0D;
            } else if (type == Character.TYPE) {
               return '\u0000';
            } else if (type == Byte.TYPE) {
               return (byte)0;
            } else {
               return type == Short.TYPE ? (short)0 : 0;
            }
         } else {
            return null;
         }
      }

      private static enum Call {
         GET_STATE,
         GET_FLUID,
         SET_STATE,
         SET_STATE_WITH_LIMIT,
         REMOVE,
         DESTROY,
         STATE_AT,
         FLUID_AT,
         EMPTY,
         RANDOM,
         MIN_Y,
         HEIGHT,
         MAX_Y,
         HEIGHTMAP_POS,
         HEIGHTMAP_Y,
         BLOCK_ENTITY,
         TYPED_BLOCK_ENTITY,
         CAN_WRITE,
         CLIENT_SIDE,
         SEED,
         BLOCK_TICKS,
         FLUID_TICKS,
         BIOME,
         TICK,
         CHUNK,
         BIOME_MANAGER,
         NOISE_BIOME,
         REGISTRIES,
         FEATURE_FLAGS,
         DIMENSION,
         SERVER_LEVEL,
         DIFFICULTY,
         SERVER,
         LIGHT_ENGINE;
      }

      private static final class StandInChunk extends EmptyLevelChunk {
         StandInChunk(Level level, ChunkPos pos, Holder<Biome> biome) {
            super(level, pos, biome);
         }

         public void markPosForPostprocessing(BlockPos pos) {
         }
      }
   }

   /** chunks held in memory that a stand-in world reads and writes, as a world generation region does its chunks */
   interface ChunkWorld {
      net.minecraft.world.level.chunk.ChunkAccess chunk(int chunkX, int chunkZ);

      BiomeManager biomeManager();

      Holder<Biome> noiseBiome(int quartX, int quartY, int quartZ);
   }

   private static final class ChunkSpace extends Space {
      private final ChunkWorld chunks;

      ChunkSpace(ChunkWorld chunks) {
         super(null);
         this.chunks = chunks;
      }

      @Override
      BlockState at(BlockPos pos) {
         return this.chunks.chunk(pos.getX() >> 4, pos.getZ() >> 4).getBlockState(pos);
      }

      @Override
      void set(BlockPos pos, BlockState state) {
         this.chunks.chunk(pos.getX() >> 4, pos.getZ() >> 4).setBlockState(pos, state, false);
      }

      @Override
      int surface(Heightmap.Types type, int x, int z) {
         return this.chunks.chunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1;
      }
   }

   /**
    * A stand-in {@code WorldGenLevel} over chunks held in memory: what the real generation region is to a chunk being decorated. Blocks are read from and written to
    * the chunks themselves (their own heightmaps, whatever the chunk status keeps up), biomes come through the real biome manager.
    */
   static WorldGenLevel chunkLevel(ChunkWorld chunks, RandomSource random, World world, long seed) {
      StandIn handler = new StandIn(new ChunkSpace(chunks), random, pos -> chunks.biomeManager().getBiome(pos), world, seed);
      handler.chunkWorld = chunks;
      WorldGenLevel level = TreeGrower.StandIn.proxy(handler);
      if (StandIn.calls == null) {
         synchronized(StandIn.class) {
            if (StandIn.calls == null) {
               StandIn.calls = handler.recognise(level);
            }
         }
      }

      return level;
   }

   interface Terrain {
      BlockState at(int var1, int var2, int var3);

      int surface(Heightmap.Types var1, int var2, int var3);
   }

   static record World(ChunkGenerator generator, int minY, int height, ServerLevel level, net.minecraft.core.RegistryAccess access) {
      World(ChunkGenerator generator, int minY, int height, ServerLevel level) {
         this(generator, minY, height, level, null);
      }
   }
}
