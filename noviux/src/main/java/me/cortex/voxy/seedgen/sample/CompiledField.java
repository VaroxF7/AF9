package me.cortex.voxy.seedgen.sample;

import java.util.Arrays;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

final class CompiledField {
   static int[] rounds = rounds();
   private static final double DECIDED = 1.0E-12D;
   static final boolean COUNTING = Boolean.getBoolean("voxyseedgen.countOctaves");
   static long asked;
   static long octaves;
   static long walks;
   static final long[] settledAt = new long[8];

   static void resetCounts() {
      asked = 0L;
      octaves = 0L;
      walks = 0L;
      Arrays.fill(settledAt, 0L);
   }

   private static int[] rounds() {
      String setting = System.getProperty("voxyseedgen.refine", "6");
      if ("off".equalsIgnoreCase(setting)) {
         return new int[0];
      } else {
         String[] parts = setting.split(",");
         int[] octaves = new int[parts.length];

         for(int i = 0; i < parts.length; ++i) {
            octaves[i] = Integer.parseInt(parts[i].trim());
         }

         return octaves;
      }
   }

   private CompiledField() {
   }

   static boolean solid(DensityFunction field, DensityFunction.FunctionContext ctx) {
      boolean var10000;
      if (field instanceof CompiledField.Node node) {
         var10000 = node.solid(ctx);
      } else {
         var10000 = field.compute(ctx) > 0.0D;
      }

      return var10000;
   }

   static void boundOf(DensityFunction function, DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
      if (function instanceof CompiledField.Node node) {
         if (node.refinable) {
            node.bound(ctx, round, out);
            return;
         }
      }

      out.at(function.compute(ctx));
   }

   static boolean refinable(DensityFunction function) {
      if (function instanceof CompiledField.Node node) {
         if (node.refinable) {
            return true;
         }
      }

      return false;
   }

   static final class Add extends CompiledField.Node {
      private final DensityFunction first;
      private final DensityFunction second;

