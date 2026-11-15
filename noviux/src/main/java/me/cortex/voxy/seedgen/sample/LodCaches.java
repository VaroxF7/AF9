package me.cortex.voxy.seedgen.sample;

import java.util.Arrays;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

public final class LodCaches {
   private LodCaches() {
   }

   public static final class CellInterpolated implements DensityFunction, LodCaches.Wrapping {
      private final DensityFunction wrapped;
      private final int cellWidth;
      private final int cellHeight;
      private final int minY;
      private final int height;
      private final LodCaches.CornerTable corners;
      private final MutableFunctionContext probe = new MutableFunctionContext();
      private boolean enabled = true;
      private final LodCaches.CellInterpolated owner;

      public CellInterpolated(DensityFunction wrapped, int cellWidth, int cellHeight, int minY, int height) {
         this.wrapped = wrapped;
         this.cellWidth = Math.max(1, cellWidth);
         this.cellHeight = Math.max(1, cellHeight);
         this.minY = minY;
         this.height = height;
         this.corners = new LodCaches.CornerTable(this.cellHeight, minY, height);
         this.owner = this;
      }

      private CellInterpolated(DensityFunction wrapped, LodCaches.CellInterpolated owner) {
         this.wrapped = wrapped;
         this.cellWidth = owner.cellWidth;
         this.cellHeight = owner.cellHeight;
         this.minY = owner.minY;
         this.height = owner.height;
         this.corners = owner.corners;
         this.owner = owner;
      }

      LodCaches.CellInterpolated withWrapped(DensityFunction replacement) {
         return new LodCaches.CellInterpolated(replacement, this.owner);
      }

      public DensityFunction wrapped() {
         return this.wrapped;
      }

      public void setEnabled(boolean enabled) {
         this.owner.enabled = enabled;
      }

      boolean interpolating() {
         return this.owner.enabled;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         if (!this.owner.enabled) {
            return this.wrapped.compute(ctx);
         } else {
            int x = ctx.blockX();
            int y = ctx.blockY();
            int z = ctx.blockZ();
            int cellX = Math.floorDiv(x, this.cellWidth);
            int cellY = Math.floorDiv(y, this.cellHeight);
            int cellZ = Math.floorDiv(z, this.cellWidth);
            int dx = x - cellX * this.cellWidth;
            int dy = y - cellY * this.cellHeight;
            int dz = z - cellZ * this.cellWidth;
            double c000 = this.corner(cellX, cellY, cellZ);
            double c001 = dz == 0 ? c000 : this.corner(cellX, cellY, cellZ + 1);
            double c100 = dx == 0 ? c000 : this.corner(cellX + 1, cellY, cellZ);
            double c101 = dx == 0 ? c001 : (dz == 0 ? c100 : this.corner(cellX + 1, cellY, cellZ + 1));
            double fx = (double)dx / (double)this.cellWidth;
            double fz = (double)dz / (double)this.cellWidth;
            if (dy == 0) {
               return lerp(fx, lerp(fz, c000, c001), lerp(fz, c100, c101));
            } else {
               double c010 = this.corner(cellX, cellY + 1, cellZ);
               double c011 = dz == 0 ? c010 : this.corner(cellX, cellY + 1, cellZ + 1);
               double c110 = dx == 0 ? c010 : this.corner(cellX + 1, cellY + 1, cellZ);
               double c111 = dx == 0 ? c011 : (dz == 0 ? c110 : this.corner(cellX + 1, cellY + 1, cellZ + 1));
               double fy = (double)dy / (double)this.cellHeight;
               return lerp(fx, lerp(fy, lerp(fz, c000, c001), lerp(fz, c010, c011)), lerp(fy, lerp(fz, c100, c101), lerp(fz, c110, c111)));
            }
         }
      }

      private double corner(int cellX, int cellY, int cellZ) {
         int level = this.corners.level(cellY);
         if (level < 0) {
            return this.evaluate(cellX, cellY, cellZ);
         } else {
            int slot = this.corners.slot(cellX, cellZ);
            if (this.corners.known(slot, level)) {
               return this.corners.get(slot, level);
            } else {
               double value = this.evaluate(cellX, cellY, cellZ);
               this.corners.put(slot, level, value);
               return value;
            }
         }
      }

      private double evaluate(int cellX, int cellY, int cellZ) {
         this.probe.set(cellX * this.cellWidth, cellY * this.cellHeight, cellZ * this.cellWidth);
         return this.wrapped.compute(this.probe);
      }

      private static double lerp(double t, double a, double b) {
         return a + t * (b - a);
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(new LodCaches.CellInterpolated(this.wrapped.mapAll(visitor), this.cellWidth, this.cellHeight, this.minY, this.height));
      }

      public double minValue() {
         return this.wrapped.minValue();
      }

