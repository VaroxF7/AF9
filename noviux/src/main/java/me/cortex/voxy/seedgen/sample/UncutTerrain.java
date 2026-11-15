package me.cortex.voxy.seedgen.sample;

import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.DensityFunctions.TwoArgumentSimpleFunction.Type;

final class UncutTerrain {
   private static final int MAX_DEPTH = 64;

   private UncutTerrain() {
   }

   static UncutTerrain.Split of(DensityFunction terrain) {
      DensityFunction uncut = rebuilt(terrain, 0, UncutTerrain::uncutChoice);
      return uncut == null ? null : new UncutTerrain.Split(rebuilt(terrain, 0, UncutTerrain::carvedChoice), uncut);
   }

   private static DensityFunction rebuilt(DensityFunction node, int depth, Function<DensityFunctions.RangeChoice, DensityFunction> replacement) {
      if (depth > 64) {
         return null;
      } else if (node instanceof DensityFunctions.HolderHolder) {
         DensityFunctions.HolderHolder holder = (DensityFunctions.HolderHolder)node;
         DensityFunction inner = rebuilt((DensityFunction)holder.function().value(), depth + 1, replacement);
         return inner == null ? null : new DensityFunctions.HolderHolder(Holder.direct(inner));
      } else if (node instanceof DensityFunctions.Marker) {
         DensityFunctions.Marker marker = (DensityFunctions.Marker)node;
         DensityFunction inner = rebuilt(marker.wrapped(), depth + 1, replacement);
         return inner == null ? null : remarked(marker.type(), inner);
      } else if (node instanceof DensityFunctions.BlendDensity) {
         DensityFunctions.BlendDensity blend = (DensityFunctions.BlendDensity)node;
         DensityFunction inner = rebuilt(blend.input(), depth + 1, replacement);
         return inner == null ? null : DensityFunctions.blendDensity(inner);
      } else if (node instanceof DensityFunctions.Clamp) {
         DensityFunctions.Clamp clamp = (DensityFunctions.Clamp)node;
         DensityFunction inner = rebuilt(clamp.input(), depth + 1, replacement);
         return inner == null ? null : inner.clamp(clamp.minValue(), clamp.maxValue());
      } else if (node instanceof DensityFunctions.Mapped) {
         DensityFunctions.Mapped mapped = (DensityFunctions.Mapped)node;
         DensityFunction var10000;
         switch (mapped.type()) {
            case CUBE:
               var10000 = transformed(rebuilt(mapped.input(), depth + 1, replacement), DensityFunction::cube);
               break;
            case HALF_NEGATIVE:
               var10000 = transformed(rebuilt(mapped.input(), depth + 1, replacement), DensityFunction::halfNegative);
               break;
            case QUARTER_NEGATIVE:
               var10000 = transformed(rebuilt(mapped.input(), depth + 1, replacement), DensityFunction::quarterNegative);
               break;
            case SQUEEZE:
               var10000 = transformed(rebuilt(mapped.input(), depth + 1, replacement), DensityFunction::squeeze);
               break;
            default:
               var10000 = null;
         }

         return var10000;
      } else if (node instanceof DensityFunctions.TwoArgumentSimpleFunction) {
         DensityFunctions.TwoArgumentSimpleFunction combined = (DensityFunctions.TwoArgumentSimpleFunction)node;
         DensityFunctions.TwoArgumentSimpleFunction.Type type = combined.type();
         DensityFunction first = combined.argument1();
         DensityFunction second = combined.argument2();
         boolean product = type == Type.MUL;
         if (!product || second.minValue() >= 0.0D) {
            DensityFunction inner = rebuilt(first, depth + 1, replacement);
            if (inner != null) {
               return combine(type, inner, second);
            }
         }

         if (!product || first.minValue() >= 0.0D) {
            DensityFunction inner = rebuilt(second, depth + 1, replacement);
            if (inner != null) {
               return combine(type, first, inner);
            }
         }

         return null;
      } else if (node instanceof DensityFunctions.RangeChoice) {
         DensityFunctions.RangeChoice choice = (DensityFunctions.RangeChoice)node;
         if (cutsItsInput(choice)) {
            return (DensityFunction)replacement.apply(choice);
         } else {
            DensityFunction inRange = rebuilt(choice.whenInRange(), depth + 1, replacement);
            if (inRange != null) {
               return DensityFunctions.rangeChoice(choice.input(), choice.minInclusive(), choice.maxExclusive(), inRange, choice.whenOutOfRange());
            } else {
               DensityFunction outOfRange = rebuilt(choice.whenOutOfRange(), depth + 1, replacement);
               return outOfRange == null ? null : DensityFunctions.rangeChoice(choice.input(), choice.minInclusive(), choice.maxExclusive(), choice.whenInRange(), outOfRange);
            }
         }
      } else {
         return null;
      }
   }

