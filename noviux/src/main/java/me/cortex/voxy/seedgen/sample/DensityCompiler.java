package me.cortex.voxy.seedgen.sample;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.ToFloatFunction;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.DensityFunctions.MulOrAdd.Type;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;

final class DensityCompiler {
   private final Map<DensityFunction, Integer> references = new IdentityHashMap();
   private final Map<DensityFunction, Boolean> flat = new IdentityHashMap();
   private final Map<DensityFunction, DensityFunction> built = new IdentityHashMap();
   private final Map<DensityFunction, DensityFunction> settled = new IdentityHashMap();
   private final List<CompiledField.Remembered> remembered = new ArrayList();
   private final int columnShift;
   private static final int CHECK_COLUMNS = 128;
   private static final int CHECK_STEP = 5;

   DensityCompiler(int cellWidth) {
      this.columnShift = Integer.numberOfTrailingZeros(Integer.highestOneBit(Math.max(1, cellWidth)));
   }

   void add(DensityFunction root) {
      if (root != null) {
         this.count(canonical(root));
      }

   }

   DensityFunction compile(DensityFunction root) {
      return root == null ? null : this.build(canonical(root));
   }

   List<CompiledField.Remembered> remembered() {
      return this.remembered;
   }

   private void count(DensityFunction node) {
      if (this.references.merge(node, 1, Integer::sum) <= 1) {
         for(DensityFunction child : children(node)) {
            this.count(canonical(child));
         }

      }
   }

   private static List<DensityFunction> children(DensityFunction node) {
      if (node instanceof DensityFunctions.Ap2 ap2) {
         return List.of(ap2.argument1(), ap2.argument2());
      } else if (node instanceof DensityFunctions.MulOrAdd mulOrAdd) {
         return List.of(mulOrAdd.input());
      } else if (node instanceof DensityFunctions.Mapped mapped) {
         return List.of(mapped.input());
      } else if (node instanceof DensityFunctions.Clamp clamp) {
         return List.of(clamp.input());
      } else if (node instanceof DensityFunctions.RangeChoice choice) {
         return List.of(choice.input(), choice.whenInRange(), choice.whenOutOfRange());
      } else {
         if (node instanceof LodCaches.Wrapping wrapping) {
            if (!(node instanceof LodCaches.Column2D)) {
               return List.of(wrapping.wrapped());
            }
         }

         return List.of();
      }
   }

   private static DensityFunction canonical(DensityFunction function) {
      DensityFunction current = function;

      while(true) {
         while(!(current instanceof DensityFunctions.HolderHolder)) {
            if (current instanceof DensityFunctions.Marker marker) {
               current = marker.wrapped();
            } else {
               if (!(current instanceof DensityFunctions.BlendDensity)) {
                  return current;
               }

               DensityFunctions.BlendDensity blend = (DensityFunctions.BlendDensity)current;
               current = blend.input();
            }
         }

         DensityFunctions.HolderHolder holder = (DensityFunctions.HolderHolder)current;
         current = (DensityFunction)holder.function().value();
      }
   }

   private boolean flat(DensityFunction node) {
      Boolean known = (Boolean)this.flat.get(node);
      if (known == null) {
         known = this.isFlat(node);
         this.flat.put(node, known);
      }

      return known;
   }

   private boolean isFlat(DensityFunction node) {
      if (node instanceof LodCaches.Column2D) {
         return true;
      } else if (node instanceof LodCaches.CellInterpolated) {
         return false;
      } else if (node instanceof LodCaches.Wrapping) {
         LodCaches.Wrapping wrapping = (LodCaches.Wrapping)node;
         return this.flat(canonical(wrapping.wrapped()));
      } else if (!(node instanceof DensityFunctions.Constant) && !(node instanceof DensityFunctions.BlendAlpha) && !(node instanceof DensityFunctions.BlendOffset) && !(node instanceof DensityFunctions.BeardifierMarker) && !(node instanceof DensityFunctions.EndIslandDensityFunction) && !(node instanceof DensityFunctions.ShiftA) && !(node instanceof DensityFunctions.ShiftB)) {
         if (node instanceof DensityFunctions.Noise) {
            DensityFunctions.Noise noise = (DensityFunctions.Noise)node;
            return noise.yScale() == 0.0D;
         } else if (!(node instanceof DensityFunctions.ShiftedNoise)) {
            if (node instanceof DensityFunctions.Spline) {
               DensityFunctions.Spline spline = (DensityFunctions.Spline)node;
               return this.flatSpline(spline.spline());
            } else if (!(node instanceof DensityFunctions.Ap2) && !(node instanceof DensityFunctions.MulOrAdd) && !(node instanceof DensityFunctions.Mapped) && !(node instanceof DensityFunctions.Clamp) && !(node instanceof DensityFunctions.RangeChoice)) {
               return false;
            } else {
               for(DensityFunction child : children(node)) {
                  if (!this.flat(canonical(child))) {
                     return false;
                  }
               }

               return true;
            }
         } else {
            DensityFunctions.ShiftedNoise shifted = (DensityFunctions.ShiftedNoise)node;
            return shifted.yScale() == 0.0D && this.flat(canonical(shifted.shiftX())) && this.flat(canonical(shifted.shiftY())) && this.flat(canonical(shifted.shiftZ()));
         }
      } else {
         return true;
      }
   }

