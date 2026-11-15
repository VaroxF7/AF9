package me.cortex.voxy.seedgen.terrain;

import java.util.Arrays;
import net.minecraft.util.Mth;

public final class TreeCover {
   public static final int GRID = 5;
   private static final double CHUNK_AREA = 256.0D;
   private static final double CELL_AREA = 25.0D;
   private static final double MAX_CELL_PROBABILITY = 0.9D;
   private static final int STEEP_SPAN = 3;
   private static final int MAX_SLOPE_DROP = 7;
   private static final int KELP_PATCH_SIZE = 40;
   private static final double KELP_PATCH_CHANCE = 0.62D;
   private static final double KELP_DENSITY_IN_PATCH = 0.16D;
   private static final long SALT_KELP_PATCH = -4417276706812531889L;
   private static final long SALT_KELP = 1609587929392839161L;
   private static final long SALT_KELP_HEIGHT = 2870177450012600261L;
   private static final long SALT_VARIANT = 2685821657736338717L;
   private static final long SALT_ROTATION = -8161530843051276573L;
   private static final int ICE_SHEET_MARGIN = 2;
   private static final int FLOE_SIZE = 34;
   private static final int FLOE_FRINGE_SIZE = 5;
   private static final double FLOE_FRINGE_STRENGTH = 0.45D;
   private static final double ICE_SHEET_FRINGE = 7.0D;
   private static final int PLATE_LOBES = 7;
   private static final double PLATE_LOBE_MIN = 0.45D;
   private static final double PLATE_LOBE_MAX = 1.55D;
   private static final long SALT_PLATE_LOBE = -6752110988234923001L;
   private static final long SALT_FROZEN_FRINGE = -7723592293110705685L;
   private static final long SALT_FROZEN = -7046029254386353131L;
   private static final int JITTER = 2;
   private static final int SEARCH_REACH = 10;
   private static volatile double floatingPresenceCeiling;
   private static final long SALT_PRESENT = 7L;
   private static final long SALT_SPECIES = 19L;
   private static final long SALT_HEIGHT = 41L;
   private static final long SALT_JITTER_X = 81L;
   private static final long SALT_JITTER_Z = 113L;
   private static final int ANY_HEIGHT_LOW = Integer.MIN_VALUE;
   private static final int ANY_HEIGHT_HIGH = Integer.MAX_VALUE;
   public static final int NO_GROUND = Integer.MIN_VALUE;

   private TreeCover() {
   }

   public static boolean sample(long seed, int blockX, int blockZ, int surfaceTop, TreeCover.Rule rule, TreeCover.Ground ground, TreeCover.Canopy out) {
      return sample(seed, blockX, blockZ, surfaceTop, rule, ground, out, false);
   }

   public static boolean sample(long seed, int blockX, int blockZ, int surfaceTop, TreeCover.Rule rule, TreeCover.Ground ground, TreeCover.Canopy out, boolean placedExactly) {
      out.clear();
      if (ground == null) {
         return sampleWithin(seed, blockX, blockZ, surfaceTop, rule, (TreeCover.Ground)null, out, 0, placedExactly);
      } else {
         int floating = placedExactly ? 0 : out.floatingRadiusOf(rule);
         int floatingReach = floating > 0 ? floating + 2 : 0;
         TreeCover.TileCanopies canopies = ground.canopies();
         if (canopies != null && canopies.covers(blockX, blockZ)) {
            boolean present = canopies.offerAll(seed, ground, out, blockX, blockZ, Math.max(10, floatingReach), placedExactly);
            if (TreeCheck.sampleThisColumn()) {
               TreeCover.Canopy searched = TreeCheck.searched();
               searched.clear();
               sampleWithin(seed, blockX, blockZ, surfaceTop, (TreeCover.Rule)null, ground, searched, floatingReach, placedExactly);
               TreeCheck.record(blockX, blockZ, out, searched);
            }

            return present;
         } else {
            return sampleWithin(seed, blockX, blockZ, surfaceTop, (TreeCover.Rule)null, ground, out, floatingReach, placedExactly);
         }
      }
   }