      public double maxValue() {
         return this.wrapped.maxValue();
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen density wrappers are not serialisable");
      }
   }

   public static final class Column2D implements DensityFunction, LodCaches.Wrapping {
      private static final int CORNER_SLOTS = 4096;
      private static final int OTHER_SLOTS = 256;
      private final DensityFunction wrapped;
      private final int[] cornerX = new int[4096];
      private final int[] cornerZ = new int[4096];
      private final double[] cornerValues = new double[4096];
      private final boolean[] cornerKnown = new boolean[4096];
      private final int[] otherX = new int[256];
      private final int[] otherZ = new int[256];
      private final double[] otherValues = new double[256];
      private final boolean[] otherKnown = new boolean[256];

      public Column2D(DensityFunction wrapped) {
         this.wrapped = wrapped;
      }

      public DensityFunction wrapped() {
         return this.wrapped;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int z = ctx.blockZ();
         if (((x | z) & 3) == 0) {
            int slot = x >> 2 & 63 | (z >> 2 & 63) << 6;
            if (this.cornerKnown[slot] && this.cornerX[slot] == x && this.cornerZ[slot] == z) {
               return this.cornerValues[slot];
            } else {
               double value = this.wrapped.compute(ctx);
               this.cornerX[slot] = x;
               this.cornerZ[slot] = z;
               this.cornerValues[slot] = value;
               this.cornerKnown[slot] = true;
               return value;
            }
         } else {
            int hash = x * -1640531535 + z * -2048144777;
            int slot = (hash ^ hash >>> 16) & 255;
            if (this.otherKnown[slot] && this.otherX[slot] == x && this.otherZ[slot] == z) {
               return this.otherValues[slot];
            } else {
               double value = this.wrapped.compute(ctx);
               this.otherX[slot] = x;
               this.otherZ[slot] = z;
               this.otherValues[slot] = value;
               this.otherKnown[slot] = true;
               return value;
            }
         }
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(new LodCaches.Column2D(this.wrapped.mapAll(visitor)));
      }

      public double minValue() {
         return this.wrapped.minValue();
      }

      public double maxValue() {
         return this.wrapped.maxValue();
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen density wrappers are not serialisable");
      }
   }

   public static final class CornerMemo implements DensityFunction, LodCaches.Wrapping {
      private final DensityFunction wrapped;
      private final int cellWidth;
      private final int cellHeight;
      private final int minY;
      private final int height;
      private final LodCaches.CornerTable corners;

      public CornerMemo(DensityFunction wrapped, int cellWidth, int cellHeight, int minY, int height) {
         this.wrapped = wrapped;
         this.cellWidth = Math.max(1, cellWidth);
         this.cellHeight = Math.max(1, cellHeight);
         this.minY = minY;
         this.height = height;
         this.corners = new LodCaches.CornerTable(this.cellHeight, minY, height);
      }

      private CornerMemo(DensityFunction wrapped, LodCaches.CornerMemo shared) {
         this.wrapped = wrapped;
         this.cellWidth = shared.cellWidth;
         this.cellHeight = shared.cellHeight;
         this.minY = shared.minY;
         this.height = shared.height;
         this.corners = shared.corners;
      }

      LodCaches.CornerMemo withWrapped(DensityFunction replacement) {
         return new LodCaches.CornerMemo(replacement, this);
      }

      double knownValue(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int y = ctx.blockY();
         int z = ctx.blockZ();
         int cellX = Math.floorDiv(x, this.cellWidth);
         int cellY = Math.floorDiv(y, this.cellHeight);
         int cellZ = Math.floorDiv(z, this.cellWidth);
         if (x == cellX * this.cellWidth && y == cellY * this.cellHeight && z == cellZ * this.cellWidth) {
            int level = this.corners.level(cellY);
            if (level < 0) {
               return Double.NaN;
            } else {
               int slot = this.corners.peek(cellX, cellZ);
               return slot >= 0 && this.corners.known(slot, level) ? this.corners.get(slot, level) : Double.NaN;
            }
         } else {
            return Double.NaN;
         }
      }

      public DensityFunction wrapped() {
         return this.wrapped;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int y = ctx.blockY();
         int z = ctx.blockZ();
         int cellX = Math.floorDiv(x, this.cellWidth);
         int cellY = Math.floorDiv(y, this.cellHeight);
         int cellZ = Math.floorDiv(z, this.cellWidth);
         int level = x == cellX * this.cellWidth && y == cellY * this.cellHeight && z == cellZ * this.cellWidth ? this.corners.level(cellY) : -1;
         if (level < 0) {
            return this.wrapped.compute(ctx);
         } else {
            int slot = this.corners.slot(cellX, cellZ);
            if (this.corners.known(slot, level)) {
               return this.corners.get(slot, level);
            } else {
               double value = this.wrapped.compute(ctx);
               this.corners.put(slot, level, value);
               return value;
            }
         }
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(new LodCaches.CornerMemo(this.wrapped.mapAll(visitor), this.cellWidth, this.cellHeight, this.minY, this.height));
      }

