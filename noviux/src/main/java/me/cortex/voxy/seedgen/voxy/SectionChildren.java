package me.cortex.voxy.seedgen.voxy;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import me.cortex.voxy.common.world.WorldSection;
import me.cortex.voxy.common.world.other.Mapper;

public final class SectionChildren {
   private static final VarHandle NON_EMPTY_CHILDREN;

   private SectionChildren() {
   }

   public static boolean include(WorldSection parent, int childIndex) {
      byte bit = (byte)(1 << childIndex);
      byte before = (byte)NON_EMPTY_CHILDREN.getAndBitwiseOr(parent, bit);
      return (before & bit) == 0;
   }

   public static int keepDeclared(WorldSection parent, WorldSection child) {
      if (child.lvl != 0 && child.getNonEmptyChildren() == 0) {
         if (child.getNonEmptyBlockCount() > 0) {
            return declare(parent, child);
         } else {
            for(long voxel : child._unsafeGetRawDataArray()) {
               if (!Mapper.isAir(voxel)) {
                  return declare(parent, child);
               }
            }

            return -1;
         }
      } else {
         return -1;
      }
   }

   private static int declare(WorldSection parent, WorldSection child) {
      byte bit = (byte)(1 << WorldSection.getChildIndex(child.x, child.y, child.z));
      byte before = (byte)NON_EMPTY_CHILDREN.getAndBitwiseOr(parent, bit);
      if (before == 0) {
         return 2;
      } else {
         return (before & bit) == 0 ? 1 : 0;
      }
   }

   static {
      try {
         NON_EMPTY_CHILDREN = MethodHandles.privateLookupIn(WorldSection.class, MethodHandles.lookup()).findVarHandle(WorldSection.class, "nonEmptyChildren", Byte.TYPE);
      } catch (ReflectiveOperationException var1) {
         throw new ExceptionInInitializerError(var1);
      }
   }
}
