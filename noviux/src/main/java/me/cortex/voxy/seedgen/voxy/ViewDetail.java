package me.cortex.voxy.seedgen.voxy;

import net.minecraft.client.Minecraft;

public final class ViewDetail {
   private static volatile double drawnFocal;
   private static volatile ViewDetail.Cone cone;

   private ViewDetail() {
   }

   public static void drawnWith(double fov, int height) {
      double focal = focalFrom(fov, height);
      if (focal > 0.0D) {
         drawnFocal = focal;
      }

   }

   public static void pointedAt(double x, double z, double dirX, double dirZ, double fov, double aspect) {
      double length = Math.hypot(dirX, dirZ);
      cone = length < 0.01D ? null : new ViewDetail.Cone(x, z, dirX / length, dirZ / length, Math.atan(Math.tan(Math.toRadians(fov) / 2.0D) * aspect));
   }

   static double focalPixels() {
      double drawn = drawnFocal;
      return drawn > 0.0D ? drawn : restingFocalPixels();
   }

   static double restingFocalPixels() {
      Minecraft client = Minecraft.getInstance();
      return client != null && client.getWindow() != null ? focalFrom((double)((Integer)client.options.fov().get()).intValue(), client.getWindow().getHeight()) : 0.0D;
   }

   static double focalFor(double x, double z, double radius) {
      double drawn = focalPixels();
      double resting = restingFocalPixels();
      if (!(resting <= 0.0D) && !(drawn <= resting)) {
         return looksAt(x, z, radius) ? drawn : resting;
      } else {
         return drawn;
      }
   }

   private static boolean looksAt(double x, double z, double radius) {
      ViewDetail.Cone at = cone;
      if (at == null) {
         return true;
      } else {
         double awayX = x - at.x();
         double awayZ = z - at.z();
         double distance = Math.hypot(awayX, awayZ);
         if (distance <= radius) {
            return true;
         } else {
            double margin = Math.asin(Math.min(1.0D, radius / distance));
            double angle = Math.min(Math.PI, at.halfAngle() + margin);
            return (awayX * at.dirX() + awayZ * at.dirZ()) / distance >= Math.cos(angle);
         }
      }
   }

   private static double focalFrom(double fov, int height) {
      return Double.isFinite(fov) && !(fov <= 0.0D) && !(fov >= 180.0D) && height > 0 ? (double)height / (2.0D * Math.tan(Math.toRadians(fov) / 2.0D)) : 0.0D;
   }

   private static record Cone(double x, double z, double dirX, double dirZ, double halfAngle) {
   }
}
