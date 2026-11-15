package me.cortex.voxy.seedgen.sample;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.DensityFunctions.TwoArgumentSimpleFunction.Type;

public final class LodNoiseContext {
   private final NoiseRouter router;
   private final DensityFunction terrainDensity;
   private final DensityFunction uncutTerrainDensity;
   private final DensityFunction finalDensity;
   private final Climate.Sampler climateSampler;
   private final NoiseSettings noiseSettings;
   private final int seaLevel;
   private final int cellWidth;
   private final List<LodCaches.CellInterpolated> interpolators;
   private final List<CompiledField.Remembered> remembered;
   private static final int MAX_FALLBACK_DEPTH = 8;
   private static final Method ORIGINAL_ROUTER = originalRouterAccessor();
   private static final int MAX_SPLIT_DEPTH = 4;
   private final MutableFunctionContext climateContext = new MutableFunctionContext();
   private final int[] climateCellX = new int[64];
   private final int[] climateCellZ = new int[64];
   private final double[] climateTemperature = new double[64];
   private final double[] climateHumidity = new double[64];
   private final boolean[] climateValid = new boolean[64];
   private static final AtomicLong ISLAND_HITS = new AtomicLong();
   private static final AtomicLong ISLAND_MISSES = new AtomicLong();
   private final MutableFunctionContext islandContext = new MutableFunctionContext();
   private final int[] islandCellX = new int[64];
   private final int[] islandCellZ = new int[64];
   private final double[] islandCellValue = new double[64];
   private final boolean[] islandCellValid = new boolean[64];

   private LodNoiseContext(NoiseRouter router, DensityFunction terrainDensity, DensityFunction uncutTerrainDensity, DensityFunction finalDensity, Climate.Sampler climateSampler, NoiseSettings noiseSettings, int seaLevel, int cellWidth, List<LodCaches.CellInterpolated> interpolators, List<CompiledField.Remembered> remembered) {
      this.router = router;
      this.terrainDensity = terrainDensity;
      this.uncutTerrainDensity = uncutTerrainDensity;
      this.finalDensity = finalDensity;
      this.climateSampler = climateSampler;
      this.noiseSettings = noiseSettings;
      this.seaLevel = seaLevel;
      this.cellWidth = cellWidth;
      this.interpolators = interpolators;
      this.remembered = remembered;
   }

   public static LodNoiseContext create(RandomState randomState, NoiseGeneratorSettings settings) {
      return create(randomState, settings, true);
   }

   public static LodNoiseContext create(RandomState randomState, NoiseGeneratorSettings settings, boolean compiled) {
      NoiseSettings noise = settings.noiseSettings();
      LodRouterWrapper wrapper = new LodRouterWrapper(noise.noiseSizeHorizontal() * 4, noise.getCellHeight(), noise.minY(), noise.height());
      NoiseRouter raw = uncompiled(randomState.router());
      if (isCompiled(raw)) {
         throw new IllegalStateException("C2ME has compiled this world's density functions and will not let them be re-read. Set 'density function compiler' (c2me.opts.dfc) to false in C2ME's config, or remove C2ME, and Voxy SeedGen will work again.");
      } else {
         DensityFunction rawTerrain = terrainOf(raw);
         UncutTerrain.Split split = rawTerrain == null ? null : UncutTerrain.of(rawTerrain);
         NoiseRouter wrapped = raw.mapAll(wrapper);
         DensityFunction terrain = split != null ? split.carved().mapAll(wrapper) : (rawTerrain == null ? null : rawTerrain.mapAll(wrapper));
         DensityFunction uncut = split == null ? null : split.uncut().mapAll(wrapper);
         DensityFunction finalDensity = wrapped.finalDensity();
         List<CompiledField.Remembered> remembered = List.of();
         if (compiled) {
            DensityCompiler compiler = new DensityCompiler(noise.noiseSizeHorizontal() * 4);
            compiler.add(terrain);
            compiler.add(uncut);
            compiler.add(finalDensity);
            terrain = compiler.compile(terrain);
            uncut = compiler.compile(uncut);
            finalDensity = compiler.compile(finalDensity);
            remembered = compiler.remembered();
         }

         Climate.Sampler climateSampler = new Climate.Sampler(wrapped.temperature(), wrapped.vegetation(), wrapped.continents(), wrapped.erosion(), wrapped.depth(), wrapped.ridges(), settings.spawnTarget());
         return new LodNoiseContext(wrapped, terrain, uncut, finalDensity, climateSampler, noise, settings.seaLevel(), noise.noiseSizeHorizontal() * 4, wrapper.interpolators(), remembered);
      }
   }