   private static DensityFunction uncutChoice(DensityFunctions.RangeChoice choice) {
      DensityFunction shared = new LodCaches.SharedCorners(choice.input());
      return DensityFunctions.rangeChoice(shared, choice.minInclusive(), choice.maxExclusive(), shared, choice.whenOutOfRange());
   }

   private static DensityFunction carvedChoice(DensityFunctions.RangeChoice choice) {
      DensityFunction shared = new LodCaches.SharedCorners(choice.input());
      DensityFunctions.TwoArgumentSimpleFunction cut = (DensityFunctions.TwoArgumentSimpleFunction)referenced(choice.whenInRange());
      DensityFunction input = referenced(choice.input());
      DensityFunction first = same(referenced(cut.argument1()), input) ? shared : cut.argument1();
      DensityFunction second = same(referenced(cut.argument2()), input) ? shared : cut.argument2();
      return DensityFunctions.rangeChoice(shared, choice.minInclusive(), choice.maxExclusive(), DensityFunctions.min(first, second), choice.whenOutOfRange());
   }

   private static boolean cutsItsInput(DensityFunctions.RangeChoice choice) {
      DensityFunction input = referenced(choice.whenInRange());
      if (input instanceof DensityFunctions.TwoArgumentSimpleFunction min) {
         if (min.type() == Type.MIN) {
            input = referenced(choice.input());
            return same(referenced(min.argument1()), input) || same(referenced(min.argument2()), input);
         }
      }

      return false;
   }

   private static DensityFunction referenced(DensityFunction function) {
      DensityFunction current;
      DensityFunctions.HolderHolder holder;
      for(current = function; current instanceof DensityFunctions.HolderHolder; current = (DensityFunction)holder.function().value()) {
         holder = (DensityFunctions.HolderHolder)current;
      }

      return current;
   }

   private static boolean same(DensityFunction a, DensityFunction b) {
      return a == b || a.equals(b);
   }

   private static DensityFunction remarked(DensityFunctions.Marker.Type type, DensityFunction inner) {
      DensityFunction var10000;
      switch (type) {
         case Interpolated:
            var10000 = DensityFunctions.interpolated(inner);
            break;
         case FlatCache:
            var10000 = DensityFunctions.flatCache(inner);
            break;
         case Cache2D:
            var10000 = DensityFunctions.cache2d(inner);
            break;
         case CacheOnce:
            var10000 = DensityFunctions.cacheOnce(inner);
            break;
         case CacheAllInCell:
            var10000 = DensityFunctions.cacheAllInCell(inner);
            break;
         default:
            throw new IncompatibleClassChangeError();
      }

      return var10000;
   }

   private static DensityFunction transformed(DensityFunction inner, UnaryOperator<DensityFunction> transform) {
      return inner == null ? null : (DensityFunction)transform.apply(inner);
   }

   private static DensityFunction combine(DensityFunctions.TwoArgumentSimpleFunction.Type type, DensityFunction first, DensityFunction second) {
      DensityFunction var10000;
      switch (type) {
         case ADD:
            var10000 = DensityFunctions.add(first, second);
            break;
         case MUL:
            var10000 = DensityFunctions.mul(first, second);
            break;
         case MIN:
            var10000 = DensityFunctions.min(first, second);
            break;
         case MAX:
            var10000 = DensityFunctions.max(first, second);
            break;
         default:
            throw new IncompatibleClassChangeError();
      }

      return var10000;
   }

   static record Split(DensityFunction carved, DensityFunction uncut) {
   }
}
