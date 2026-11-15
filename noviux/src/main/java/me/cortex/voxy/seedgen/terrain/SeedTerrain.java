package me.cortex.voxy.seedgen.terrain;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.compat.WorldgenCompat;
import me.cortex.voxy.seedgen.sample.LodNoiseContext;
import me.cortex.voxy.seedgen.sample.SampleQuality;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import me.cortex.voxy.seedgen.sample.TerrainLayers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.SurfaceRuleData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;

public final class SeedTerrain implements TileGenerator {
   public static final int MAX_STRIDE = 32768;
   private static final int STRUCTURE_STRIDE_LIMIT = 8;
   private static final int PAINT_STRIDE_LIMIT = 4;
   private static final String LITHOSPHERE_NAMESPACE = "lithosphere";
   private static final AtomicInteger SAMPLERS_BUILT = new AtomicInteger();
   private final long seed;
   private final int minY;
   private final int maxY;
   private final boolean floatingTerrain;
   private static final int EXACT_BERG_STRIDE = 4;
   private final FeatureSites.World placedFeatures;
   private final FrozenOceanIce frozenIce;
   private final ThreadLocal<FrozenOceanIce.Column> iceColumns = ThreadLocal.withInitial(FrozenOceanIce.Column::new);
   private final ThreadLocal<BlockPos.MutableBlockPos> icePositions = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
   private final boolean stackedEnd;
   private static final int MAX_LAYERS = 6;
   private final ThreadLocal<int[]> layerRuns = ThreadLocal.withInitial(() -> new int[12]);
   private final boolean caveTerrain;
   private final OverworldColumns overworld;
   private final Holder<Biome> endBiome;
   private final EndSpikes endSpikes;
   private final NetherColumns.Palette[] netherPalettes;
   private final StructureCover.Sites structureSites = new StructureCover.Sites();
   private final EndFeatures.Cities endCities = new EndFeatures.Cities();
   private final NetherFeatures.Complexes netherComplexes = new NetherFeatures.Complexes();
   private final ThreadLocal<SeedColumnSampler> samplers;
   private final ThreadLocal<ColumnSpans> columns;
   private final ThreadLocal<SurfaceBlocks> palettes = ThreadLocal.withInitial(SurfaceBlocks::new);
   private final ThreadLocal<TreeCover.Canopy> canopies = ThreadLocal.withInitial(TreeCover.Canopy::new);
   private final ThreadLocal<int[]> structureBases = ThreadLocal.withInitial(() -> new int[1]);
   private final ThreadLocal<NetherColumns.Profile> netherProfiles = ThreadLocal.withInitial(NetherColumns.Profile::new);
   private final ThreadLocal<NetherFeatures.Cover> netherCovers = ThreadLocal.withInitial(NetherFeatures.Cover::new);
   private final ThreadLocal<EndFeatures.Cover> endCovers = ThreadLocal.withInitial(EndFeatures.Cover::new);
   private final ThreadLocal<AnchorGround> grounds;
   private final ThreadLocal<StructureCover> structureCovers;
   private final ThreadLocal<NetherGround> netherGrounds;
   private final ThreadLocal<EndGround> endGrounds;
   private final PaintedChunks.World painted;
   private final ThreadLocal<DimensionBiomes> dimensionBiomes;
   private final ThreadLocal<NetherColumns.ReadGround> netherReads = ThreadLocal.withInitial(NetherColumns.ReadGround::new);
   private final ThreadLocal<NetherFeatures.ReadTrees> netherTrees;
   private final ThreadLocal<EndColumns.ReadBiome> endReads;
   private final Map<Holder<Biome>, NetherColumns.Palette> readNetherPalettes = new ConcurrentHashMap();
   private final ThreadLocal<BiomeSurfaces.Cover> covers = ThreadLocal.withInitial(BiomeSurfaces.Cover::new);
   private final ThreadLocal<BlockPos.MutableBlockPos> temperaturePositions = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
   private final BlockState air = Blocks.AIR.defaultBlockState();
   private final BlockState netherrack = Blocks.NETHERRACK.defaultBlockState();
   private final BlockState endStone = Blocks.END_STONE.defaultBlockState();
   private final BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
   private final BlockState lava = Blocks.LAVA.defaultBlockState();
   private final BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
   private final BlockState basalt = Blocks.BASALT.defaultBlockState();
   private final BlockState fire = Blocks.FIRE.defaultBlockState();
   private final BlockState netherBrick = Blocks.NETHER_BRICKS.defaultBlockState();
   private static final boolean COMPILE_DENSITY = !"false".equalsIgnoreCase(System.getProperty("voxyseedgen.compileDensity", "true"));
   private static final int SITE_BIOME_SPACING = 32;