   public static String compiledMismatch(RandomState randomState, NoiseGeneratorSettings settings) {
      LodNoiseContext compiled = create(randomState, settings, true);
      LodNoiseContext reference = create(randomState, settings, false);
      int minY = settings.noiseSettings().minY();
      int maxY = minY + settings.noiseSettings().height();
      MutableFunctionContext at = new MutableFunctionContext();

      for(boolean interpolating : new boolean[]{true, false}) {
         compiled.setInterpolationEnabled(interpolating);
         reference.setInterpolationEnabled(interpolating);
         String mode = interpolating ? " (interpolated)" : "";
         String found = DensityCompiler.mismatch("terrain" + mode, compiled.terrainDensity, reference.terrainDensity, minY, maxY, at);
         if (found == null) {
            found = DensityCompiler.mismatch("uncut terrain" + mode, compiled.uncutTerrainDensity, reference.uncutTerrainDensity, minY, maxY, at);
         }

         if (found == null) {
            found = DensityCompiler.mismatch("final_density" + mode, compiled.finalDensity, reference.finalDensity, minY, maxY, at);
         }

         if (found != null) {
            return found;
         }
      }

      return null;
   }

   private static NoiseRouter uncompiled(NoiseRouter router) {
      NoiseRouter saved = savedOriginal(router);
      if (saved != null && !isCompiled(saved)) {
         return saved;
      } else {
         NoiseRouter rebuilt = fromFallbacks(saved != null ? saved : router);
         return rebuilt != null ? rebuilt : router;
      }
   }

   private static NoiseRouter savedOriginal(NoiseRouter router) {
      if (ORIGINAL_ROUTER == null) {
         return null;
      } else {
         try {
            Object var2 = ORIGINAL_ROUTER.invoke(router);
            NoiseRouter var10000;
            if (var2 instanceof NoiseRouter) {
               NoiseRouter original = (NoiseRouter)var2;
               var10000 = original;
            } else {
               var10000 = null;
            }

            return var10000;
         } catch (RuntimeException | ReflectiveOperationException var3) {
            return null;
         }
      }
   }

   private static NoiseRouter fromFallbacks(NoiseRouter router) {
      RecordComponent[] parts = NoiseRouter.class.getRecordComponents();
      if (parts == null) {
         return null;
      } else {
         Class<?>[] types = new Class[parts.length];
         Object[] values = new Object[parts.length];

         try {
            for(int at = 0; at < parts.length; ++at) {
               types[at] = parts[at].getType();
               Object value = parts[at].getAccessor().invoke(router);
               Object var10002;
               if (value instanceof DensityFunction) {
                  DensityFunction function = (DensityFunction)value;
                  var10002 = compiledFrom(function);
               } else {
                  var10002 = value;
               }

               values[at] = var10002;
            }

            return (NoiseRouter)NoiseRouter.class.getDeclaredConstructor(types).newInstance(values);
         } catch (RuntimeException | ReflectiveOperationException var7) {
            return null;
         }
      }
   }

   private static DensityFunction compiledFrom(DensityFunction function) {
      DensityFunction current = function;

      for(int depth = 0; depth < 8 && isCompiledFunction(current); ++depth) {
         DensityFunction held = fallbackOf(current);
         if (held == null) {
            return current;
         }

         current = held;
      }

      return current;
   }