   public static void coverFromSites(long seed, int blockX, int blockZ, FeatureSites.Sites sites, TreeCover.Ground ground, int surfaceTop, TreeCover.Canopy out) {
      if (sites != null && !sites.isEmpty()) {
         for(int i = 0; i < sites.count(); ++i) {
            TreeTemplate built = sites.built(i);
            if (built != null) {
               int offsetX = blockX - sites.x(i);
               int offsetZ = blockZ - sites.z(i);
               TreeTemplate.Column column = built.columnAt(0, offsetX, offsetZ);
               if (column != null && (!out.present || column.top() > out.top())) {
                  out.present = true;
                  out.species = sites.species(i);
                  out.template = column;
                  out.templateBase = 0;
               }
            }
         }

      }
   }

   public static boolean nearIcebergSite(long seed, int blockX, int blockZ, TreeCover.Rule rule, FeatureSites.Sites sites) {
      if (rule != null && sites != null && !sites.isEmpty()) {
         int reach = (int)Math.ceil((double)rule.maxReach()) + 2;

         for(int i = 0; i < sites.count(); ++i) {
            TreeShape species = sites.species(i);
            if (species.floats()) {
               int centreX = sites.x(i);
               int centreZ = sites.z(i);
               int offsetX = blockX - centreX;
               int offsetZ = blockZ - centreZ;
               int extension = plateExtension(seed, centreX, centreZ, rule, species);
               if ((double)(offsetX * offsetX + offsetZ * offsetZ) <= plateRadiusSquared(seed, centreX, centreZ, blockX, blockZ, offsetX, offsetZ, reach, extension)) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static int widestFloatingReach() {
      int widest = 0;

      for(TreeSpecies species : TreeSpecies.values()) {
         if (species.floats()) {
            widest = Math.max(widest, (int)Math.ceil((double)TreeTemplates.maxRadiusOf(species) * Math.sqrt(2.0D)));
         }
      }

      return widest > 0 ? widest + 2 : 0;
   }

   private static int floatingRadius(TreeCover.Rule rule) {
      if (rule == null) {
         return 0;
      } else {
         int widest = 0;

         for(TreeShape species : rule.species()) {
            TreeTemplates.Set captures = species.captures();
            if (species.floats() && captures != null) {
               widest = Math.max(widest, (int)Math.ceil((double)captures.maxRadius() * Math.sqrt(2.0D)));
            }
         }

         return widest;
      }
   }

   private static boolean sampleWithin(long seed, int blockX, int blockZ, int surfaceTop, TreeCover.Rule columnRule, TreeCover.Ground ground, TreeCover.Canopy out, int floatingReach, boolean placedExactly) {
      if (columnRule == null && ground == null) {
         return false;
      } else {
         int nearReach = columnRule != null ? (int)Math.ceil((double)columnRule.maxReach()) : 10;
         int reach = Math.max(nearReach, floatingReach);
         int searchCells = Math.max(1, (reach + 2 + 5 - 1) / 5);
         int cellX = Math.floorDiv(blockX, 5);
         int cellZ = Math.floorDiv(blockZ, 5);
         TreeCover.Placements placements = columnRule == null ? ground.placements() : null;

         for(int dz = -searchCells; dz <= searchCells; ++dz) {
            for(int dx = -searchCells; dx <= searchCells; ++dx) {
               int gx = cellX + dx;
               int gz = cellZ + dz;
               float reachX = (float)Math.max(0, Math.abs(blockX - gx * 5) - 2);
               float reachZ = (float)Math.max(0, Math.abs(blockZ - gz * 5) - 2);
               float nearest = reachX * reachX + reachZ * reachZ;
               if (!(nearest > (float)reach * (float)reach)) {
                  boolean far = nearest > (float)nearReach * (float)nearReach;
                  if (!far || !(hash01(seed, gx, gz, 7L) >= floatingPresenceCeiling)) {
                     if (placements != null) {
                        TreeCover.Placement placement = placements.at(seed, gx, gz, ground);
                        if (placement.present && (!far || placement.species.floats()) && (!placedExactly || !placement.species.floats())) {
                           placement.anchor(seed, ground);
                           if (!placement.steep) {
                              offer(out, placement.species, placement.template, placement.rotation, placement.base, placement.trunkTop, blockX, blockZ, placement.centreX, placement.centreZ);
                           }
                        }
                     } else {
                        int centreX = gx * 5 + jitter(seed, gx, gz, 81L);
                        int centreZ = gz * 5 + jitter(seed, gx, gz, 113L);
                        TreeCover.Rule rule = columnRule != null ? columnRule : ground.rulesAt(centreX, centreZ);
                        if (rule != null && !(hash01(seed, gx, gz, 7L) >= rule.cellProbability())) {
                           int picked = rule.pickIndex(hash01(seed, gx, gz, 19L));
                           TreeShape species = rule.species()[picked];
                           if ((!far || species.floats()) && (!placedExactly || !species.floats())) {
                              float offsetX = (float)(blockX - centreX);
                              float offsetZ = (float)(blockZ - centreZ);
                              float radius = (float)Math.sqrt((double)(offsetX * offsetX + offsetZ * offsetZ));
                              int base = ground != null ? ground.surfaceTopAt(centreX, centreZ) : surfaceTop;
                              if (base != Integer.MIN_VALUE || species.floats()) {
                                 if (ground != null && species.floats()) {
                                    base = Math.max(base, ground.waterTop());
                                 } else if (ground != null && tooSteep(ground, centreX, centreZ, base)) {
                                    continue;
                                 }

                                 if (rule.grows(picked, base)) {
                                    TreeTemplates.Set captures = species.captures();
                                    if (captures != null) {
                                       TreeTemplate template = captures.pick(hash01(seed, gx, gz, 2685821657736338717L));
                                       int rotation = (int)(hash01(seed, gx, gz, -8161530843051276573L) * 4.0D);
                                       TreeTemplate.Column column = template.columnAt(rotation, blockX - centreX, blockZ - centreZ);
                                       if (column != null) {
                                          int columnTop = base + column.top();
                                          if (!out.present || columnTop > out.top()) {
                                             out.present = true;
                                             out.species = species;
                                             out.template = column;
                                             out.templateBase = base - species.sinkDepth();
                                          }
                                       }
                                    } else {
                                       float canopyTop = species.canopyTopAt(radius);
                                       boolean overTrunk = radius < 0.75F;
                                       if (!(canopyTop < 0.0F) || overTrunk) {
                                          int trunkTop = base + species.trunkHeightFor((float)hash01(seed, gx, gz, 41L));
                                          int leafTop = trunkTop + Math.round(Math.max(canopyTop, 0.0F));
                                          if (!out.present || leafTop > out.leafTop) {
                                             out.present = true;
                                             out.species = species;
                                             out.trunk = overTrunk;
                                             out.trunkTop = trunkTop;
                                             out.leafBottom = trunkTop + Math.round(species.canopyBottomAt(radius));
                                             out.leafTop = leafTop;
                                          }
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return out.present;
      }
   }

   private static void offer(TreeCover.Canopy out, TreeShape species, TreeTemplate template, int rotation, int base, int trunkTop, int blockX, int blockZ, int centreX, int centreZ) {
      if (template != null) {
         TreeTemplate.Column column = template.columnAt(rotation, blockX - centreX, blockZ - centreZ);
         if (column != null) {
            int columnTop = base + column.top();
            if (!out.present || columnTop > out.top()) {
               out.present = true;
               out.species = species;
               out.template = column;
               out.templateBase = base - species.sinkDepth();
            }
         }
      } else {
         float offsetX = (float)(blockX - centreX);
         float offsetZ = (float)(blockZ - centreZ);
         float radius = (float)Math.sqrt((double)(offsetX * offsetX + offsetZ * offsetZ));
         float canopyTop = species.canopyTopAt(radius);
         boolean overTrunk = radius < 0.75F;
         if (!(canopyTop < 0.0F) || overTrunk) {
            int leafTop = trunkTop + Math.round(Math.max(canopyTop, 0.0F));
            if (!out.present || leafTop > out.leafTop) {
               out.present = true;
               out.species = species;
               out.trunk = overTrunk;
               out.trunkTop = trunkTop;
               out.leafBottom = trunkTop + Math.round(species.canopyBottomAt(radius));
               out.leafTop = leafTop;
            }
         }
      }
   }

   private static int jitter(long seed, int gx, int gz, long salt) {
      return (int)(hash01(seed, gx, gz, salt) * 5.0D) - 2;
   }

   public static boolean nearIceberg(long seed, int blockX, int blockZ, TreeCover.Rule rule, TreeCover.Canopy canopy) {
      boolean near = nearIceberg(seed, blockX, blockZ, rule, canopy, true);
      if (TreeCheck.sampleThisColumn()) {
         TreeCheck.recordIce(blockX, blockZ, near, nearIceberg(seed, blockX, blockZ, rule, canopy, false));
      }

      return near;
   }

   private static boolean nearIceberg(long seed, int blockX, int blockZ, TreeCover.Rule rule, TreeCover.Canopy canopy, boolean bounded) {
      if (rule == null) {
         return false;
      } else {
         int reach = (int)Math.ceil((double)rule.maxReach()) + 2;
         int widestExtension = Math.max(0, floatingRadius(rule) + 2 - (int)Math.ceil((double)rule.maxReach()));
         int furthest = (int)Math.ceil((double)reach * 1.55D + (double)widestExtension + 7.0D);
         int searchCells = Math.max(1, (furthest + 2 + 5 - 1) / 5);
         int cellX = Math.floorDiv(blockX, 5);
         int cellZ = Math.floorDiv(blockZ, 5);
         double probability = rule.cellProbability();

         for(int dz = -searchCells; dz <= searchCells; ++dz) {
            for(int dx = -searchCells; dx <= searchCells; ++dx) {
               int gx = cellX + dx;
               int gz = cellZ + dz;
               if (!(hash01(seed, gx, gz, 7L) >= probability)) {
                  int centreX = gx * 5 + jitter(seed, gx, gz, 81L);
                  int centreZ = gz * 5 + jitter(seed, gx, gz, 113L);
                  int offsetX = blockX - centreX;
                  int offsetZ = blockZ - centreZ;
                  int distanceSquared = offsetX * offsetX + offsetZ * offsetZ;
                  int extension = bounded ? canopy.plateExtension(seed, gx, gz, rule) : plateExtension(seed, gx, gz, rule);
                  if (bounded) {
                     double longest = (double)reach * 1.55D + (double)extension + 7.0D;
                     if ((double)distanceSquared > longest * longest) {
                        continue;
                     }

                     double shortest = (double)reach * 0.45D + (double)extension - 7.0D;
                     if (shortest > 0.0D && (double)distanceSquared <= shortest * shortest) {
                        return true;
                     }
                  }

                  if ((double)distanceSquared <= plateRadiusSquared(seed, gx, gz, blockX, blockZ, offsetX, offsetZ, reach, extension)) {
                     return true;
                  }
               }
            }
         }

         return false;
      }
   }

   private static double plateRadiusSquared(long seed, int gx, int gz, int blockX, int blockZ, int offsetX, int offsetZ, int reach, int extension) {
      double angle = Math.atan2((double)offsetZ, (double)offsetX) + Math.PI;
      double lobe = angle / (Math.PI * 2D) * 7.0D;
      int lobeIndex = (int)Math.floor(lobe);
      double across = smoothstep(lobe - (double)lobeIndex);
      double here = plateLobe(seed, gx, gz, lobeIndex);
      double next = plateLobe(seed, gx, gz, lobeIndex + 1);
      double radius = (double)reach * (here + (next - here) * across) + (double)extension;
      radius += (iceCoverage(seed, blockX, blockZ) - 0.5D) * 7.0D;
      return radius <= 0.0D ? 0.0D : radius * radius;
   }

   private static int plateExtension(long seed, int gx, int gz, TreeCover.Rule rule) {
      return plateExtension(seed, gx, gz, rule, rule.pick(hash01(seed, gx, gz, 19L)));
   }

   private static int plateExtension(long seed, int gx, int gz, TreeCover.Rule rule, TreeShape berg) {
      TreeTemplates.Set captures = berg.captures();
      if (captures == null) {
         return 0;
      } else {
         TreeTemplate template = captures.pick(hash01(seed, gx, gz, 2685821657736338717L));
         return Math.max(0, template.maxRadius() + 2 - (int)Math.ceil((double)rule.maxReach()));
      }
   }

   private static double plateLobe(long seed, int gx, int gz, int lobeIndex) {
      int wrapped = Math.floorMod(lobeIndex, 7);
      double roll = hash01(seed, gx * 7 + wrapped, gz, -6752110988234923001L);
      return 0.45D + roll * 1.1D;
   }

   public static boolean frozen(long seed, int blockX, int blockZ, float chance) {
      if (chance >= 1.0F) {
         return true;
      } else if (chance <= 0.0F) {
         return false;
      } else {
         return iceCoverage(seed, blockX, blockZ) < (double)chance;
      }
   }

   public static int kelpHeight(long seed, int blockX, int blockZ, int maxHeight) {
      int patchX = Math.floorDiv(blockX, 40);
      int patchZ = Math.floorDiv(blockZ, 40);
      if (hash01(seed, patchX, patchZ, -4417276706812531889L) >= 0.62D) {
         return 0;
      } else if (hash01(seed, blockX, blockZ, 1609587929392839161L) >= 0.16D) {
         return 0;
      } else {
         double height = hash01(seed, blockX, blockZ, 2870177450012600261L);
         return Math.max(1, (int)(height * height * (double)maxHeight));
      }
   }

   private static boolean tooSteep(TreeCover.Ground ground, int centreX, int centreZ, int base) {
      int west = ground.surfaceTopAt(centreX - 3, centreZ);
      int east = ground.surfaceTopAt(centreX + 3, centreZ);
      int north = ground.surfaceTopAt(centreX, centreZ - 3);
      int south = ground.surfaceTopAt(centreX, centreZ + 3);
      if (west != Integer.MIN_VALUE && east != Integer.MIN_VALUE && north != Integer.MIN_VALUE && south != Integer.MIN_VALUE) {
         int lowest = Math.min(Math.min(west, east), Math.min(north, south));
         int highest = Math.max(Math.max(west, east), Math.max(north, south));
         return Math.max(highest, base) - Math.min(lowest, base) > 7;
      } else {
         return true;
      }
   }

   private static double iceCoverage(long seed, int blockX, int blockZ) {
      double sheet = smoothNoise01(seed, blockX, blockZ, 34, -7046029254386353131L);
      double fringe = smoothNoise01(seed, blockX, blockZ, 5, -7723592293110705685L);
      return sheet + (fringe - 0.5D) * 0.45D;
   }

   private static double smoothNoise01(long seed, int blockX, int blockZ, int scale, long salt) {
      int cellX = Math.floorDiv(blockX, scale);
      int cellZ = Math.floorDiv(blockZ, scale);
      double fx = smoothstep(((double)blockX - (double)cellX * (double)scale) / (double)scale);
      double fz = smoothstep(((double)blockZ - (double)cellZ * (double)scale) / (double)scale);
      double c00 = hash01(seed, cellX, cellZ, salt);
      double c10 = hash01(seed, cellX + 1, cellZ, salt);
      double c01 = hash01(seed, cellX, cellZ + 1, salt);
      double c11 = hash01(seed, cellX + 1, cellZ + 1, salt);
      double top = c00 + (c10 - c00) * fx;
      double bottom = c01 + (c11 - c01) * fx;
      return top + (bottom - top) * fz;
   }

   private static double smoothstep(double t) {
      return t * t * (3.0D - 2.0D * t);
   }

   private static double hash01(long seed, int gx, int gz, long salt) {
      long h = seed * -7046029254386353131L + salt;
      h ^= (long)gx * -4417276706812531889L;
      h ^= (long)gz * 1609587929392839161L;
      h ^= h >>> 33;
      h *= -49064778989728563L;
      h ^= h >>> 33;
      return (double)(h >>> 11) * (double)1.110223E-16F;
   }

   public static final class Canopy {
      public TreeShape species;
      public boolean present;
      public boolean trunk;
      public int trunkTop;
      public int leafBottom;
      public int leafTop;
      public TreeTemplate.Column template;
      public int templateBase;
      private TreeCover.Rule lastFloatingRule;
      private int lastFloatingRadius;
      private static final int PLATE_SLOTS = 1024;
      private final long[] plateCells = new long[1024];
      private final TreeCover.Rule[] plateRules = new TreeCover.Rule[1024];
      private final int[] plateExtensions = new int[1024];

      int floatingRadiusOf(TreeCover.Rule rule) {
         if (rule != this.lastFloatingRule) {
            this.lastFloatingRadius = TreeCover.floatingRadius(rule);
            this.lastFloatingRule = rule;
         }

         return this.lastFloatingRadius;
      }

      int plateExtension(long seed, int gx, int gz, TreeCover.Rule rule) {
         long cell = (long)gx << 32 | (long)gz & 4294967295L;
         int slot = (int)(cell * -7046029254386353131L >>> 54);
         if (this.plateRules[slot] != rule || this.plateCells[slot] != cell) {
            this.plateCells[slot] = cell;
            this.plateRules[slot] = rule;
            this.plateExtensions[slot] = TreeCover.plateExtension(seed, gx, gz, rule);
         }

         return this.plateExtensions[slot];
      }

      void clear() {
         this.present = false;
         this.trunk = false;
         this.species = null;
         this.template = null;
      }

      int top() {
         return this.template != null ? this.templateBase + this.template.top() : this.leafTop;
      }
   }

   public interface Ground {
      int surfaceTopAt(int var1, int var2);

      int waterTop();

      TreeCover.Rule rulesAt(int var1, int var2);

      default TreeCover.Placements placements() {
         return null;
      }

      default TreeCover.TileCanopies canopies() {
         return null;
      }
   }

   static final class Placement {
      private int gx;
      private int gz;
      private boolean resolved;
      int centreX;
      int centreZ;
      boolean present;
      TreeShape species;
      private TreeCover.Rule rule;
      private int picked;
      private boolean anchored;
      boolean steep;
      int base;
      TreeTemplate template;
      int rotation;
      int trunkTop;

      void resolve(long seed, int gx, int gz, TreeCover.Ground ground) {
         this.gx = gx;
         this.gz = gz;
         this.resolved = true;
         this.anchored = false;
         this.centreX = gx * 5 + TreeCover.jitter(seed, gx, gz, 81L);
         this.centreZ = gz * 5 + TreeCover.jitter(seed, gx, gz, 113L);
         this.rule = ground.rulesAt(this.centreX, this.centreZ);
         this.present = this.rule != null && TreeCover.hash01(seed, gx, gz, 7L) < this.rule.cellProbability();
         this.picked = this.present ? this.rule.pickIndex(TreeCover.hash01(seed, gx, gz, 19L)) : -1;
         this.species = this.present ? this.rule.species()[this.picked] : null;
      }

      void anchor(long seed, TreeCover.Ground ground) {
         if (!this.anchored) {
            this.anchored = true;
            int groundTop = ground.surfaceTopAt(this.centreX, this.centreZ);
            if (groundTop == Integer.MIN_VALUE && !this.species.floats()) {
               this.steep = true;
            } else {
               if (this.species.floats()) {
                  this.base = Math.max(groundTop, ground.waterTop());
                  this.steep = false;
               } else {
                  this.base = groundTop;
                  this.steep = TreeCover.tooSteep(ground, this.centreX, this.centreZ, groundTop);
               }

               this.steep |= !this.rule.grows(this.picked, this.base);
               TreeTemplates.Set captures = this.species.captures();
               if (captures != null) {
                  this.template = captures.pick(TreeCover.hash01(seed, this.gx, this.gz, 2685821657736338717L));
                  this.rotation = (int)(TreeCover.hash01(seed, this.gx, this.gz, -8161530843051276573L) * 4.0D);
               } else {
                  this.template = null;
                  this.trunkTop = this.base + this.species.trunkHeightFor((float)TreeCover.hash01(seed, this.gx, this.gz, 41L));
               }

            }
         }
      }
   }

   public static final class Placements {
      private static final int SLOTS = 4096;
      private final TreeCover.Placement[] slots = new TreeCover.Placement[4096];

      public Placements() {
         for(int i = 0; i < 4096; ++i) {
            this.slots[i] = new TreeCover.Placement();
         }

      }

      TreeCover.Placement at(long seed, int gx, int gz, TreeCover.Ground ground) {
         TreeCover.Placement placement = this.slots[gx & 63 | (gz & 63) << 6];
         if (!placement.resolved || placement.gx != gx || placement.gz != gz) {
            placement.resolve(seed, gx, gz, ground);
         }

         return placement;
      }
   }

   public static record Rule(double treesPerChunk, TreeShape[] species, double[] cumulative, float maxReach, int[] lowest, int[] highest) {
      public static TreeCover.Rule of(double treesPerChunk, TreeShape[] species, double[] weights) {
         int[] lowest = new int[species.length];
         int[] highest = new int[species.length];
         Arrays.fill(lowest, Integer.MIN_VALUE);
         Arrays.fill(highest, Integer.MAX_VALUE);
         return of(treesPerChunk, species, weights, lowest, highest);
      }

      public static TreeCover.Rule of(double treesPerChunk, TreeShape[] species, double[] weights, int[] lowest, int[] highest) {
         double total = 0.0D;

         for(double weight : weights) {
            total += weight;
         }

         double[] cumulative = new double[weights.length];
         double running = 0.0D;

         for(int i = 0; i < weights.length; ++i) {
            running += weights[i] / total;
            cumulative[i] = running;
         }

         float widest = 0.0F;
         boolean floating = false;

         for(TreeShape candidate : species) {
            widest = Math.max(widest, candidate.canopyRadius());
            floating |= candidate.floats();
         }

         TreeCover.Rule rule = new TreeCover.Rule(treesPerChunk, species, cumulative, widest + 2.0F, lowest, highest);
         if (floating) {
            TreeCover.floatingPresenceCeiling = Math.max(TreeCover.floatingPresenceCeiling, rule.cellProbability());
         }

         return rule;
      }

      public static TreeCover.Rule single(double treesPerChunk, TreeShape species) {
         return of(treesPerChunk, new TreeShape[]{species}, new double[]{1.0D});
      }

      TreeShape pick(double roll) {
         return this.species[this.pickIndex(roll)];
      }

      int pickIndex(double roll) {
         for(int i = 0; i < this.cumulative.length; ++i) {
            if (roll < this.cumulative[i]) {
               return i;
            }
         }

         return this.species.length - 1;
      }

      boolean grows(int index, int surfaceTop) {
         return surfaceTop >= this.lowest[index] && surfaceTop <= this.highest[index];
      }

      double cellProbability() {
         return Math.min(0.9D, this.treesPerChunk * 0.09765625D);
      }
   }

   public static final class TileCanopies {
      private int originX;
      private int originZ;
      private int width;
      private boolean inTile;
      private boolean built;
      private int[] first = new int[0];
      private int[] last = new int[0];
      private TreeCover.Placement[] trees = new TreeCover.Placement[4096];
      private int[] next = new int[4096];
      private int entries;

      public void beginTile(int originX, int originZ, int width) {
         this.originX = originX;
         this.originZ = originZ;
         this.width = width;
         this.inTile = true;
         this.built = false;
      }

      public void endTile() {
         this.inTile = false;
      }

      boolean covers(int blockX, int blockZ) {
         return this.inTile && blockX >= this.originX && blockX < this.originX + this.width && blockZ >= this.originZ && blockZ < this.originZ + this.width;
      }

      boolean offerAll(long seed, TreeCover.Ground ground, TreeCover.Canopy out, int blockX, int blockZ, int reach, boolean placedExactly) {
         if (!this.built) {
            this.build(seed, ground);
         }

         for(int entry = this.first[(blockZ - this.originZ) * this.width + blockX - this.originX]; entry >= 0; entry = this.next[entry]) {
            TreeCover.Placement tree = this.trees[entry];
            float nearest = nearest(blockX, blockZ, tree.gx, tree.gz);
            if (!(nearest > (float)reach * (float)reach) && (!(nearest > 100.0F) || tree.species.floats()) && (!placedExactly || !tree.species.floats())) {
               TreeCover.offer(out, tree.species, tree.template, tree.rotation, tree.base, tree.trunkTop, blockX, blockZ, tree.centreX, tree.centreZ);
            }
         }

         return out.present;
      }

      private void build(long seed, TreeCover.Ground ground) {
         this.built = true;
         int columns = this.width * this.width;
         if (this.first.length < columns) {
            this.first = new int[columns];
            this.last = new int[columns];
         }

         Arrays.fill(this.first, 0, columns, -1);
         this.entries = 0;
         TreeCover.Placements placements = ground.placements();
         int farReach = Math.max(10, TreeCover.widestFloatingReach());
         int margin = farReach + 2;
         int minGx = Math.floorDiv(this.originX - margin, 5);
         int maxGx = Math.floorDiv(this.originX + this.width - 1 + margin, 5);
         int minGz = Math.floorDiv(this.originZ - margin, 5);
         int maxGz = Math.floorDiv(this.originZ + this.width - 1 + margin, 5);

         for(int gz = minGz; gz <= maxGz; ++gz) {
            for(int gx = minGx; gx <= maxGx; ++gx) {
               float nearest = nearest(Mth.clamp(gx * 5, this.originX, this.originX + this.width - 1), Mth.clamp(gz * 5, this.originZ, this.originZ + this.width - 1), gx, gz);
               if (!(nearest > (float)farReach * (float)farReach)) {
                  boolean far = nearest > 100.0F;
                  if (!far || !(TreeCover.hash01(seed, gx, gz, 7L) >= TreeCover.floatingPresenceCeiling)) {
                     TreeCover.Placement tree = placements.at(seed, gx, gz, ground);
                     if (tree.present && (!far || tree.species.floats())) {
                        tree.anchor(seed, ground);
                        if (!tree.steep) {
                           this.cover(tree, gx, gz, farReach);
                        }
                     }
                  }
               }
            }
         }

      }

      private void cover(TreeCover.Placement tree, int gx, int gz, int farReach) {
         int footprint = tree.template != null ? tree.template.maxRadius() : (int)Math.ceil((double)tree.species.canopyRadius()) + 1;
         int reach = tree.species.floats() ? farReach : 10;
         int margin = reach + 2;
         int lowX = Math.max(Math.max(tree.centreX - footprint, gx * 5 - margin), this.originX);
         int highX = Math.min(Math.min(tree.centreX + footprint, gx * 5 + margin), this.originX + this.width - 1);
         int lowZ = Math.max(Math.max(tree.centreZ - footprint, gz * 5 - margin), this.originZ);
         int highZ = Math.min(Math.min(tree.centreZ + footprint, gz * 5 + margin), this.originZ + this.width - 1);

         for(int blockZ = lowZ; blockZ <= highZ; ++blockZ) {
            for(int blockX = lowX; blockX <= highX; ++blockX) {
               if (!(nearest(blockX, blockZ, gx, gz) > (float)reach * (float)reach) && standsOver(tree, blockX, blockZ)) {
                  this.add(blockX, blockZ, tree);
               }
            }
         }

      }

      private void add(int blockX, int blockZ, TreeCover.Placement tree) {
         if (this.entries == this.trees.length) {
            this.trees = (TreeCover.Placement[])Arrays.copyOf(this.trees, this.entries * 2);
            this.next = Arrays.copyOf(this.next, this.entries * 2);
         }

         int column = (blockZ - this.originZ) * this.width + blockX - this.originX;
         this.trees[this.entries] = tree;
         this.next[this.entries] = -1;
         if (this.first[column] < 0) {
            this.first[column] = this.entries;
         } else {
            this.next[this.last[column]] = this.entries;
         }

         this.last[column] = this.entries++;
      }

      private static float nearest(int blockX, int blockZ, int gx, int gz) {
         float reachX = (float)Math.max(0, Math.abs(blockX - gx * 5) - 2);
         float reachZ = (float)Math.max(0, Math.abs(blockZ - gz * 5) - 2);
         return reachX * reachX + reachZ * reachZ;
      }

      private static boolean standsOver(TreeCover.Placement tree, int blockX, int blockZ) {
         if (tree.template != null) {
            return tree.template.columnAt(tree.rotation, blockX - tree.centreX, blockZ - tree.centreZ) != null;
         } else {
            float offsetX = (float)(blockX - tree.centreX);
            float offsetZ = (float)(blockZ - tree.centreZ);
            float radius = (float)Math.sqrt((double)(offsetX * offsetX + offsetZ * offsetZ));
            float canopyTop = tree.species.canopyTopAt(radius);
            boolean overTrunk = radius < 0.75F;
            return !(canopyTop < 0.0F) || overTrunk;
         }
      }
   }
}
