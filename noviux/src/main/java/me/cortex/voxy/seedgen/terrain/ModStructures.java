package me.cortex.voxy.seedgen.terrain;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

public final class ModStructures {
   private static final String VANILLA = "minecraft";
   private static final int DEFAULT_REACH = 80;
   private static final int MAX_REACH = 256;
   private static final int UNKNOWN_PLACEMENT_CHUNKS = 1024;
   static final int MAX_PLACEMENTS = 8192;
   private static final ModStructures.Placement[] NOTHING = new ModStructures.Placement[0];
   private static final Map<String, Structures.Set> SEEDGEN_DRAWS = Map.of("minecraft:villages", Structures.Set.VILLAGE, "minecraft:desert_pyramids", Structures.Set.DESERT_PYRAMID, "minecraft:jungle_temples", Structures.Set.JUNGLE_TEMPLE, "minecraft:swamp_huts", Structures.Set.SWAMP_HUT, "minecraft:igloos", Structures.Set.IGLOO, "minecraft:woodland_mansions", Structures.Set.WOODLAND_MANSION, "minecraft:ocean_monuments", Structures.Set.OCEAN_MONUMENT, "minecraft:pillager_outposts", Structures.Set.PILLAGER_OUTPOST, "minecraft:end_cities", Structures.Set.END_CITY, "minecraft:nether_complexes", Structures.Set.NETHER_COMPLEX);

   private ModStructures() {
   }

