package me.cortex.voxy.seedgen.voxy;

import net.minecraft.client.Minecraft;

/** How large things are drawn on the screen: the renderer picks the level of a tile by it, so the fill does too. */
final class ViewDetail {
   private ViewDetail() {
   }

   /** the focal length of the player's view in pixels (field of view as set, not as zoomed or sprinting), 0 without a window */
   static double focalPixels() {
      Minecraft client = Minecraft.getInstance();
      return client != null && client.getWindow() != null ? focalFrom((double)((Integer)client.options.fov().get()).intValue(), client.getWindow().getHeight()) : 0.0D;
   }

   private static double focalFrom(double fov, int height) {
      return !(fov <= 0.0D) && !(fov >= 180.0D) && height > 0 ? (double)height / (2.0D * Math.tan(Math.toRadians(fov) / 2.0D)) : 0.0D;
   }
}