   private boolean flatSpline(CubicSpline<?, ?> spline) {
      if (spline instanceof CubicSpline.Constant) {
         return true;
      } else {
         if (spline instanceof CubicSpline.Multipoint) {
            CubicSpline.Multipoint<?, ?> multipoint = (CubicSpline.Multipoint)spline;
            ToFloatFunction var4 = multipoint.coordinate();
            if (var4 instanceof DensityFunctions.Spline.Coordinate) {
               DensityFunctions.Spline.Coordinate coordinate = (DensityFunctions.Spline.Coordinate)var4;
               if (coordinate.function().isBound() && this.flat(canonical((DensityFunction)coordinate.function().value()))) {
                  for(CubicSpline<?, ?> value : multipoint.values()) {
                     if (!this.flatSpline(value)) {
                        return false;
                     }
                  }

                  return true;
               }
            }
         }

         return false;
      }
   }

   private DensityFunction build(DensityFunction node) {
      DensityFunction done = (DensityFunction)this.built.get(node);
      if (done != null) {
         return done;
      } else {
         DensityFunction result = this.rebuild(node);
         if (this.references.getOrDefault(node, 0) > 1 && !this.flat(node) && worthRemembering(result)) {
            CompiledField.Remembered memo = new CompiledField.Remembered(result);
            this.remembered.add(memo);
            result = memo;
         }

         this.built.put(node, result);
         return result;
      }
   }

   private static boolean worthRemembering(DensityFunction node) {
      return !cheap(node);
   }

   private static boolean cheap(DensityFunction node) {
      return node instanceof CompiledField.Constant || node instanceof CompiledField.Gradient || node instanceof CompiledField.PerColumn || node instanceof CompiledField.Remembered || node instanceof LodCaches.Column2D;
   }

   private DensityFunction settled(DensityFunction child, boolean parentRefines) {
      return parentRefines && !CompiledField.refinable(child) && !cheap(child) ? (DensityFunction)this.settled.computeIfAbsent(child, CompiledField.Exact::new) : child;
   }