   private static void read(StructureTemplate template, Rotation rotation, List<BlockPos> positions, List<BlockState> states) {
      CompoundTag saved = template.save(new CompoundTag());
      ListTag palette = saved.contains("palette", 9) ? saved.getList("palette", 10) : saved.getList("palettes", 9).getList(0);
      ListTag blocks = saved.getList("blocks", 10);
      BlockState[] baked = new BlockState[palette.size()];

      for(int i = 0; i < baked.length; ++i) {
         baked[i] = TreeTemplate.BlockStates.parse(palette.getCompound(i));
      }

      for(int i = 0; i < blocks.size(); ++i) {
         CompoundTag entry = blocks.getCompound(i);
         if (!entry.isEmpty()) {
            int index = entry.contains("state", 3) ? entry.getInt("state") : -1;
            if (index >= 0 && index < baked.length) {
               BlockState state = baked[index];
               if (isJigsaw(state)) {
                  state = finalState(entry);
               }

               if (state != null && !state.isAir() && !isIgnored(state)) {
                  ListTag pos = entry.getList("pos", 3);
                  if (pos.size() >= 3) {
                     BlockPos turned = StructureTemplate.transform(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), Mirror.NONE, rotation, BlockPos.ZERO);
                     positions.add(turned);
                     states.add(state);
                  }
               }
            }
         }
      }

   }

   private static BlockState finalState(CompoundTag entry) {
      CompoundTag nbt = entry.getCompound("nbt");
      String name = nbt.getString("final_state");
      int properties = name.indexOf(91);
      if (properties > 0) {
         name = name.substring(0, properties);
      }

      if (name.isEmpty()) {
         return null;
      } else {
         CompoundTag block = new CompoundTag();
         block.putString("Name", name);
         return TreeTemplate.BlockStates.parse(block);
      }
   }

   private static boolean isJigsaw(BlockState state) {
      return is(state, "jigsaw");
   }

   private static boolean isIgnored(BlockState state) {
      return is(state, "structure_void") || is(state, "structure_block");
   }

   private static boolean is(BlockState state, String path) {
      ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
      return id != null && "minecraft".equals(id.getNamespace()) && path.equals(id.getPath());
   }

   private static String namespace(StructureSet.StructureSelectionEntry entry) {
      return (String)entry.structure().unwrapKey().map((key) -> key.location().getNamespace()).orElse("minecraft");
   }

   private static String name(StructureSet.StructureSelectionEntry entry) {
      return (String)entry.structure().unwrapKey().map((key) -> key.location().toString()).orElse("a structure");
   }

   public static ModStructures.World read(WorldBasis basis, ChunkGenerator generator) {
      ServerLevel level = basis.level();
      if (level == null) {
         return null;
      } else {
         ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
         List<ModStructures.Set> sets = new ArrayList();
         List<String> names = new ArrayList();
         EnumSet<Structures.Set> taken = EnumSet.noneOf(Structures.Set.class);

         for(Holder<StructureSet> holder : state.possibleStructureSets()) {
            boolean mods = false;

            for(StructureSet.StructureSelectionEntry entry : ((StructureSet)holder.value()).structures()) {
               mods |= !"minecraft".equals(namespace(entry));
            }

            if (mods) {
               sets.add(new ModStructures.Set(sets.size(), holder));
               holder.unwrapKey().ifPresent((key) -> {
                  names.add(key.location().toString());
                  Structures.Set own = (Structures.Set)SEEDGEN_DRAWS.get(key.location().toString());
                  if (own != null) {
                     taken.add(own);
                  }

               });
            }
         }

         if (sets.isEmpty()) {
            return null;
         } else {
            if (!taken.isEmpty()) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen draws {} from their definitions rather than from its own captures: a mod builds into them", taken);
            }

            VoxySeedGen.LOGGER.info("Voxy SeedGen reads {} structure sets of mods in {} from their own definitions: {}", new Object[]{sets.size(), level.dimension().location(), names});
            return new ModStructures.World(level.registryAccess(), generator, generator.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), state, level, state.getLevelSeed(), sets, level.structureManager(), new TreeGrower.World(generator, level.getMinBuildHeight(), level.getHeight(), level), taken, level.dimension());
         }
      }
   }

   public static record Placement(TreeTemplate capture, int x, int y, int z, boolean followsGround, int minX, int maxX, int minZ, int maxZ, boolean fromTemplate) {
      boolean covers(int blockX, int blockZ) {
         return blockX >= this.minX && blockX <= this.maxX && blockZ >= this.minZ && blockZ <= this.maxZ;
      }

      boolean reaches(int originX, int originZ, int widthInBlocks) {
         return this.maxX >= originX && this.minX <= originX + widthInBlocks && this.maxZ >= originZ && this.minZ <= originZ + widthInBlocks;
      }
   }

   private static final class Set {
      final int index;
      final Holder<StructureSet> holder;
      volatile int reach = 80;

      Set(int index, Holder<StructureSet> holder) {
         this.index = index;
         this.holder = holder;
      }
   }

   public static final class World {
      private static final int LIMIT = 65536;
      private final RegistryAccess access;
      private final ChunkGenerator generator;
      private final BiomeSource biomeSource;
      private final RandomState randomState;
      private final StructureTemplateManager templates;
      private final ChunkGeneratorStructureState state;
      private final LevelHeightAccessor height;
      private final ResourceKey<Level> dimension;
      private final long seed;
      private final List<ModStructures.Set> sets;
      private final ConcurrentHashMap<Long, ModStructures.Placement[]> solved = new ConcurrentHashMap();
      private final Map<String, TreeTemplate> captures = new ConcurrentHashMap();
      private final Object layout = new Object();
      private final AtomicLong layoutNanos = new AtomicLong();
      private volatile boolean layoutGivenUp;
      private static final long LAYOUT_BUDGET_NANOS = TimeUnit.SECONDS.toNanos((long)Math.max(1, Integer.getInteger("voxyseedgen.structureLayoutSeconds", 20)));
      private final java.util.Set<String> unread = Collections.synchronizedSet(new HashSet());
      private final StructureManager structures;
      private final TreeGrower.World treeWorld;
      private final EnumSet<Structures.Set> taken;

      public boolean draws(Structures.Set set) {
         return !this.taken.contains(set);
      }

      World(RegistryAccess access, ChunkGenerator generator, BiomeSource biomeSource, RandomState randomState, StructureTemplateManager templates, ChunkGeneratorStructureState state, LevelHeightAccessor height, long seed, List<ModStructures.Set> sets, StructureManager structures, TreeGrower.World treeWorld, EnumSet<Structures.Set> taken, ResourceKey<Level> dimension) {
         this.dimension = dimension;
         this.structures = structures;
         this.treeWorld = treeWorld;
         this.taken = taken;
         this.access = access;
         this.generator = generator;
         this.biomeSource = biomeSource;
         this.randomState = randomState;
         this.templates = templates;
         this.state = state;
         this.height = height;
         this.seed = seed;
         this.sets = sets;
      }

      void collect(SeedColumnSampler sampler, int originX, int originZ, int widthInBlocks, List<ModStructures.Placement> out) {
         for(ModStructures.Set set : this.sets) {
            int reach = set.reach;
            int minChunkX = originX - reach >> 4;
            int maxChunkX = originX + widthInBlocks + reach >> 4;
            int minChunkZ = originZ - reach >> 4;
            int maxChunkZ = originZ + widthInBlocks + reach >> 4;
            StructurePlacement placement = ((StructureSet)set.holder.value()).placement();
            if (placement instanceof RandomSpreadStructurePlacement spread) {
               int spacing = Math.max(1, spread.spacing());
               int minRegionX = Math.floorDiv(minChunkX, spacing);
               int maxRegionX = Math.floorDiv(maxChunkX, spacing);
               int minRegionZ = Math.floorDiv(minChunkZ, spacing);
               int maxRegionZ = Math.floorDiv(maxChunkZ, spacing);

               for(int regionZ = minRegionZ; regionZ <= maxRegionZ; ++regionZ) {
                  for(int regionX = minRegionX; regionX <= maxRegionX; ++regionX) {
                     ChunkPos chunk = spread.getPotentialStructureChunk(this.seed, regionX * spacing, regionZ * spacing);
                     this.consider(sampler, set, chunk.x, chunk.z, originX, originZ, widthInBlocks, out);
                  }
               }
            } else if (placement instanceof ConcentricRingsStructurePlacement rings) {
               for(ChunkPos chunk : this.state.getRingPositionsFor(rings)) {
                  if (chunk.x >= minChunkX && chunk.x <= maxChunkX && chunk.z >= minChunkZ && chunk.z <= maxChunkZ) {
                     this.consider(sampler, set, chunk.x, chunk.z, originX, originZ, widthInBlocks, out);
                  }
               }
            } else if ((long)(maxChunkX - minChunkX + 1) * (long)(maxChunkZ - minChunkZ + 1) <= 1024L) {
               for(int chunkZ = minChunkZ; chunkZ <= maxChunkZ; ++chunkZ) {
                  for(int chunkX = minChunkX; chunkX <= maxChunkX; ++chunkX) {
                     this.consider(sampler, set, chunkX, chunkZ, originX, originZ, widthInBlocks, out);
                  }
               }
            }
         }

      }

      private void consider(SeedColumnSampler sampler, ModStructures.Set set, int chunkX, int chunkZ, int originX, int originZ, int widthInBlocks, List<ModStructures.Placement> out) {
         if (out.size() < 8192) {
            long key = key(set.index, chunkX, chunkZ);
            ModStructures.Placement[] placements = (ModStructures.Placement[])this.solved.get(key);
            if (placements == null) {
               if (this.layoutGivenUp) {
                  return;
               }

               synchronized(this.layout) {
                  placements = (ModStructures.Placement[])this.solved.get(key);
                  if (placements == null) {
                     long startedAt = System.nanoTime();
                     placements = this.solve(sampler, set, new ChunkPos(chunkX, chunkZ));
                     long spent = this.layoutNanos.addAndGet(System.nanoTime() - startedAt);
                     if (spent > LAYOUT_BUDGET_NANOS && !this.layoutGivenUp) {
                        this.layoutGivenUp = true;
                        VoxySeedGen.LOGGER.warn("Voxy SeedGen has laid out this world's structures for {} seconds and distant terrain was waiting on it, so it will not lay out any more of them. The ones already found are still drawn, and the terrain is drawn without the rest. Raise it with -Dvoxyseedgen.structureLayoutSeconds to wait longer.", spent / 1000000000L);
                     }

                     if (placements != null) {
                        if (this.solved.size() >= 65536) {
                           this.solved.clear();
                        }

                        this.solved.put(key, placements);
                     }
                  }
               }
            }

            if (placements != null) {
               for(ModStructures.Placement placement : placements) {
                  if (placement.reaches(originX, originZ, widthInBlocks)) {
                     out.add(placement);
                  }
               }

            }
         }
      }

      private static long key(int set, int chunkX, int chunkZ) {
         return (long)set << 56 | ((long)chunkX & 268435455L) << 28 | (long)chunkZ & 268435455L;
      }

      private ModStructures.Placement[] solve(SeedColumnSampler sampler, ModStructures.Set set, ChunkPos chunk) {
         StructurePlacement placement = ((StructureSet)set.holder.value()).placement();

         try {
            if (!placement.isStructureChunk(this.state, chunk.x, chunk.z)) {
               return ModStructures.NOTHING;
            }
         } catch (RuntimeException var13) {
            this.once(placement.getClass().getSimpleName(), var13);
            return null;
         }

         StructureStart start;
         try {
            start = this.startAt(set, chunk);
         } catch (RuntimeException var12) {
            this.once((String)set.holder.unwrapKey().map((key) -> key.location().toString()).orElse("a structure set"), var12);
            return null;
         }

         if (start == null) {
            return ModStructures.NOTHING;
         } else {
            List<ModStructures.Placement> pieces = new ArrayList();
            int reach = set.reach;

            for(StructurePiece piece : start.getPieces()) {
               ModStructures.Placement drawn = this.drawn(sampler, piece);
               if (drawn != null) {
                  pieces.add(drawn);
                  int corner = Math.max(Math.max(chunk.getMinBlockX() - drawn.minX(), drawn.maxX() - chunk.getMinBlockX()), Math.max(chunk.getMinBlockZ() - drawn.minZ(), drawn.maxZ() - chunk.getMinBlockZ()));
                  reach = Math.max(reach, Math.min(256, corner));
               }
            }

            if (reach > set.reach) {
               set.reach = reach;
            }

            return pieces.isEmpty() ? ModStructures.NOTHING : (ModStructures.Placement[])pieces.toArray(ModStructures.NOTHING);
         }
      }

      private StructureStart startAt(ModStructures.Set set, ChunkPos chunk) {
         List<StructureSet.StructureSelectionEntry> entries = new ArrayList(((StructureSet)set.holder.value()).structures());
         if (entries.size() == 1) {
            return this.generate((StructureSet.StructureSelectionEntry)entries.get(0), chunk);
         } else {
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            random.setLargeFeatureSeed(this.seed, chunk.x, chunk.z);
            int total = 0;

            for(StructureSet.StructureSelectionEntry entry : entries) {
               total += entry.weight();
            }

            while(!entries.isEmpty() && total > 0) {
               int draw = random.nextInt(total);
               int index = 0;

               for(StructureSet.StructureSelectionEntry entry : entries) {
                  draw -= entry.weight();
                  if (draw < 0) {
                     break;
                  }

                  ++index;
               }

               index = Math.min(index, entries.size() - 1);
               StructureSet.StructureSelectionEntry picked = (StructureSet.StructureSelectionEntry)entries.get(index);
               StructureStart start = this.generate(picked, chunk);
               if (start != null) {
                  return start;
               }

               entries.remove(index);
               total -= picked.weight();
            }

            return null;
         }
      }

      private StructureStart generate(StructureSet.StructureSelectionEntry entry, ChunkPos chunk) {
         Structure structure = (Structure)entry.structure().value();
         Predicate<Holder<Biome>> inBiome = structure.biomes()::contains;
         StructureStart start = structure.generate(this.access, this.generator, this.biomeSource, this.randomState, this.templates, this.seed, chunk, 0, this.height, inBiome);
         return start.isValid() ? start : null;
      }

      private ModStructures.Placement drawn(SeedColumnSampler sampler, StructurePiece piece) {
         if (piece instanceof PoolElementStructurePiece pool) {
            StructurePoolElement poolElement = pool.getElement();
            if (poolElement instanceof SinglePoolElement single) {
               ResourceLocation location = this.templateOf(single);
               TreeTemplate capture = location == null ? null : this.capture(location, pool.getRotation());
               if (capture != null) {
                  BlockPos at = pool.getPosition();
                  BoundingBox box = pool.getBoundingBox();
                  boolean followsGround = single.getProjection() == Projection.TERRAIN_MATCHING;
                  return new ModStructures.Placement(capture, at.getX(), at.getY(), at.getZ(), followsGround, box.minX(), box.maxX(), box.minZ(), box.maxZ(), true);
               }
            }
         }

         return this.built(sampler, piece);
      }

      private ModStructures.Placement built(SeedColumnSampler sampler, StructurePiece piece) {
         BoundingBox box = piece.getBoundingBox();
         ChunkPos chunk = new ChunkPos(box.minX() >> 4, box.minZ() >> 4);
         BlockPos corner = new BlockPos(box.minX(), box.minY(), box.minZ());
         RandomSource random = RandomSource.create(this.seed ^ (long)box.minX() * 341873128712L + (long)box.minZ() * 132897987541L);
         String what = piece.getClass().getSimpleName();
         TreeGrower.Grown blocks = TreeGrower.build((level) -> piece.postProcess(level, this.structures, this.generator, random, box, chunk, corner), PaintedChunks.terrain(sampler, this.generator.getSeaLevel()), this.treeWorld, (posx) -> sampler.biome(posx.getX(), posx.getY(), posx.getZ()), this.seed, random, what);
         if (blocks.isEmpty()) {
            if (this.unread.add(what)) {
               VoxySeedGen.LOGGER.info("Voxy SeedGen draws no {}: it placed nothing in a world of its own", what);
            }

            return null;
         } else {
            int lowest = Integer.MAX_VALUE;

            for(BlockPos pos : blocks.positions()) {
               lowest = Math.min(lowest, pos.getY());
            }

            List<BlockPos> positions = new ArrayList(blocks.positions().size());

            for(BlockPos pos : blocks.positions()) {
               positions.add(new BlockPos(pos.getX() - box.minX(), pos.getY() - lowest, pos.getZ() - box.minZ()));
            }

            return new ModStructures.Placement(TreeTemplate.placed(what, positions, blocks.states()), box.minX(), lowest, box.minZ(), false, box.minX(), box.maxX(), box.minZ(), box.maxZ(), false);
         }
      }

      private ResourceLocation templateOf(SinglePoolElement element) {
         JsonElement json = (JsonElement)SinglePoolElement.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, this.access), element).result().orElse(null);
         if (json != null && json.isJsonObject()) {
            JsonElement location = json.getAsJsonObject().get("location");
            return location != null && location.isJsonPrimitive() ? ResourceLocation.tryParse(location.getAsString()) : null;
         } else {
            this.unread.add("single_pool_element");
            return null;
         }
      }

      private TreeTemplate capture(ResourceLocation location, Rotation rotation) {
         String key = String.valueOf(location) + "#" + rotation.ordinal();
         TreeTemplate known = (TreeTemplate)this.captures.get(key);
         if (known != null) {
            return known;
         } else {
            StructureTemplate template = (StructureTemplate)this.templates.get(location).orElse(null);
            if (template == null) {
               this.unread.add(location.toString());
               return null;
            } else {
               List<BlockPos> positions = new ArrayList();
               List<BlockState> states = new ArrayList();
               ModStructures.read(template, rotation, positions, states);
               if (positions.isEmpty()) {
                  return null;
               } else {
                  TreeTemplate capture = TreeTemplate.placed(location.toString(), positions, states);
                  this.captures.put(key, capture);
                  return capture;
               }
            }
         }
      }

      private void once(String what, RuntimeException problem) {
         if (this.unread.add(what)) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not lay out {}: {}", what, problem.toString());
         }

      }

      public java.util.Set<String> unread() {
         return this.unread;
      }
   }
}