      Add(DensityFunction first, DensityFunction second, DensityFunction original) {
         super(original, CompiledField.refinable(first) || CompiledField.refinable(second));
         this.first = first;
         this.second = second;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.first.compute(ctx);
         return value + this.second.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.first, ctx, round, out);
         double low = out.low;
         double high = out.high;
         CompiledField.boundOf(this.second, ctx, round, out);
         out.set(low + out.low, high + out.high);
      }
   }

   static final class Blended extends CompiledField.Node {
      private static final int OCTAVES = 16;
      private static final int MAIN_OCTAVES = 8;
      private static final double OCTAVE_LIMIT = 2.001D;
      private static final double SLACK = 1.0E-12D;
      private static final double SCALE = 65536.0D;
      private final ImprovedNoise[] main = new ImprovedNoise[8];
      private final ImprovedNoise[] minLimit = new ImprovedNoise[16];
      private final ImprovedNoise[] maxLimit = new ImprovedNoise[16];
      private final double xzMultiplier;
      private final double yMultiplier;
      private final double xzFactor;
      private final double yFactor;
      private final double smearScaleMultiplier;
      private final double[] minTerms = new double[16];
      private final double[] maxTerms = new double[16];
      private int atX;
      private int atY;
      private int atZ;
      private boolean started;
      private double x;
      private double y;
      private double z;
      private double smear;
      private double mix;
      private boolean onlyMax;
      private boolean onlyMin;
      private int lowest = 16;

      private Blended(BlendedNoise noise) {
         super(noise, true);

         for(int octave = 0; octave < 8; ++octave) {
            this.main[octave] = noise.mainNoise.getOctaveNoise(octave);
         }

         for(int octave = 0; octave < 16; ++octave) {
            this.minLimit[octave] = noise.minLimitNoise.getOctaveNoise(octave);
            this.maxLimit[octave] = noise.maxLimitNoise.getOctaveNoise(octave);
         }

         this.xzMultiplier = noise.xzMultiplier;
         this.yMultiplier = noise.yMultiplier;
         this.xzFactor = noise.xzFactor;
         this.yFactor = noise.yFactor;
         this.smearScaleMultiplier = noise.smearScaleMultiplier;
      }

      static CompiledField.Blended of(BlendedNoise noise) {
         try {
            return new CompiledField.Blended(noise);
         } catch (RuntimeException var2) {
            return null;
         }
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         this.prepare(ctx);
         this.octavesDownTo(0);
         double min = 0.0D;
         double max = 0.0D;

         for(int octave = 0; octave < 16; ++octave) {
            min += this.minTerms[octave];
            max += this.maxTerms[octave];
         }

         return Mth.clampedLerp(this.mix, min / 512.0D, max / 512.0D) / 128.0D;
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         this.prepare(ctx);
         int[] schedule = CompiledField.rounds;
         int down = round < schedule.length ? Math.max(0, 16 - schedule[round]) : 0;
         this.octavesDownTo(down);
         double min = 0.0D;
         double max = 0.0D;

         for(int octave = down; octave < 16; ++octave) {
            min += this.minTerms[octave];
            max += this.maxTerms[octave];
         }

         double middle = this.onlyMax ? max : (this.onlyMin ? min : min + this.mix * (max - min));
         double rest = 2.001D * (double)((1L << down) - 1L);
         out.set((middle - rest) / 65536.0D - 1.0E-12D, (middle + rest) / 65536.0D + 1.0E-12D);
      }

      private void prepare(DensityFunction.FunctionContext ctx) {
         int blockX = ctx.blockX();
         int blockY = ctx.blockY();
         int blockZ = ctx.blockZ();
         if (!this.started || blockX != this.atX || blockY != this.atY || blockZ != this.atZ) {
            this.atX = blockX;
            this.atY = blockY;
            this.atZ = blockZ;
            this.started = true;
            this.lowest = 16;
            if (CompiledField.COUNTING) {
               CompiledField.octaves += 8L;
            }

            this.x = (double)blockX * this.xzMultiplier;
            this.y = (double)blockY * this.yMultiplier;
            this.z = (double)blockZ * this.xzMultiplier;
            this.smear = this.yMultiplier * this.smearScaleMultiplier;
            double mainX = this.x / this.xzFactor;
            double mainY = this.y / this.yFactor;
            double mainZ = this.z / this.xzFactor;
            double mainSmear = this.smear / this.yFactor;
            double sum = 0.0D;
            double weight = 1.0D;

            for(int octave = 0; octave < 8; ++octave) {
               ImprovedNoise noise = this.main[octave];
               if (noise != null) {
                  sum += noise.noise(PerlinNoise.wrap(mainX * weight), PerlinNoise.wrap(mainY * weight), PerlinNoise.wrap(mainZ * weight), mainSmear * weight, mainY * weight) / weight;
               }

               weight /= 2.0D;
            }

            this.mix = (sum / 10.0D + 1.0D) / 2.0D;
            this.onlyMax = this.mix >= 1.0D;
            this.onlyMin = this.mix <= 0.0D;
         }
      }

      private void octavesDownTo(int down) {
         if (CompiledField.COUNTING && this.lowest > down) {
            CompiledField.octaves += (long)(this.lowest - down);
         }

         for(int octave = this.lowest - 1; octave >= down; --octave) {
            double weight = Math.scalb(1.0D, -octave);
            double noiseX = PerlinNoise.wrap(this.x * weight);
            double noiseY = PerlinNoise.wrap(this.y * weight);
            double noiseZ = PerlinNoise.wrap(this.z * weight);
            double step = this.smear * weight;
            double top = this.y * weight;
            double min = 0.0D;
            double max = 0.0D;
            if (!this.onlyMax) {
               ImprovedNoise noise = this.minLimit[octave];
               if (noise != null) {
                  min = noise.noise(noiseX, noiseY, noiseZ, step, top) / weight;
               }
            }

            if (!this.onlyMin) {
               ImprovedNoise noise = this.maxLimit[octave];
               if (noise != null) {
                  max = noise.noise(noiseX, noiseY, noiseZ, step, top) / weight;
               }
            }

            this.minTerms[octave] = min;
            this.maxTerms[octave] = max;
         }

         this.lowest = Math.min(this.lowest, down);
      }
   }

   static final class Choice extends CompiledField.Node {
      private final DensityFunction input;
      private final double minInclusive;
      private final double maxExclusive;
      private final DensityFunction inRange;
      private final DensityFunction outOfRange;

      Choice(DensityFunction input, double minInclusive, double maxExclusive, DensityFunction inRange, DensityFunction outOfRange, DensityFunction original) {
         super(original, CompiledField.refinable(input) || CompiledField.refinable(inRange) || CompiledField.refinable(outOfRange));
         this.input = input;
         this.minInclusive = minInclusive;
         this.maxExclusive = maxExclusive;
         this.inRange = inRange;
         this.outOfRange = outOfRange;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.input.compute(ctx);
         return value >= this.minInclusive && value < this.maxExclusive ? this.inRange.compute(ctx) : this.outOfRange.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         double low = out.low;
         double high = out.high;
         if (low >= this.minInclusive && high < this.maxExclusive) {
            CompiledField.boundOf(this.inRange, ctx, round, out);
         } else if (!(high < this.minInclusive) && !(low >= this.maxExclusive)) {
            CompiledField.boundOf(this.inRange, ctx, round, out);
            low = out.low;
            high = out.high;
            CompiledField.boundOf(this.outOfRange, ctx, round, out);
            out.set(Math.min(low, out.low), Math.max(high, out.high));
         } else {
            CompiledField.boundOf(this.outOfRange, ctx, round, out);
         }
      }
   }

   static final class ChoiceOfItself extends CompiledField.Node {
      private final DensityFunction input;
      private final double minInclusive;
      private final double maxExclusive;
      private final DensityFunction outOfRange;

      ChoiceOfItself(DensityFunction input, double minInclusive, double maxExclusive, DensityFunction outOfRange, DensityFunction original) {
         super(original, CompiledField.refinable(input) || CompiledField.refinable(outOfRange));
         this.input = input;
         this.minInclusive = minInclusive;
         this.maxExclusive = maxExclusive;
         this.outOfRange = outOfRange;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.input.compute(ctx);
         return value >= this.minInclusive && value < this.maxExclusive ? value : this.outOfRange.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         double low = out.low;
         double high = out.high;
         if (!(low >= this.minInclusive) || !(high < this.maxExclusive)) {
            if (!(high < this.minInclusive) && !(low >= this.maxExclusive)) {
               CompiledField.boundOf(this.outOfRange, ctx, round, out);
               out.set(Math.min(low, out.low), Math.max(high, out.high));
            } else {
               CompiledField.boundOf(this.outOfRange, ctx, round, out);
            }
         }
      }
   }

   static final class Clamp extends CompiledField.Node {
      private final DensityFunction input;
      private final double min;
      private final double max;

      Clamp(DensityFunction input, double min, double max, DensityFunction original) {
         super(original, CompiledField.refinable(input));
         this.input = input;
         this.min = min;
         this.max = max;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return Mth.clamp(this.input.compute(ctx), this.min, this.max);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         out.set(Mth.clamp(out.low, this.min, this.max), Mth.clamp(out.high, this.min, this.max));
      }
   }

   static final class Constant extends CompiledField.Node {
      private final double value;

      Constant(double value) {
         super(value, value, false);
         this.value = value;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.value;
      }
   }

   static final class Corners extends CompiledField.Node {
      private final LodCaches.CornerMemo memo;
      private final DensityFunction inner;

      Corners(LodCaches.CornerMemo memo, DensityFunction inner) {
         super(memo, CompiledField.refinable(inner));
         this.memo = memo;
         this.inner = inner;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.memo.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         double known = this.memo.knownValue(ctx);
         if (Double.isNaN(known)) {
            CompiledField.boundOf(this.inner, ctx, round, out);
         } else {
            out.at(known);
         }

      }
   }

   static final class Exact extends CompiledField.Remembered {
      Exact(DensityFunction wrapped) {
         super(wrapped);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         out.at(this.compute(ctx));
      }
   }

   static final class Gradient extends CompiledField.Node {
      private final double fromY;
      private final double toY;
      private final double fromValue;
      private final double toValue;

      Gradient(DensityFunctions.YClampedGradient gradient) {
         super(gradient, false);
         this.fromY = (double)gradient.fromY();
         this.toY = (double)gradient.toY();
         this.fromValue = gradient.fromValue();
         this.toValue = gradient.toValue();
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return Mth.clampedMap((double)ctx.blockY(), this.fromY, this.toY, this.fromValue, this.toValue);
      }
   }

   static final class Interpolated extends CompiledField.Node {
      private final LodCaches.CellInterpolated cell;
      private final DensityFunction inner;

      Interpolated(LodCaches.CellInterpolated cell, DensityFunction inner) {
         super(cell, CompiledField.refinable(inner));
         this.cell = cell;
         this.inner = inner;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.cell.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         if (this.cell.interpolating()) {
            out.at(this.cell.compute(ctx));
         } else {
            CompiledField.boundOf(this.inner, ctx, round, out);
         }

      }
   }

   static final class Mapped extends CompiledField.Node {
      private final DensityFunctions.Mapped.Type type;
      private final DensityFunction input;

      Mapped(DensityFunctions.Mapped.Type type, DensityFunction input, DensityFunction original) {
         super(original, CompiledField.refinable(input));
         this.type = type;
         this.input = input;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.transform(this.input.compute(ctx));
      }

      private double transform(double value) {
         double var10000;
         switch (this.type) {
            case ABS:
               var10000 = Math.abs(value);
               break;
            case SQUARE:
               var10000 = value * value;
               break;
            case CUBE:
               var10000 = value * value * value;
               break;
            case HALF_NEGATIVE:
               var10000 = value > 0.0D ? value : value * 0.5D;
               break;
            case QUARTER_NEGATIVE:
               var10000 = value > 0.0D ? value : value * 0.25D;
               break;
            case SQUEEZE:
               double clamped = Mth.clamp(value, -1.0D, 1.0D);
               var10000 = clamped / 2.0D - clamped * clamped * clamped / 24.0D;
               break;
            default:
               throw new IncompatibleClassChangeError();
         }

         return var10000;
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         double low = out.low;
         double high = out.high;
         switch (this.type) {
            case ABS:
            case SQUARE:
               if (low >= 0.0D) {
                  out.set(this.transform(low), this.transform(high));
               } else if (high <= 0.0D) {
                  out.set(this.transform(high), this.transform(low));
               } else {
                  out.set(0.0D, Math.max(this.transform(low), this.transform(high)));
               }
               break;
            default:
               out.set(this.transform(low), this.transform(high));
         }

      }
   }

   static final class Max extends CompiledField.Node {
      private final DensityFunction first;
      private final DensityFunction second;
      private final double secondMax;

      Max(DensityFunction first, DensityFunction second, double secondMax, DensityFunction original) {
         super(original, CompiledField.refinable(first) || CompiledField.refinable(second));
         this.first = first;
         this.second = second;
         this.secondMax = secondMax;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.first.compute(ctx);
         return value > this.secondMax ? value : Math.max(value, this.second.compute(ctx));
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.first, ctx, round, out);
         double low = out.low;
         double high = out.high;
         if (!(low > this.secondMax)) {
            CompiledField.boundOf(this.second, ctx, round, out);
            if (high <= this.secondMax) {
               out.set(Math.max(low, out.low), Math.max(high, out.high));
            } else {
               out.set(Math.max(low, Math.min(this.secondMax, out.low)), Math.max(high, out.high));
            }
         }
      }
   }

   static final class Min extends CompiledField.Node {
      private final DensityFunction first;
      private final DensityFunction second;
      private final double secondMin;

      Min(DensityFunction first, DensityFunction second, double secondMin, DensityFunction original) {
         super(original, CompiledField.refinable(first) || CompiledField.refinable(second));
         this.first = first;
         this.second = second;
         this.secondMin = secondMin;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.first.compute(ctx);
         return value < this.secondMin ? value : Math.min(value, this.second.compute(ctx));
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.first, ctx, round, out);
         double low = out.low;
         double high = out.high;
         if (!(high < this.secondMin)) {
            CompiledField.boundOf(this.second, ctx, round, out);
            if (low >= this.secondMin) {
               out.set(Math.min(low, out.low), Math.min(high, out.high));
            } else {
               out.set(Math.min(low, out.low), Math.min(high, Math.max(this.secondMin, out.high)));
            }
         }
      }
   }

   static final class Mul extends CompiledField.Node {
      private final DensityFunction first;
      private final DensityFunction second;

      Mul(DensityFunction first, DensityFunction second, DensityFunction original) {
         super(original, CompiledField.refinable(first) || CompiledField.refinable(second));
         this.first = first;
         this.second = second;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         double value = this.first.compute(ctx);
         return value == 0.0D ? 0.0D : value * this.second.compute(ctx);
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.first, ctx, round, out);
         double low = out.low;
         double high = out.high;
         if (low == 0.0D && high == 0.0D) {
            out.at(0.0D);
         } else {
            CompiledField.boundOf(this.second, ctx, round, out);
            double a = low * out.low;
            double b = low * out.high;
            double c = high * out.low;
            double d = high * out.high;
            double least = Math.min(Math.min(a, b), Math.min(c, d));
            double most = Math.max(Math.max(a, b), Math.max(c, d));
            out.set(Double.isNaN(least) ? Double.NEGATIVE_INFINITY : least, Double.isNaN(most) ? Double.POSITIVE_INFINITY : most);
         }
      }
   }

   abstract static class Node implements DensityFunction {
      final boolean refinable;
      private final double minValue;
      private final double maxValue;
      private CompiledField.Range scratch;
      private boolean refining = true;

      Node(DensityFunction original, boolean refinable) {
         this(original.minValue(), original.maxValue(), refinable);
      }

      Node(double minValue, double maxValue, boolean refinable) {
         this.minValue = minValue;
         this.maxValue = maxValue;
         this.refinable = refinable;
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         out.at(this.compute(ctx));
      }

      static void setRefining(DensityFunction field, boolean refining) {
         if (field instanceof CompiledField.Node node) {
            node.refining = refining;
         }

      }

      final boolean solid(DensityFunction.FunctionContext ctx) {
         int[] schedule = CompiledField.rounds;
         if (CompiledField.COUNTING) {
            ++CompiledField.asked;
         }

         if (this.refinable && this.refining && schedule.length > 0) {
            CompiledField.Range range = this.scratch;
            if (range == null) {
               range = this.scratch = new CompiledField.Range();
            }

            for(int round = 0; round < schedule.length; ++round) {
               this.bound(ctx, round, range);
               if (CompiledField.COUNTING) {
                  ++CompiledField.walks;
               }

               if (range.low > 1.0E-12D || range.high < -1.0E-12D) {
                  if (CompiledField.COUNTING) {
                     CompiledField.settledAt[Math.min(round, CompiledField.settledAt.length - 1)]++;
                  }

                  return range.low > 1.0E-12D;
               }
            }
         }

         return this.compute(ctx) > 0.0D;
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(this);
      }

      public double minValue() {
         return this.minValue;
      }

      public double maxValue() {
         return this.maxValue;
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen's compiled density functions are not serialisable");
      }
   }

   static final class Offset extends CompiledField.Node {
      private final DensityFunction input;
      private final double offset;

      Offset(DensityFunction input, double offset, DensityFunction original) {
         super(original, CompiledField.refinable(input));
         this.input = input;
         this.offset = offset;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.input.compute(ctx) + this.offset;
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         out.set(out.low + this.offset, out.high + this.offset);
      }
   }

   static final class PerColumn extends CompiledField.Node {
      private final DensityFunction wrapped;
      private final int shift;
      private final int[] columnX = new int[4];
      private final int[] columnZ = new int[4];
      private final double[] values = new double[4];
      private final boolean[] known = new boolean[4];

      PerColumn(DensityFunction wrapped, int shift) {
         super(wrapped, false);
         this.wrapped = wrapped;
         this.shift = shift;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int z = ctx.blockZ();
         int slot = x >> this.shift & 1 | (z >> this.shift & 1) << 1;
         if (this.known[slot] && this.columnX[slot] == x && this.columnZ[slot] == z) {
            return this.values[slot];
         } else {
            double value = this.wrapped.compute(ctx);
            this.columnX[slot] = x;
            this.columnZ[slot] = z;
            this.values[slot] = value;
            this.known[slot] = true;
            return value;
         }
      }
   }

   static final class Range {
      double low;
      double high;

      void at(double value) {
         this.low = value;
         this.high = value;
      }

      void set(double low, double high) {
         this.low = low;
         this.high = high;
      }
   }

   static class Remembered extends CompiledField.Node {
      private final DensityFunction wrapped;
      private int lastX;
      private int lastY;
      private int lastZ;
      private double lastValue;
      private boolean lastKnown;
      private int previousX;
      private int previousY;
      private int previousZ;
      private double previousValue;
      private boolean previousKnown;

      Remembered(DensityFunction wrapped) {
         super(wrapped, CompiledField.refinable(wrapped));
         this.wrapped = wrapped;
      }

      final void forget() {
         this.lastKnown = false;
         this.previousKnown = false;
      }

      private double known(int x, int y, int z) {
         if (this.lastKnown && x == this.lastX && y == this.lastY && z == this.lastZ) {
            return this.lastValue;
         } else {
            return this.previousKnown && x == this.previousX && y == this.previousY && z == this.previousZ ? this.previousValue : Double.NaN;
         }
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int y = ctx.blockY();
         int z = ctx.blockZ();
         double known = this.known(x, y, z);
         if (!Double.isNaN(known)) {
            return known;
         } else {
            double value = this.wrapped.compute(ctx);
            this.previousX = this.lastX;
            this.previousY = this.lastY;
            this.previousZ = this.lastZ;
            this.previousValue = this.lastValue;
            this.previousKnown = this.lastKnown;
            this.lastX = x;
            this.lastY = y;
            this.lastZ = z;
            this.lastValue = value;
            this.lastKnown = true;
            return value;
         }
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         double known = this.known(ctx.blockX(), ctx.blockY(), ctx.blockZ());
         if (Double.isNaN(known)) {
            CompiledField.boundOf(this.wrapped, ctx, round, out);
         } else {
            out.at(known);
         }

      }
   }

   static final class Scaled extends CompiledField.Node {
      private final DensityFunction input;
      private final double factor;

      Scaled(DensityFunction input, double factor, DensityFunction original) {
         super(original, CompiledField.refinable(input));
         this.input = input;
         this.factor = factor;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         return this.input.compute(ctx) * this.factor;
      }

      void bound(DensityFunction.FunctionContext ctx, int round, CompiledField.Range out) {
         CompiledField.boundOf(this.input, ctx, round, out);
         double low = out.low * this.factor;
         double high = out.high * this.factor;
         out.set(Math.min(low, high), Math.max(low, high));
      }
   }
}