   private DensityFunction rebuild(DensityFunction node) {
      if (node instanceof DensityFunctions.Constant constant) {
         return new CompiledField.Constant(constant.value());
      } else if (!(node instanceof DensityFunctions.BlendAlpha) && !(node instanceof DensityFunctions.BlendOffset) && !(node instanceof DensityFunctions.BeardifierMarker)) {
         if (this.flat(node)) {
            return (DensityFunction)(node instanceof LodCaches.Column2D ? node : new CompiledField.PerColumn(node, this.columnShift));
         } else if (node instanceof DensityFunctions.Ap2) {
            DensityFunctions.Ap2 ap2 = (DensityFunctions.Ap2)node;
            DensityFunction first = this.build(canonical(ap2.argument1()));
            DensityFunction second = this.build(canonical(ap2.argument2()));
            boolean refines = CompiledField.refinable(first) || CompiledField.refinable(second);
            first = this.settled(first, refines);
            second = this.settled(second, refines);
            Object var10000;
            switch (ap2.type()) {
               case ADD:
                  var10000 = new CompiledField.Add(first, second, ap2);
                  break;
               case MUL:
                  var10000 = new CompiledField.Mul(first, second, ap2);
                  break;
               case MIN:
                  var10000 = new CompiledField.Min(first, second, ap2.argument2().minValue(), ap2);
                  break;
               case MAX:
                  var10000 = new CompiledField.Max(first, second, ap2.argument2().maxValue(), ap2);
                  break;
               default:
                  throw new IncompatibleClassChangeError();
            }

            return (DensityFunction)var10000;
         } else if (node instanceof DensityFunctions.MulOrAdd) {
            DensityFunctions.MulOrAdd mulOrAdd = (DensityFunctions.MulOrAdd)node;
            DensityFunction input = this.build(canonical(mulOrAdd.input()));
            return (DensityFunction)(mulOrAdd.specificType() == Type.MUL ? new CompiledField.Scaled(input, mulOrAdd.argument(), mulOrAdd) : new CompiledField.Offset(input, mulOrAdd.argument(), mulOrAdd));
         } else if (node instanceof DensityFunctions.Mapped) {
            DensityFunctions.Mapped mapped = (DensityFunctions.Mapped)node;
            return new CompiledField.Mapped(mapped.type(), this.build(canonical(mapped.input())), mapped);
         } else if (node instanceof DensityFunctions.Clamp) {
            DensityFunctions.Clamp clamp = (DensityFunctions.Clamp)node;
            return new CompiledField.Clamp(this.build(canonical(clamp.input())), clamp.minValue(), clamp.maxValue(), clamp);
         } else if (!(node instanceof DensityFunctions.RangeChoice)) {
            if (node instanceof DensityFunctions.YClampedGradient) {
               DensityFunctions.YClampedGradient gradient = (DensityFunctions.YClampedGradient)node;
               return new CompiledField.Gradient(gradient);
            } else {
               if (node instanceof BlendedNoise) {
                  BlendedNoise blended = (BlendedNoise)node;
                  if (blended.getClass() == BlendedNoise.class) {
                     CompiledField.Blended compiled = CompiledField.Blended.of(blended);
                     return (DensityFunction)(compiled == null ? node : compiled);
                  }
               }

               if (node instanceof LodCaches.CornerMemo) {
                  LodCaches.CornerMemo memo = (LodCaches.CornerMemo)node;
                  DensityFunction inner = this.build(canonical(memo.wrapped()));
                  return (DensityFunction)(inner == memo.wrapped() ? memo : new CompiledField.Corners(memo.withWrapped(inner), inner));
               } else if (node instanceof LodCaches.CellInterpolated) {
                  LodCaches.CellInterpolated interpolated = (LodCaches.CellInterpolated)node;
                  DensityFunction inner = this.build(canonical(interpolated.wrapped()));
                  return (DensityFunction)(inner == interpolated.wrapped() ? interpolated : new CompiledField.Interpolated(interpolated.withWrapped(inner), inner));
               } else if (node instanceof LodCaches.LastValue) {
                  LodCaches.LastValue last = (LodCaches.LastValue)node;
                  DensityFunction inner = this.build(canonical(last.wrapped()));
                  return (DensityFunction)(inner == last.wrapped() ? last : new CompiledField.Remembered(inner));
               } else {
                  return node;
               }
            }
         } else {
            DensityFunctions.RangeChoice choice = (DensityFunctions.RangeChoice)node;
            DensityFunction input = this.build(canonical(choice.input()));
            DensityFunction inRange = this.build(canonical(choice.whenInRange()));
            DensityFunction outOfRange = this.build(canonical(choice.whenOutOfRange()));
            boolean refines = CompiledField.refinable(input) || CompiledField.refinable(inRange) || CompiledField.refinable(outOfRange);
            boolean itself = inRange == input;
            input = this.settled(input, refines);
            outOfRange = this.settled(outOfRange, refines);
            return (DensityFunction)(itself ? new CompiledField.ChoiceOfItself(input, choice.minInclusive(), choice.maxExclusive(), outOfRange, choice) : new CompiledField.Choice(input, choice.minInclusive(), choice.maxExclusive(), this.settled(inRange, refines), outOfRange, choice));
         }
      } else {
         return new CompiledField.Constant(node.minValue());
      }
   }

   static String mismatch(String name, DensityFunction compiled, DensityFunction reference, int minY, int maxY, MutableFunctionContext at) {
      if (compiled != null && reference != null) {
         for(int i = 0; i < 128; ++i) {
            int x = (i * 7919 % 4001 - 2000) * 13 + (i & 3);
            int z = (i * 104729 % 3989 - 1994) * 11 + (i >> 2 & 3) * 4;

            for(int y = minY; y < maxY; y += 5 + (i & 7)) {
               at.set(x, y, z);
               boolean solid = CompiledField.solid(compiled, at);
               double expected = reference.compute(at);
               double got = compiled.compute(at);
               if (Double.doubleToLongBits(expected) != Double.doubleToLongBits(got) && expected != got) {
                  return name + " at " + x + ", " + y + ", " + z + ": " + got + " where " + expected + " was expected";
               }

               if (solid != expected > 0.0D) {
                  return name + " at " + x + ", " + y + ", " + z + ": called " + (solid ? "solid" : "air") + " where the density is " + expected;
               }
            }
         }

         return null;
      } else {
         return compiled == reference ? null : name + " is missing on one side";
      }
   }
}