      public double minValue() {
         return this.wrapped.minValue();
      }

      public double maxValue() {
         return this.wrapped.maxValue();
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen density wrappers are not serialisable");
      }
   }

   static final class CornerTable {
      private static final int FULL_WIDTH_LEVELS = 64;
      private final int lowestCellY;
      private final int levels;
      private final int columnBits;
      private final int columnMask;
      private final long[] columnKeys;
      private final int knownWords;
      private final long[] known;
      private double[] values;

      CornerTable(int cellHeight, int minY, int height) {
         this.lowestCellY = Math.floorDiv(minY, cellHeight);
         this.levels = Math.floorDiv(minY + Math.max(0, height), cellHeight) - this.lowestCellY + 2;
         this.columnBits = this.levels <= 64 ? 6 : 5;
         this.columnMask = (1 << this.columnBits) - 1;
         this.columnKeys = new long[1 << 2 * this.columnBits];
         this.knownWords = this.levels + 63 >>> 6;
         this.known = new long[this.columnKeys.length * this.knownWords];
      }

      int level(int cellY) {
         int level = cellY - this.lowestCellY;
         return level >= 0 && level < this.levels ? level : -1;
      }

      int slot(int cellX, int cellZ) {
         int slot = (cellZ & this.columnMask) << this.columnBits | cellX & this.columnMask;
         long key = (long)cellX << 32 | (long)cellZ & 4294967295L;
         if (this.columnKeys[slot] != key) {
            this.columnKeys[slot] = key;
            if (this.knownWords == 1) {
               this.known[slot] = 0L;
            } else {
               Arrays.fill(this.known, slot * this.knownWords, (slot + 1) * this.knownWords, 0L);
            }
         }

         return slot;
      }

      int peek(int cellX, int cellZ) {
         int slot = (cellZ & this.columnMask) << this.columnBits | cellX & this.columnMask;
         long key = (long)cellX << 32 | (long)cellZ & 4294967295L;
         return this.columnKeys[slot] == key ? slot : -1;
      }

      boolean known(int slot, int level) {
         return (this.known[slot * this.knownWords + (level >>> 6)] & 1L << level) != 0L;
      }

      double get(int slot, int level) {
         return this.values[slot * this.levels + level];
      }

      void put(int slot, int level, double value) {
         if (this.values == null) {
            this.values = new double[this.columnKeys.length * this.levels];
         }

         this.values[slot * this.levels + level] = value;
         this.known[slot * this.knownWords + (level >>> 6)] |= 1L << level;
      }
   }

   public static final class LastValue implements DensityFunction, LodCaches.Wrapping {
      private final DensityFunction wrapped;
      private int lastX;
      private int lastY;
      private int lastZ;
      private double lastValue;
      private boolean valid;

      public LastValue(DensityFunction wrapped) {
         this.wrapped = wrapped;
      }

      public DensityFunction wrapped() {
         return this.wrapped;
      }

      public double compute(DensityFunction.FunctionContext ctx) {
         int x = ctx.blockX();
         int y = ctx.blockY();
         int z = ctx.blockZ();
         if (this.valid && x == this.lastX && y == this.lastY && z == this.lastZ) {
            return this.lastValue;
         } else {
            this.lastX = x;
            this.lastY = y;
            this.lastZ = z;
            this.valid = true;
            this.lastValue = this.wrapped.compute(ctx);
            return this.lastValue;
         }
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(new LodCaches.LastValue(this.wrapped.mapAll(visitor)));
      }

      public double minValue() {
         return this.wrapped.minValue();
      }

      public double maxValue() {
         return this.wrapped.maxValue();
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen density wrappers are not serialisable");
      }
   }

   public static record SharedCorners(DensityFunction wrapped) implements DensityFunction, LodCaches.Wrapping {
      public double compute(DensityFunction.FunctionContext ctx) {
         return this.wrapped.compute(ctx);
      }

      public void fillArray(double[] out, DensityFunction.ContextProvider provider) {
         provider.fillAllDirectly(out, this);
      }

      public DensityFunction mapAll(DensityFunction.Visitor visitor) {
         return visitor.apply(new LodCaches.SharedCorners(this.wrapped.mapAll(visitor)));
      }

      public double minValue() {
         return this.wrapped.minValue();
      }

      public double maxValue() {
         return this.wrapped.maxValue();
      }

      public KeyDispatchDataCodec<? extends DensityFunction> codec() {
         throw new UnsupportedOperationException("Voxy SeedGen density wrappers are not serialisable");
      }
   }

   public interface Wrapping {
      DensityFunction wrapped();
   }
}