   public long seed() {
      return this.seed;
   }

   private SeedTerrain(long seed, RandomState randomState, NoiseGeneratorSettings settings, BiomeSource biomeSource, int minY, int maxY, boolean floatingTerrain, boolean caveTerrain, Holder<Biome> endBiome, EndSpikes endSpikes, Map<NetherBiomes, Holder<Biome>> netherBiomes, Climate.Sampler worldClimate, ModStructures.World modStructures, PaintedChunks.World painted, TerrainLayers layers, boolean stackedEnd, boolean compiledDensity, FeatureSites.World placedFeatures, FrozenOceanIce frozenIce) {
      this.painted = painted;
      this.placedFeatures = placedFeatures;
      this.frozenIce = frozenIce;
      this.stackedEnd = stackedEnd;
      this.seed = seed;
      this.minY = minY;
      this.maxY = maxY;
      int worldHeight = maxY - minY;
      this.columns = ThreadLocal.withInitial(() -> new ColumnSpans(0, 15, worldHeight));
      this.floatingTerrain = floatingTerrain;
      this.caveTerrain = caveTerrain;
      this.endBiome = endBiome;
      this.endSpikes = endSpikes;
      this.overworld = new OverworldColumns(seed, minY, maxY);
      this.netherPalettes = caveTerrain ? netherPalettes(netherBiomes) : null;
      this.samplers = ThreadLocal.withInitial(() -> {
         long startedAt = System.nanoTime();
         SeedColumnSampler sampler = SeedColumnSampler.create(randomState, settings, biomeSource, layers, compiledDensity);
         long ms = (System.nanoTime() - startedAt) / 1000000L;
         int built = SAMPLERS_BUILT.incrementAndGet();
         if (built == 1 || ms > 200L) {
            VoxySeedGen.LOGGER.debug("Voxy SeedGen built sampler #{} in {}ms (terrain half {}, cave mouths cut after the search: {}, surface search cell {})", new Object[]{built, ms, sampler.hasTerrainDensity() ? "found" : "ABSENT", sampler.hasUncutTerrain() ? "yes" : "no", sampler.preliminaryCellHeight()});
         }

         if (built == 1 && !sampler.hasTerrainDensity()) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen found no cave-free terrain in this world's noise router, neither a terrain/cave split nor a preliminary surface field; terrain is scanned from the world ceiling instead, which costs more per column and draws cave mouths as pits");
         }

         return sampler;
      });
      this.grounds = ThreadLocal.withInitial(() -> new AnchorGround((SeedColumnSampler)this.samplers.get(), (SurfaceBlocks)this.palettes.get(), minY, ((SeedColumnSampler)this.samplers.get()).seaLevel()));
      this.structureCovers = ThreadLocal.withInitial(() -> new StructureCover((SeedColumnSampler)this.samplers.get(), seed, minY, ((SeedColumnSampler)this.samplers.get()).seaLevel(), this.structureSites, modStructures));
      this.netherGrounds = ThreadLocal.withInitial(() -> new NetherGround((SeedColumnSampler)this.samplers.get(), minY, maxY, this.netherComplexes));
      this.endGrounds = ThreadLocal.withInitial(() -> new EndGround((SeedColumnSampler)this.samplers.get(), minY, this.endCities, stackedEnd));
      this.dimensionBiomes = worldClimate == null ? null : ThreadLocal.withInitial(() -> new DimensionBiomes(biomeSource, worldClimate));
      this.netherTrees = ThreadLocal.withInitial(() -> this.dimensionBiomes == null ? null : new NetherFeatures.ReadTrees((NetherGround)this.netherGrounds.get(), (DimensionBiomes)this.dimensionBiomes.get()));
      this.endReads = ThreadLocal.withInitial(() -> this.dimensionBiomes == null ? null : new EndColumns.ReadBiome((EndGround)this.endGrounds.get(), (DimensionBiomes)this.dimensionBiomes.get()));
   }

   private NetherColumns.Palette readNetherPalette(Holder<Biome> biome) {
      return (NetherColumns.Palette)this.readNetherPalettes.computeIfAbsent(biome, (key) -> new NetherColumns.Palette(this.netherrack, this.netherrack, this.netherrack, key));
   }

   public static SeedTerrain createOrNull(ServerLevel level) {
      WorldBasis basis = WorldBasis.of(level);
      if (basis == null) {
         standAside(level.dimension(), level.getChunkSource().getGenerator().getClass().getSimpleName() + " is not noise-based");
         return null;
      } else {
         return createOrNull(basis);
      }
   }

   public static SeedTerrain createOrNull(WorldBasis basis) {
      TreeTemplates.load();
      Structures.load();
      EndFeatures.load();
      NetherFeatures.load();
      NoiseBasedChunkGenerator noiseGenerator = basis.generator();
      LevelHeightAccessor height = LevelHeightAccessor.create(basis.settings().noiseSettings().minY(), basis.settings().noiseSettings().height());
      String farlands = WorldgenCompat.farlandsMod();
      if (farlands != null) {
         standAside(basis.dimension(), farlands + " puts the far lands back by changing how the game's noise loses precision, which cannot be followed from a seed");
         return null;
      } else {
         String foreign = WorldgenCompat.foreignTerrain(noiseGenerator);
         if (foreign != null) {
            standAside(basis.dimension(), foreign + " makes this terrain itself, not from the noise router");
            return null;
         } else {
            String notDrawn = WorldgenCompat.notDrawn(basis.registries(), basis.dimension());
            if (notDrawn != null) {
               standAside(basis.dimension(), notDrawn + " rewrites this Overworld, and its trees do not come out right");
               return null;
            } else {
               String folder = WorldgenCompat.spaceFolder();
               if (folder != null) {
                  standAside(basis.dimension(), folder + " folds this world's space and draws its distant terrain itself");
                  return null;
               } else {
                  NoiseGeneratorSettings settings = basis.settings();
                  int minY = settings.noiseSettings().minY();
                  boolean lithosphere = WorldgenCompat.worldgenNamespaceLoaded(basis.registries(), "lithosphere");
                  SurfaceBlocks.useLithosphereShores(lithosphere, settings.seaLevel());
                  if (lithosphere) {
                     VoxySeedGen.LOGGER.info("Voxy SeedGen: Lithosphere detected, using its stony shore rule");
                  }

                  RandomState randomState = basis.randomState();
                  String overridden = WorldgenCompat.overriddenTerrain(noiseGenerator, height, randomState);
                  if (overridden != null) {
                     standAside(basis.dimension(), overridden);
                     return null;
                  } else {
                     boolean compiledDensity = compiledDensityFor(basis, randomState, settings);
                     SeedColumnSampler probe = SeedColumnSampler.create(randomState, settings, noiseGenerator.getBiomeSource(), (TerrainLayers)null, compiledDensity);
                     String folded = WorldgenCompat.foldedSpace(noiseGenerator, height, randomState, (x, z) -> probe.surfaceHeight(x, z, SampleQuality.EXACT, 1), basis.dimension());
                     if (folded != null) {
                        standAside(basis.dimension(), folded);
                        return null;
                     } else {
                        boolean end = basis.isEnd();
                        boolean nether = basis.isNether();
                        SurfaceRules.RuleSource vanillaRule = basis.isOverworld() ? SurfaceRuleData.overworld() : (nether ? SurfaceRuleData.nether() : (end ? SurfaceRuleData.end() : null));
                        BiomeSurfaces.read(basis.registries(), settings, randomState, noiseGenerator.getBiomeSource().possibleBiomes(), minY, settings.noiseSettings().height(), vanillaRule);
                        BiomeTrees.read(basis.registries(), noiseGenerator.getBiomeSource().possibleBiomes(), minY, minY + settings.noiseSettings().height(), end ? 64 : settings.seaLevel() + 8, noiseGenerator, basis.level());
                        PaintedChunks.World painted = PaintedChunks.read(basis, noiseGenerator, noiseGenerator.getBiomeSource().possibleBiomes(), minY, settings.noiseSettings().height(), settings.seaLevel(), end);
                        Climate.Sampler worldClimate = (end || nether) && DimensionBiomes.hasModdedBiomes(noiseGenerator.getBiomeSource()) ? randomState.sampler() : null;
                        if (worldClimate != null) {
                           VoxySeedGen.LOGGER.info("Voxy SeedGen asks the world for the biomes of {}: a mod adds biomes there", basis.dimensionName());
                        }

                        ModStructures.World modStructures = ModStructures.read(basis, noiseGenerator);
                        FeatureSites.World placedFeatures = FeatureSites.read(noiseGenerator, noiseGenerator.getBiomeSource().possibleBiomes(), basis.seed(), minY, settings.seaLevel(), new TreeGrower.World(noiseGenerator, minY, settings.noiseSettings().height(), basis.level()), basis.dimensionName());
                        FrozenOceanIce frozenIce = FrozenOceanIce.read(randomState, settings, basis.seed());
                        long endProbeAt = System.nanoTime();
                        StringBuilder endShape = new StringBuilder();
                        boolean stackedEnd = end && probe.probeEndNeedsMarching(endShape::append);
                        if (end) {
                           VoxySeedGen.LOGGER.debug("Voxy SeedGen: the End's islands {} ({}, probed in {} ms)", new Object[]{stackedEnd ? "are not vanilla's, so every column is marched for them" : "are vanilla's, drawn from its island field", endShape, (System.nanoTime() - endProbeAt) / 1000000L});
                        }

                        TerrainLayers layers = null;
                        if (basis.isOverworld()) {
                           boolean amplified = noiseGenerator.generatorSettings().is(NoiseGeneratorSettings.AMPLIFIED);
                           long layersProbeAt = System.nanoTime();
                           layers = amplified ? probe.probeLayers() : null;
                           VoxySeedGen.LOGGER.debug("Voxy SeedGen: {} world type, {}{}", new Object[]{amplified ? "Amplified" : "not an Amplified", TerrainLayers.describe(layers), amplified ? " (probed in " + (System.nanoTime() - layersProbeAt) / 1000000L + " ms)" : ""});
                        }

                        return new SeedTerrain(basis.seed(), randomState, settings, noiseGenerator.getBiomeSource(), minY, minY + settings.noiseSettings().height(), end, nether, basis.registries().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_END), EndSpikes.fromSeed(basis.seed()), netherBiomesOf(basis.registries()), worldClimate, modStructures, painted, layers, stackedEnd, compiledDensity, placedFeatures, frozenIce);
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean compiledDensityFor(WorldBasis basis, RandomState randomState, NoiseGeneratorSettings settings) {
      if (!COMPILE_DENSITY) {
         VoxySeedGen.LOGGER.info("Voxy SeedGen samples {} from uncompiled density functions, as asked", basis.dimensionName());
         return false;
      } else {
         long startedAt = System.nanoTime();

         String mismatch;
         try {
            mismatch = LodNoiseContext.compiledMismatch(randomState, settings);
         } catch (StackOverflowError | RuntimeException var8) {
            mismatch = "the compiler failed: " + String.valueOf(var8);
         }

         long ms = (System.nanoTime() - startedAt) / 1000000L;
         if (mismatch != null) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen samples {} from uncompiled density functions: compiled, {} (checked in {} ms)", new Object[]{basis.dimensionName(), mismatch, ms});
            return false;
         } else {
            VoxySeedGen.LOGGER.debug("Voxy SeedGen compiled the density functions of {} (checked in {} ms)", basis.dimensionName(), ms);
            return true;
         }
      }
   }

   private boolean mayHoldSites(SeedColumnSampler sampler, FeatureSites.World sites, int originX, int originZ, int width) {
      int reach = FeatureSites.reach();
      int seaLevel = sampler.seaLevel();

      for(int x = originX - reach; x <= originX + width + reach; x += 32) {
         for(int z = originZ - reach; z <= originZ + width + reach; z += 32) {
            if (sites.mayHold(sampler.biome(x, seaLevel, z))) {
               return true;
            }
         }
      }

      return false;
   }

   private static void standAside(ResourceKey<Level> dimension, String reason) {
      WorldgenCompat.standDown(dimension, reason);
   }

   public int minY() {
      return this.minY;
   }

   public int maxY() {
      return this.maxY;
   }

   public boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
      if (((originX | originZ | width) & 15) != 0) {
         throw new IllegalArgumentException("A tile must cover whole chunks, not " + width + " blocks from " + originX + ", " + originZ);
      } else if (stride >= 1 && stride <= 32768 && Integer.bitCount(stride) == 1) {
         SeedColumnSampler sampler = (SeedColumnSampler)this.samplers.get();
         ColumnSpans column = (ColumnSpans)this.columns.get();
         StructureCover structures = (StructureCover)this.structureCovers.get();
         int[] structureBase = (int[])this.structureBases.get();
         if (settings.structures() && stride <= 8) {
            structures.beginSection(originX, originZ, width, !this.floatingTerrain && !this.caveTerrain);
         } else {
            structures.clear();
         }

         if (this.caveTerrain) {
            NetherColumns.Profile profile = (NetherColumns.Profile)this.netherProfiles.get();
            NetherFeatures.Cover cover = (NetherFeatures.Cover)this.netherCovers.get();
            NetherGround ground = (NetherGround)this.netherGrounds.get();
            DimensionBiomes biomes = this.dimensionBiomes == null ? null : (DimensionBiomes)this.dimensionBiomes.get();
            NetherColumns.ReadGround read = (NetherColumns.ReadGround)this.netherReads.get();
            read.blocks = (state) -> state;
            read.fallback = this.netherrack;
            NetherFeatures.ReadTrees readTrees = (NetherFeatures.ReadTrees)this.netherTrees.get();
            eachColumn(originX, originZ, width, stride, column, sink, (worldX, worldZ) -> {
               NetherColumns.ReadGround columnRead = null;
               NetherFeatures.ReadTrees columnTrees = null;
               NetherBiomes netherBiome;
               NetherColumns.Palette columnPalette;
               if (biomes == null) {
                  netherBiome = NetherBiomes.at(sampler, worldX, worldZ);
                  columnPalette = this.netherPalettes[netherBiome.ordinal()];
               } else {
                  Holder<Biome> biome = biomes.at(worldX, worldZ);
                  BiomeSurfaces.Rule rule = BiomeSurfaces.ruleFor(biome);
                  netherBiome = rule == null ? NetherBiomes.of(biome) : null;
                  if (netherBiome != null) {
                     columnPalette = this.netherPalettes[netherBiome.ordinal()];
                  } else {
                     columnPalette = this.readNetherPalette(biome);
                     columnTrees = readTrees;
                     if (rule != null) {
                        read.rule = rule;
                        read.biome = biome;
                        columnRead = read;
                     }
                  }
               }

               TreeTemplate.Column standing = structures.isEmpty() ? null : structures.coverAt(worldX, worldZ, () -> {
                  int floor = NetherColumns.floorOf(sampler, profile, worldX, worldZ, this.minY, this.maxY);
                  return floor == Integer.MIN_VALUE ? Integer.MIN_VALUE : floor - this.minY;
               }, structureBase);
               NetherColumns.build(column, sampler, profile, ground, netherBiome, cover, (state) -> state, settings, this.seed, worldX, worldZ, this.minY, this.maxY, columnPalette, this.air, this.lava, this.bedrock, this.basalt, this.fire, this.netherBrick, columnRead, columnTrees, standing, standing == null ? 0 : structureBase[0] + this.minY);
            });
            return true;
         } else if (this.floatingTerrain) {
            EndFeatures.Cover cover = (EndFeatures.Cover)this.endCovers.get();
            EndGround ground = (EndGround)this.endGrounds.get();
            if (structures.isEmpty() && EndColumns.sectionIsVoid(sampler, this.seed, originX, originZ, width, stride, this.endSpikes, ground, settings.structures(), this.stackedEnd)) {
               return false;
            } else {
               DimensionBiomes biomes = this.dimensionBiomes == null ? null : (DimensionBiomes)this.dimensionBiomes.get();
               EndColumns.ReadBiome read = (EndColumns.ReadBiome)this.endReads.get();
               eachColumn(originX, originZ, width, stride, column, sink, (worldX, worldZ) -> {
                  Holder<Biome> columnBiome = this.endBiome;
                  EndColumns.ReadBiome columnRead = null;
                  if (biomes != null && (this.stackedEnd || sampler.endIslandValue(worldX, worldZ) > -0.84365D)) {
                     Holder<Biome> biome = biomes.at(worldX, worldZ);
                     columnBiome = biome;
                     if (BiomeSurfaces.covers(biome) || BiomeTrees.covers(biome)) {
                        read.biome = biome;
                        read.rule = BiomeSurfaces.ruleFor(biome);
                        columnRead = read;
                     }
                  }

                  TreeTemplate.Column standing = structures.isEmpty() ? null : structures.coverAt(worldX, worldZ, () -> {
                     int island = sampler.floatingSurfaceHeight(worldX, worldZ);
                     return island < this.minY ? Integer.MIN_VALUE : island - this.minY;
                  }, structureBase);
                  TreeTemplate.Column brushed = this.paintedAt(sampler, worldX, worldZ, stride, settings);
                  EndColumns.build(column, sampler, this.seed, worldX, worldZ, this.minY, this.maxY, this.endStone, this.obsidian, this.air, columnBiome, this.endSpikes, cover, (state) -> state, settings, ground, columnRead, this.stackedEnd, standing, standing == null ? 0 : structureBase[0] + this.minY, brushed);
               });
               return true;
            }
         } else {
            SurfaceBlocks palette = (SurfaceBlocks)this.palettes.get();
            TreeCover.Canopy canopy = (TreeCover.Canopy)this.canopies.get();
            AnchorGround ground = (AnchorGround)this.grounds.get();
            BiomeSurfaces.Cover cover = (BiomeSurfaces.Cover)this.covers.get();
            BlockPos.MutableBlockPos temperature = (BlockPos.MutableBlockPos)this.temperaturePositions.get();
            int[] runs = (int[])this.layerRuns.get();
            FeatureSites.Sites placedSites = this.placedFeatures != null && settings.trees() && stride <= 4 && this.mayHoldSites(sampler, this.placedFeatures, originX, originZ, width) ? this.placedFeatures.in(sampler, originX, originZ, width) : null;
            if (settings.trees() && stride < sampler.cellWidth()) {
               ground.canopies().beginTile(originX, originZ, width);
            } else {
               ground.canopies().endTile();
            }

            eachColumn(originX, originZ, width, stride, column, sink, (worldX, worldZ) -> this.overworld.build(column, sampler, palette, canopy, ground, structures, structureBase, cover, this.paintedAt(sampler, worldX, worldZ, stride, settings), temperature, runs, placedSites, this.frozenIce, (FrozenOceanIce.Column)this.iceColumns.get(), (BlockPos.MutableBlockPos)this.icePositions.get(), worldX, worldZ, stride, settings));
            return true;
         }
      } else {
         throw new IllegalArgumentException("Stride must be a power of two up to 32768, not " + stride);
      }
   }

   private TreeTemplate.Column paintedAt(SeedColumnSampler sampler, int worldX, int worldZ, int stride, TerrainSettings settings) {
      if (this.painted != null && settings.trees() && stride <= 4) {
         TreeTemplate chunk = this.painted.at(sampler, worldX >> 4, worldZ >> 4);
         return chunk == null ? null : chunk.columnAt(0, worldX & 15, worldZ & 15);
      } else {
         return null;
      }
   }

   private static void eachColumn(int originX, int originZ, int width, int stride, ColumnSpans column, SeedTerrain.ColumnSink sink, SeedTerrain.ColumnBuilder builder) {
      if (stride > 16) {
         eachCoarseColumn(originX, originZ, width, stride, column, sink, builder);
      } else {
         int chunks = width >> 4;

         for(int chunkOffsetX = 0; chunkOffsetX < chunks; ++chunkOffsetX) {
            for(int chunkOffsetZ = 0; chunkOffsetZ < chunks; ++chunkOffsetZ) {
               int chunkX = (originX >> 4) + chunkOffsetX;
               int chunkZ = (originZ >> 4) + chunkOffsetZ;
               if (sink.wantsChunk(chunkX, chunkZ)) {
                  for(int x = 0; x < 16; x += stride) {
                     for(int z = 0; z < 16; z += stride) {
                        int worldX = (chunkX << 4) + x;
                        int worldZ = (chunkZ << 4) + z;
                        column.clear();
                        builder.build(worldX, worldZ);
                        sink.column(worldX, worldZ, stride, column);
                     }
                  }

                  sink.chunkFinished(chunkX, chunkZ);
               }
            }
         }

      }
   }

   private static void eachCoarseColumn(int originX, int originZ, int width, int stride, ColumnSpans column, SeedTerrain.ColumnSink sink, SeedTerrain.ColumnBuilder builder) {
      for(int x = 0; x < width; x += stride) {
         for(int z = 0; z < width; z += stride) {
            int worldX = originX + x;
            int worldZ = originZ + z;
            column.clear();
            builder.build(worldX, worldZ);
            sink.column(worldX, worldZ, stride, column);
         }
      }

   }

   private static NetherColumns.Palette[] netherPalettes(Map<NetherBiomes, Holder<Biome>> biomes) {
      BlockState netherrack = Blocks.NETHERRACK.defaultBlockState();
      BlockState soulSoil = Blocks.SOUL_SOIL.defaultBlockState();
      BlockState basalt = Blocks.BASALT.defaultBlockState();
      BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
      BlockState crimson = Blocks.CRIMSON_NYLIUM.defaultBlockState();
      BlockState warped = Blocks.WARPED_NYLIUM.defaultBlockState();
      NetherColumns.Palette[] built = new NetherColumns.Palette[NetherBiomes.values().length];
      built[NetherBiomes.WASTES.ordinal()] = new NetherColumns.Palette(netherrack, netherrack, netherrack, (Holder)biomes.get(NetherBiomes.WASTES));
      built[NetherBiomes.SOUL_SAND_VALLEY.ordinal()] = new NetherColumns.Palette(soulSoil, soulSoil, netherrack, (Holder)biomes.get(NetherBiomes.SOUL_SAND_VALLEY));
      built[NetherBiomes.CRIMSON_FOREST.ordinal()] = new NetherColumns.Palette(crimson, netherrack, netherrack, (Holder)biomes.get(NetherBiomes.CRIMSON_FOREST));
      built[NetherBiomes.WARPED_FOREST.ordinal()] = new NetherColumns.Palette(warped, netherrack, netherrack, (Holder)biomes.get(NetherBiomes.WARPED_FOREST));
      built[NetherBiomes.BASALT_DELTAS.ordinal()] = new NetherColumns.Palette(basalt, basalt, blackstone, (Holder)biomes.get(NetherBiomes.BASALT_DELTAS));
      return built;
   }

   private static Map<NetherBiomes, Holder<Biome>> netherBiomesOf(RegistryAccess registries) {
      HolderLookup.RegistryLookup<Biome> registry = registries.lookupOrThrow(Registries.BIOME);
      EnumMap<NetherBiomes, Holder<Biome>> byBiome = new EnumMap(NetherBiomes.class);
      byBiome.put(NetherBiomes.WASTES, registry.getOrThrow(Biomes.NETHER_WASTES));
      byBiome.put(NetherBiomes.SOUL_SAND_VALLEY, registry.getOrThrow(Biomes.SOUL_SAND_VALLEY));
      byBiome.put(NetherBiomes.CRIMSON_FOREST, registry.getOrThrow(Biomes.CRIMSON_FOREST));
      byBiome.put(NetherBiomes.WARPED_FOREST, registry.getOrThrow(Biomes.WARPED_FOREST));
      byBiome.put(NetherBiomes.BASALT_DELTAS, registry.getOrThrow(Biomes.BASALT_DELTAS));
      return byBiome;
   }

   @FunctionalInterface
   private interface ColumnBuilder {
      void build(int var1, int var2);
   }

   public interface ColumnSink {
      boolean wantsChunk(int var1, int var2);

      void column(int var1, int var2, int var3, ColumnSpans var4);

      void chunkFinished(int var1, int var2);
   }
}