   private static DensityFunction fallbackOf(DensityFunction function) {
      for(Class<?> type = function.getClass(); type != null; type = type.getSuperclass()) {
         for(Field field : type.getDeclaredFields()) {
            if (Supplier.class.isAssignableFrom(field.getType()) || DensityFunction.class.isAssignableFrom(field.getType())) {
               try {
                  field.setAccessible(true);
                  Object held = field.get(function);
                  if (held instanceof Supplier) {
                     Supplier<?> supplier = (Supplier)held;
                     held = supplier.get();
                  }

                  if (held instanceof DensityFunction) {
                     DensityFunction inner = (DensityFunction)held;
                     if (inner != function) {
                        return inner;
                     }
                  }
               } catch (RuntimeException | ReflectiveOperationException var8) {
               }
            }
         }
      }

      return null;
   }

   private static boolean isCompiled(NoiseRouter router) {
      RecordComponent[] parts = NoiseRouter.class.getRecordComponents();
      if (parts == null) {
         return isCompiledFunction(router.finalDensity());
      } else {
         for(RecordComponent part : parts) {
            try {
               Object var7 = part.getAccessor().invoke(router);
               if (var7 instanceof DensityFunction) {
                  DensityFunction function = (DensityFunction)var7;
                  if (isCompiledFunction(function)) {
                     return true;
                  }
               }
            } catch (RuntimeException | ReflectiveOperationException var8) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean isCompiledFunction(DensityFunction function) {
      if (function == null) {
         return false;
      } else {
         for(Class<?> type = function.getClass(); type != null; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.contains("c2me") && name.contains("Compiled")) {
               return true;
            }
         }

         return false;
      }
   }

   private static Method originalRouterAccessor() {
      try {
         return NoiseRouter.class.getMethod("c2me$getOriginalNoiseRouter");
      } catch (NoSuchMethodException var5) {
         for(Method method : NoiseRouter.class.getMethods()) {
            if (method.getParameterCount() == 0 && NoiseRouter.class.isAssignableFrom(method.getReturnType()) && method.getName().toLowerCase(Locale.ROOT).contains("original")) {
               return method;
            }
         }

         return null;
      }
   }

   public void setInterpolationEnabled(boolean enabled) {
      for(LodCaches.CellInterpolated interpolator : this.interpolators) {
         interpolator.setEnabled(enabled);
      }

      for(CompiledField.Remembered memo : this.remembered) {
         memo.forget();
      }

      CompiledField.Node.setRefining(this.terrainDensity, !enabled);
      CompiledField.Node.setRefining(this.uncutTerrainDensity, !enabled);
      CompiledField.Node.setRefining(this.finalDensity, !enabled);
   }

   public DensityFunction densityFor(SurfaceDensity choice) {
      return choice == SurfaceDensity.TERRAIN && this.terrainDensity != null ? this.terrainDensity : this.finalDensity;
   }

   public boolean hasTerrainDensity() {
      return this.terrainDensity != null;
   }

   public DensityFunction uncutTerrainDensity() {
      return this.uncutTerrainDensity;
   }

   public int preliminaryCellHeight() {
      return this.noiseSettings.getCellHeight();
   }

   private static DensityFunction terrainOf(NoiseRouter raw) {
      DensityFunction spine = terrainHalfOf(unwrap(raw.finalDensity()), 0);
      return spine != null ? spine : withoutBias(unwrap(raw.initialDensityWithoutJaggedness()));
   }

   private static DensityFunction withoutBias(DensityFunction density) {
      DensityFunction current = density;

      while(current instanceof DensityFunctions.TwoArgumentSimpleFunction) {
         DensityFunctions.TwoArgumentSimpleFunction combined = (DensityFunctions.TwoArgumentSimpleFunction)current;
         if (combined.type() != Type.ADD) {
            break;
         }

         if (isConstant(combined.argument1())) {
            current = unwrap(combined.argument2());
         } else {
            if (!isConstant(combined.argument2())) {
               break;
            }

            current = unwrap(combined.argument1());
         }
      }

      return current;
   }

   private static boolean isConstant(DensityFunction function) {
      return function.minValue() == function.maxValue();
   }

   private static DensityFunction terrainHalfOf(DensityFunction node, int depth) {
      if (depth <= 4 && node instanceof DensityFunctions.TwoArgumentSimpleFunction) {
         DensityFunctions.TwoArgumentSimpleFunction combined = (DensityFunctions.TwoArgumentSimpleFunction)node;
         DensityFunction var10000;
         switch (combined.type()) {
            case MIN:
               var10000 = combined.argument1();
               break;
            case ADD:
               var10000 = terrainHalfOf(unwrap(combined.argument1()), depth + 1);
               break;
            default:
               var10000 = null;
         }

         return var10000;
      } else {
         return null;
      }
   }

   private static DensityFunction unwrap(DensityFunction function) {
      DensityFunction current = function;

      while(true) {
         while(!(current instanceof DensityFunctions.HolderHolder)) {
            if (current instanceof LodCaches.Wrapping wrapping) {
               current = wrapping.wrapped();
            } else {
               if (!(current instanceof DensityFunctions.MarkerOrMarked)) {
                  return current;
               }

               DensityFunctions.MarkerOrMarked marker = (DensityFunctions.MarkerOrMarked)current;
               current = marker.wrapped();
            }
         }

         DensityFunctions.HolderHolder holder = (DensityFunctions.HolderHolder)current;
         current = (DensityFunction)holder.function().value();
      }
   }

   public int cellWidth() {
      return this.cellWidth;
   }

   public double islandValueAt(int blockX, int blockZ) {
      int cellX = blockX / 8;
      int cellZ = blockZ / 8;
      int slot = (cellX & 7) << 3 | cellZ & 7;
      if (this.islandCellX[slot] == cellX && this.islandCellZ[slot] == cellZ && this.islandCellValid[slot]) {
         ISLAND_HITS.incrementAndGet();
         return this.islandCellValue[slot];
      } else {
         this.islandContext.set(blockX, 0, blockZ);
         double value = this.router.erosion().compute(this.islandContext);
         this.islandCellX[slot] = cellX;
         this.islandCellZ[slot] = cellZ;
         this.islandCellValue[slot] = value;
         this.islandCellValid[slot] = true;
         ISLAND_MISSES.incrementAndGet();
         return value;
      }
   }

   public double netherTemperature(int blockX, int blockZ) {
      return this.climateTemperature[this.climateSlot(blockX, blockZ)];
   }

   public double netherHumidity(int blockX, int blockZ) {
      return this.climateHumidity[this.climateSlot(blockX, blockZ)];
   }

   private int climateSlot(int blockX, int blockZ) {
      int cellX = blockX >> 2;
      int cellZ = blockZ >> 2;
      int slot = (cellX & 7) << 3 | cellZ & 7;
      if (this.climateValid[slot] && this.climateCellX[slot] == cellX && this.climateCellZ[slot] == cellZ) {
         return slot;
      } else {
         this.climateContext.set(cellX << 2, 0, cellZ << 2);
         this.climateTemperature[slot] = this.router.temperature().compute(this.climateContext);
         this.climateHumidity[slot] = this.router.vegetation().compute(this.climateContext);
         this.climateCellX[slot] = cellX;
         this.climateCellZ[slot] = cellZ;
         this.climateValid[slot] = true;
         return slot;
      }
   }

   public static String islandCacheSummary() {
      long hits = ISLAND_HITS.get();
      long total = hits + ISLAND_MISSES.get();
      return String.format("island field: %.1f%% of %d cached", 100.0D * (double)hits / (double)Math.max(1L, total), total);
   }

   public NoiseRouter router() {
      return this.router;
   }

   public Climate.Sampler climateSampler() {
      return this.climateSampler;
   }

   public NoiseSettings noiseSettings() {
      return this.noiseSettings;
   }

   public int seaLevel() {
      return this.seaLevel;
   }
}
