package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import me.cortex.voxy.seedgen.sample.SampleQuality;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public final class StructureCover {
   public static final int NO_GROUND = Integer.MIN_VALUE;
   private static final int MAX_SITES = 16;
   private static final StructureCover.Placement[] NOTHING = new StructureCover.Placement[0];
   private final SeedColumnSampler sampler;
   private final long seed;
   private final int minY;
   private final int seaLevel;
   private final StructureCover.Sites sites;
   private final ModStructures.World mods;
   private final List<ModStructures.Placement> modPieces = new ArrayList();
   private final List<StructureCover.Placement> solving = new ArrayList();
   private final TreeTemplate[] templates = new TreeTemplate[16];
   private final int[] centreX = new int[16];
   private final int[] centreZ = new int[16];
   private final int[] bases = new int[16];
   private final int[] rotations = new int[16];
   private int siteCount;
   private static final int[] FLATNESS_PROBES = new int[]{-10, 0, 10, 0, 0, -10, 0, 10, -7, -7, 7, 7, -7, 7, 7, -7};
   private static final int MAX_GROUND_VARIATION = 6;
   private static final int VILLAGE_HOUSES = 10;
   private static final int VILLAGE_INNER_RADIUS = 14;
   private static final int VILLAGE_OUTER_RADIUS = 44;
   private static final int VILLAGE_MAX_STEP = 5;
   private final StructureCover.Merged merged = new StructureCover.Merged();
   private static final int CELL = 16;
   private int gridX;
   private int gridZ;
   private int gridWidth;
   private int gridDepth;
   private final List<IntArrayList> cells = new ArrayList();

   public StructureCover(SeedColumnSampler sampler, long seed, int minY, int seaLevel, StructureCover.Sites sites, ModStructures.World mods) {
      this.sampler = sampler;
      this.seed = seed;
      this.minY = minY;
      this.seaLevel = seaLevel;
      this.sites = sites;
      this.mods = mods;
   }

   public void beginSection(int originX, int originZ, int widthInBlocks) {
      this.beginSection(originX, originZ, widthInBlocks, true);
   }

   public void beginSection(int originX, int originZ, int widthInBlocks, boolean vanillaSites) {
      this.siteCount = 0;
      this.modPieces.clear();
      if (this.mods != null) {
         this.mods.collect(this.sampler, originX, originZ, widthInBlocks, this.modPieces);
         this.index(originX, originZ, widthInBlocks);
      }

      int reach = vanillaSites ? Structures.maxRadius() : 0;
      if (reach > 0) {
         reach += 44;
         int minChunkX = originX - reach >> 4;
         int maxChunkX = originX + widthInBlocks + reach >> 4;
         int minChunkZ = originZ - reach >> 4;
         int maxChunkZ = originZ + widthInBlocks + reach >> 4;

         for(Structures.Set set : Structures.OVERWORLD) {
            if (this.mods == null || this.mods.draws(set)) {
               int minRegionX = Math.floorDiv(minChunkX, set.spacing);
               int maxRegionX = Math.floorDiv(maxChunkX, set.spacing);
               int minRegionZ = Math.floorDiv(minChunkZ, set.spacing);
               int maxRegionZ = Math.floorDiv(maxChunkZ, set.spacing);

               for(int regionZ = minRegionZ; regionZ <= maxRegionZ; ++regionZ) {
                  for(int regionX = minRegionX; regionX <= maxRegionX; ++regionX) {
                     this.consider(set, regionX, regionZ, originX, originZ, widthInBlocks, reach);
                  }
               }
            }
         }

      }
   }

   private void consider(Structures.Set set, int regionX, int regionZ, int originX, int originZ, int widthInBlocks, int reach) {
      if (this.siteCount != 16) {
         long site = Structures.siteInRegion(this.seed, set, regionX, regionZ);
         int x = (Structures.chunkX(site) << 4) + 8;
         int z = (Structures.chunkZ(site) << 4) + 8;
         if (x + reach >= originX && x - reach <= originX + widthInBlocks && z + reach >= originZ && z - reach <= originZ + widthInBlocks) {
            long key = key(set, regionX, regionZ);
            StructureCover.Placement[] placements = this.sites.get(key);
            if (placements == null) {
               placements = this.solve(set, site, x, z);
               this.sites.put(key, placements);
            }

            for(StructureCover.Placement placement : placements) {
               this.add(placement);
            }

         }
      }
   }

   private StructureCover.Placement[] solve(Structures.Set set, long site, int x, int z) {
      if (!Structures.carriesStructure(this.seed, set, Structures.chunkX(site), Structures.chunkZ(site))) {
         return NOTHING;
      } else {
         int surfaceY = this.sampler.surfaceHeight(x, z, SampleQuality.STANDARD, 1);
         Holder<Biome> biome = this.sampler.biome(x, Math.max(surfaceY, this.seaLevel), z);
         if (!Structures.allowedIn(set, biome)) {
            return NOTHING;
         } else if (set != Structures.Set.OCEAN_MONUMENT && !this.isFlatEnough(x, z, surfaceY)) {
            return NOTHING;
         } else {
            this.solving.clear();
            if (set == Structures.Set.VILLAGE) {
               this.addVillage(x, z, surfaceY, biome, site);
            } else {
               this.place(Structures.templateFor(set, biome, site), x, z, surfaceY, rotationFor(site));
            }

            return this.solving.isEmpty() ? NOTHING : (StructureCover.Placement[])this.solving.toArray(NOTHING);
         }
      }
   }

   private static long key(Structures.Set set, int regionX, int regionZ) {
      return (long)set.ordinal() << 56 | ((long)regionX & 268435455L) << 28 | (long)regionZ & 268435455L;
   }

   private void addVillage(int centreBlockX, int centreBlockZ, int centreSurfaceY, Holder<Biome> biome, long site) {
      this.place(Structures.villageCentre(biome, site), centreBlockX, centreBlockZ, centreSurfaceY, rotationFor(site));

      for(int i = 0; i < 10; ++i) {
         long hash = site * -7046029254386353131L + (long)i * -4417276706812531889L;
         double angle = (double)(hash >>> 16 & 65535L) / 65536.0D * Math.PI * 2.0D;
         double distance = 14.0D + (double)(hash >>> 32 & 65535L) / 65536.0D * 30.0D;
         int houseX = centreBlockX + (int)Math.round(Math.cos(angle) * distance);
         int houseZ = centreBlockZ + (int)Math.round(Math.sin(angle) * distance);
         int houseSurfaceY = this.sampler.surfaceHeight(houseX, houseZ, SampleQuality.STANDARD, 1);
         if (Math.abs(houseSurfaceY - centreSurfaceY) <= 5 && this.isFlatEnough(houseX, houseZ, houseSurfaceY)) {
            this.place(Structures.villageHouse(biome, hash), houseX, houseZ, houseSurfaceY, (int)(hash >>> 8) & 3);
         }
      }

   }

   private void place(TreeTemplate template, int x, int z, int surfaceY, int rotation) {
      if (template != null) {
         this.solving.add(new StructureCover.Placement(template, x, z, surfaceY - this.minY + 1, rotation));
      }

   }

   private void add(StructureCover.Placement placement) {
      if (this.siteCount != 16) {
         this.templates[this.siteCount] = placement.template();
         this.centreX[this.siteCount] = placement.x();
         this.centreZ[this.siteCount] = placement.z();
         this.bases[this.siteCount] = placement.base();
         this.rotations[this.siteCount] = placement.rotation();
         ++this.siteCount;
      }
   }

   private static int rotationFor(long site) {
      return (int)(site >>> 13) & 3;
   }

   private boolean isFlatEnough(int x, int z, int surfaceY) {
      int lowest = surfaceY;
      int highest = surfaceY;

      for(int i = 0; i < FLATNESS_PROBES.length; i += 2) {
         int probe = this.sampler.surfaceHeight(x + FLATNESS_PROBES[i], z + FLATNESS_PROBES[i + 1], SampleQuality.STANDARD, 1);
         lowest = Math.min(lowest, probe);
         highest = Math.max(highest, probe);
      }

      return highest - lowest <= 6;
   }

   public void clear() {
      this.siteCount = 0;
      this.modPieces.clear();
   }

   public boolean isEmpty() {
      return this.siteCount == 0 && this.modPieces.isEmpty();
   }

   public TreeTemplate.Column coverAt(int blockX, int blockZ, int surfaceDh, int[] baseOut) {
      return this.coverAt(blockX, blockZ, () -> surfaceDh, baseOut);
   }

   public TreeTemplate.Column coverAt(int blockX, int blockZ, IntSupplier ground, int[] baseOut) {
      for(int i = 0; i < this.siteCount; ++i) {
         TreeTemplate.Column column = this.templates[i].columnAt(this.rotations[i], blockX - this.centreX[i], blockZ - this.centreZ[i]);
         if (column != null) {
            baseOut[0] = this.bases[i];
            return column;
         }
      }

      IntArrayList near = this.modPieces.isEmpty() ? null : this.cellAt(blockX, blockZ);
      if (near != null && !near.isEmpty()) {
         this.merged.clear();

         for(int n = 0; n < near.size(); ++n) {
            ModStructures.Placement piece = (ModStructures.Placement)this.modPieces.get(near.getInt(n));
            if (piece.covers(blockX, blockZ)) {
               int base = piece.y() - this.minY;
               if (piece.followsGround()) {
                  base = ground.getAsInt();
                  if (base == Integer.MIN_VALUE) {
                     continue;
                  }
               }

               TreeTemplate.Column column = piece.capture().columnAt(0, blockX - piece.x(), blockZ - piece.z());
               if (column != null) {
                  this.merged.add(column, base);
               }
            }
         }

         if (this.merged.isEmpty()) {
            return null;
         } else {
            baseOut[0] = 0;
            return this.merged.column();
         }
      } else {
         return null;
      }
   }

   private void index(int originX, int originZ, int widthInBlocks) {
      this.gridX = originX;
      this.gridZ = originZ;
      this.gridWidth = Math.max(1, (widthInBlocks + 16 - 1) / 16);
      this.gridDepth = this.gridWidth;

      while(this.cells.size() < this.gridWidth * this.gridDepth) {
         this.cells.add(new IntArrayList());
      }

      for(int i = 0; i < this.gridWidth * this.gridDepth; ++i) {
         ((IntArrayList)this.cells.get(i)).clear();
      }

      for(int i = 0; i < this.modPieces.size(); ++i) {
         ModStructures.Placement piece = (ModStructures.Placement)this.modPieces.get(i);
         int fromX = Math.max(0, (piece.minX() - this.gridX) / 16);
         int toX = Math.min(this.gridWidth - 1, (piece.maxX() - this.gridX) / 16);
         int fromZ = Math.max(0, (piece.minZ() - this.gridZ) / 16);
         int toZ = Math.min(this.gridDepth - 1, (piece.maxZ() - this.gridZ) / 16);
         if (piece.maxX() >= this.gridX && piece.maxZ() >= this.gridZ) {
            for(int cz = fromZ; cz <= toZ; ++cz) {
               for(int cx = fromX; cx <= toX; ++cx) {
                  ((IntArrayList)this.cells.get(cz * this.gridWidth + cx)).add(i);
               }
            }
         }
      }

   }

   private IntArrayList cellAt(int blockX, int blockZ) {
      int cx = (blockX - this.gridX) / 16;
      int cz = (blockZ - this.gridZ) / 16;
      return blockX >= this.gridX && blockZ >= this.gridZ && cx < this.gridWidth && cz < this.gridDepth ? (IntArrayList)this.cells.get(cz * this.gridWidth + cx) : null;
   }

   private static final class Merged {
      private final TreeMap<Integer, BlockState> blocks = new TreeMap();

      void clear() {
         this.blocks.clear();
      }

      boolean isEmpty() {
         return this.blocks.isEmpty();
      }

      void add(TreeTemplate.Column column, int base) {
         for(TreeTemplate.Span span : column.spans()) {
            for(int y = base + span.bottom(); y < base + span.top(); ++y) {
               this.blocks.put(y, span.state());
            }
         }

      }

      TreeTemplate.Column column() {
         List<TreeTemplate.Span> spans = new ArrayList();
         int runBottom = Integer.MIN_VALUE;
         int previous = Integer.MIN_VALUE;
         BlockState runState = null;

         for(Map.Entry<Integer, BlockState> entry : this.blocks.entrySet()) {
            int y = entry.getKey();
            if (runState == null) {
               runBottom = y;
            } else if (y != previous + 1 || entry.getValue() != runState) {
               spans.add(new TreeTemplate.Span(runBottom, previous + 1, runState));
               runBottom = y;
            }

            runState = (BlockState)entry.getValue();
            previous = y;
         }

         spans.add(new TreeTemplate.Span(runBottom, previous + 1, runState));
         return new TreeTemplate.Column((TreeTemplate.Span[])spans.toArray(new TreeTemplate.Span[0]), previous + 1);
      }
   }

   private static record Placement(TreeTemplate template, int x, int z, int base, int rotation) {
   }

   public static final class Sites {
      private static final int LIMIT = 65536;
      private final ConcurrentHashMap<Long, StructureCover.Placement[]> solved = new ConcurrentHashMap();

      StructureCover.Placement[] get(long key) {
         return (StructureCover.Placement[])this.solved.get(key);
      }

      void put(long key, StructureCover.Placement[] placements) {
         if (this.solved.size() >= 65536) {
            this.solved.clear();
         }

         this.solved.putIfAbsent(key, placements);
      }
   }
}
