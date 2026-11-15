package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.sample.SampleQuality;
import me.cortex.voxy.seedgen.sample.SeedColumnSampler;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public final class AnchorGround implements TreeCover.Ground {
   private static final int SIZE = 32768;
   private static final int MASK = 32767;
   private final TreeCover.Placements placements = new TreeCover.Placements();
   private final TreeCover.TileCanopies canopies = new TreeCover.TileCanopies();
   private final SeedColumnSampler sampler;
   private final SurfaceBlocks palette;
   private final int minY;
   private final int seaLevel;
   private final long[] keys = new long['耀'];
   private final int[] heights = new int['耀'];
   private boolean primed;
   private final long[] ruleKeys = new long['耀'];
   private final TreeCover.Rule[] rules = new TreeCover.Rule['耀'];
   private final boolean[] ruleKnown = new boolean['耀'];

   public AnchorGround(SeedColumnSampler sampler, SurfaceBlocks palette, int minY, int seaLevel) {
      this.sampler = sampler;
      this.palette = palette;
      this.minY = minY;
      this.seaLevel = seaLevel;
   }

   public int surfaceTopAt(int blockX, int blockZ) {
      long key = (long)blockX << 32 ^ (long)blockZ & 4294967295L;
      int slot = (int)(key * -7046029254386353131L >>> 40) & 32767;
      if (this.primed && this.keys[slot] == key) {
         return this.heights[slot];
      } else {
         int surfaceTop = this.sampler.surfaceHeight(blockX, blockZ, SampleQuality.STANDARD, 1) - this.minY + 1;
         this.keys[slot] = key;
         this.heights[slot] = surfaceTop;
         this.primed = true;
         return surfaceTop;
      }
   }

   public int waterTop() {
      return this.seaLevel - this.minY;
   }

   public TreeCover.Placements placements() {
      return this.placements;
   }

   public TreeCover.TileCanopies canopies() {
      return this.canopies;
   }

   public TreeCover.Rule rulesAt(int blockX, int blockZ) {
      long key = (long)blockX << 32 ^ (long)blockZ & 4294967295L;
      int slot = (int)(key * -4417276706812531889L >>> 40) & 32767;
      if (this.ruleKnown[slot] && this.ruleKeys[slot] == key) {
         return this.rules[slot];
      } else {
         int surfaceY = this.surfaceTopAt(blockX, blockZ) + this.minY - 1;
         Holder<Biome> biome = this.sampler.biome(blockX, Math.max(surfaceY, this.seaLevel), blockZ);
         TreeCover.Rule rule = this.palette.surfaceFor(biome).trees();
         this.ruleKeys[slot] = key;
         this.rules[slot] = rule;
         this.ruleKnown[slot] = true;
         return rule;
      }
   }
}
