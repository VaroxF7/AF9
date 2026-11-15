package me.cortex.voxy.seedgen.sample;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

public final class LodRouterWrapper implements DensityFunction.Visitor {
   private final Map<DensityFunction, DensityFunction> deduped = new HashMap();
   private final List<LodCaches.CellInterpolated> interpolators = new ArrayList();
   private final int cellWidth;
   private final int cellHeight;
   private final int minY;
   private final int height;

   public LodRouterWrapper(int cellWidth, int cellHeight, int minY, int height) {
      this.cellWidth = cellWidth;
      this.cellHeight = cellHeight;
      this.minY = minY;
      this.height = height;
   }

   public LodRouterWrapper() {
      this(0, 0, 0, 0);
   }

   public DensityFunction apply(DensityFunction function) {
      return (DensityFunction)this.deduped.computeIfAbsent(function, this::wrap);
   }

   private DensityFunction wrap(DensityFunction function) {
      if (function instanceof DensityFunctions.HolderHolder holder) {
         return (DensityFunction)holder.function().value();
      } else if (function instanceof DensityFunctions.BlendDensity blend) {
         return blend.input();
      } else if (function instanceof LodCaches.SharedCorners shared) {
         return new LodCaches.CornerMemo(shared.wrapped(), this.cellWidth, this.cellHeight, this.minY, this.height);
      } else if (function instanceof DensityFunctions.MarkerOrMarked) {
         DensityFunctions.MarkerOrMarked marker = (DensityFunctions.MarkerOrMarked)function;
         DensityFunction inner = marker.wrapped();
         Object var10000;
         switch (marker.type()) {
            case Cache2D:
            case FlatCache:
               var10000 = new LodCaches.Column2D(inner);
               break;
            case CacheOnce:
               var10000 = new LodCaches.LastValue(inner);
               break;
            case Interpolated:
               var10000 = this.newInterpolator(inner);
               break;
            case CacheAllInCell:
               var10000 = inner;
               break;
            default:
               throw new IncompatibleClassChangeError();
         }

         return (DensityFunction)var10000;
      } else {
         return function;
      }
   }

   private DensityFunction newInterpolator(DensityFunction inner) {
      LodCaches.CellInterpolated interpolator = new LodCaches.CellInterpolated(inner, this.cellWidth, this.cellHeight, this.minY, this.height);
      this.interpolators.add(interpolator);
      return interpolator;
   }

   public List<LodCaches.CellInterpolated> interpolators() {
      return this.interpolators;
   }
}
