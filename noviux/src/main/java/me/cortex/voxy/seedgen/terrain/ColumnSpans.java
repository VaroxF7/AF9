package me.cortex.voxy.seedgen.terrain;

import java.util.Arrays;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

public final class ColumnSpans {
   private static final int INITIAL_CAPACITY = 32;
   private final int defaultBlockLight;
   private final int defaultSkyLight;
   private final int ceiling;
   private int[] bottoms = new int[32];
   private int[] tops = new int[32];
   private BlockState[] states = new BlockState[32];
   private Holder<Biome>[] biomes = newBiomes(32);
   private byte[] lights = new byte[32];
   private int count;

   public ColumnSpans(int blockLight, int skyLight, int worldHeight) {
      this.defaultBlockLight = blockLight;
      this.defaultSkyLight = skyLight;
      this.ceiling = worldHeight;
   }

   public void add(int bottomY, int topY, BlockState state, Holder<Biome> biome) {
      this.add(bottomY, topY, state, biome, this.defaultBlockLight, this.defaultSkyLight);
   }

   public void add(int bottomY, int topY, BlockState state, Holder<Biome> biome, int skyLight) {
      this.add(bottomY, topY, state, biome, this.defaultBlockLight, skyLight);
   }

   public void add(int bottomY, int topY, BlockState state, Holder<Biome> biome, int blockLight, int skyLight) {
      if (topY > this.ceiling) {
         topY = this.ceiling;
      }

      if (topY <= bottomY) {
         if (topY < bottomY && bottomY < this.ceiling) {
            throw new IllegalStateException("Voxy SeedGen built an inverted span [" + bottomY + ", " + topY + ")");
         }
      } else {
         byte light = (byte)(blockLight << 4 | skyLight);
         int last = this.count - 1;
         if (last >= 0 && this.tops[last] == bottomY && this.states[last] == state && this.biomes[last] == biome && this.lights[last] == light) {
            this.tops[last] = topY;
         } else {
            if (this.count == this.bottoms.length) {
               this.grow();
            }

            this.bottoms[this.count] = bottomY;
            this.tops[this.count] = topY;
            this.states[this.count] = state;
            this.biomes[this.count] = biome;
            this.lights[this.count] = light;
            ++this.count;
         }
      }
   }

   public void clear() {
      this.count = 0;
   }

   public int count() {
      return this.count;
   }

   public int bottom(int index) {
      return this.bottoms[index];
   }

   public int top(int index) {
      return this.tops[index];
   }

   public BlockState state(int index) {
      return this.states[index];
   }

   public Holder<Biome> biome(int index) {
      return this.biomes[index];
   }

   public int light(int index) {
      return this.lights[index] & 255;
   }

   private void grow() {
      int size = this.bottoms.length * 2;
      this.bottoms = Arrays.copyOf(this.bottoms, size);
      this.tops = Arrays.copyOf(this.tops, size);
      this.states = (BlockState[])Arrays.copyOf(this.states, size);
      this.biomes = (Holder[])Arrays.copyOf(this.biomes, size);
      this.lights = Arrays.copyOf(this.lights, size);
   }

   private static Holder<Biome>[] newBiomes(int size) {
      return new Holder[size];
   }
}
